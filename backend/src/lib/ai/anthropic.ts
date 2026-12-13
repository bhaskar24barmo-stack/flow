import { getRequiredEnv } from "@/lib/config";
import { AppError } from "@/lib/errors";
import { parseSseStream, providerFetch } from "./http";
import type {
  LlmGenerateOptions,
  LlmProvider,
  LlmResult,
  LlmStreamChunk,
} from "./types";

interface AnthropicMessageResponse {
  content?: Array<{ type?: string; text?: string }>;
  usage?: {
    input_tokens?: number;
    output_tokens?: number;
  };
}

interface AnthropicStreamPayload {
  type?: string;
  message?: {
    usage?: { input_tokens?: number };
  };
  delta?: {
    type?: string;
    text?: string;
  };
  usage?: {
    output_tokens?: number;
  };
}

function buildAnthropicBody(
  options: LlmGenerateOptions,
  stream: boolean
): Record<string, unknown> {
  const systemText = options.messages
    .filter((m) => m.role === "system")
    .map((m) => m.content)
    .join("\n\n");

  const messages = options.messages
    .filter((m) => m.role !== "system")
    .map((m) => ({
      role: m.role === "assistant" ? "assistant" : "user",
      content: m.content,
    }));

  return {
    model: options.model,
    max_tokens: options.maxTokens ?? 2048,
    messages,
    stream,
    ...(systemText ? { system: systemText } : {}),
    ...(options.temperature !== undefined
      ? { temperature: options.temperature }
      : {}),
  };
}

export class AnthropicProvider implements LlmProvider {
  readonly name = "anthropic";

  async generate(options: LlmGenerateOptions): Promise<LlmResult> {
    const apiKey = getRequiredEnv("ANTHROPIC_API_KEY", "Anthropic API key");

    const response = await providerFetch(
      "https://api.anthropic.com/v1/messages",
      {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "x-api-key": apiKey,
          "anthropic-version": "2023-06-01",
        },
        body: JSON.stringify(buildAnthropicBody(options, false)),
      },
      options.timeoutMs,
      options.signal
    );

    const payload = (await response.json()) as AnthropicMessageResponse;
    const text = (payload.content ?? [])
      .filter((block) => block.type === "text" && typeof block.text === "string")
      .map((block) => block.text ?? "")
      .join("")
      .trim();

    if (!text) {
      throw new AppError(
        "PROVIDER_ERROR",
        502,
        "AI provider returned an empty response."
      );
    }

    return {
      text,
      tokensIn: payload.usage?.input_tokens ?? 0,
      tokensOut: payload.usage?.output_tokens ?? 0,
      model: options.model,
      provider: this.name,
    };
  }

  async *stream(options: LlmGenerateOptions): AsyncIterable<LlmStreamChunk> {
    const apiKey = getRequiredEnv("ANTHROPIC_API_KEY", "Anthropic API key");

    const response = await providerFetch(
      "https://api.anthropic.com/v1/messages",
      {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "x-api-key": apiKey,
          "anthropic-version": "2023-06-01",
        },
        body: JSON.stringify(buildAnthropicBody(options, true)),
      },
      options.timeoutMs,
      options.signal
    );

    let tokensIn = 0;
    let tokensOut = 0;

    for await (const frame of parseSseStream(response.body)) {
      if (frame.data === "[DONE]") break;
      let parsed: AnthropicStreamPayload;
      try {
        parsed = JSON.parse(frame.data) as AnthropicStreamPayload;
      } catch {
        continue;
      }

      if (parsed.type === "message_start" && parsed.message?.usage) {
        tokensIn = parsed.message.usage.input_tokens ?? tokensIn;
      } else if (
        parsed.type === "content_block_delta" &&
        parsed.delta?.type === "text_delta" &&
        parsed.delta.text
      ) {
        yield { type: "delta", text: parsed.delta.text };
      } else if (parsed.type === "message_delta" && parsed.usage) {
        tokensOut = parsed.usage.output_tokens ?? tokensOut;
      }
    }

    yield { type: "done", tokensIn, tokensOut };
  }
}
