import { getRequiredEnv } from "@/lib/config";
import { AppError } from "@/lib/errors";
import { parseSseStream, providerFetch } from "./http";
import type {
  LlmGenerateOptions,
  LlmProvider,
  LlmResult,
  LlmStreamChunk,
} from "./types";

interface OpenAiChatResponse {
  choices?: Array<{
    message?: { content?: string | null };
    delta?: { content?: string | null };
  }>;
  usage?: {
    prompt_tokens?: number;
    completion_tokens?: number;
  };
}

export class OpenAiProvider implements LlmProvider {
  readonly name = "openai";

  async generate(options: LlmGenerateOptions): Promise<LlmResult> {
    const apiKey = getRequiredEnv("OPENAI_API_KEY", "OpenAI API key");

    const response = await providerFetch(
      "https://api.openai.com/v1/chat/completions",
      {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${apiKey}`,
        },
        body: JSON.stringify({
          model: options.model,
          messages: options.messages,
          stream: false,
          ...(options.temperature !== undefined
            ? { temperature: options.temperature }
            : {}),
          ...(options.maxTokens !== undefined
            ? { max_tokens: options.maxTokens }
            : {}),
        }),
      },
      options.timeoutMs,
      options.signal
    );

    const payload = (await response.json()) as OpenAiChatResponse;
    const text = payload.choices?.[0]?.message?.content?.trim() ?? "";
    if (!text) {
      throw new AppError(
        "PROVIDER_ERROR",
        502,
        "AI provider returned an empty response."
      );
    }

    return {
      text,
      tokensIn: payload.usage?.prompt_tokens ?? 0,
      tokensOut: payload.usage?.completion_tokens ?? 0,
      model: options.model,
      provider: this.name,
    };
  }

  async *stream(options: LlmGenerateOptions): AsyncIterable<LlmStreamChunk> {
    const apiKey = getRequiredEnv("OPENAI_API_KEY", "OpenAI API key");

    const response = await providerFetch(
      "https://api.openai.com/v1/chat/completions",
      {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${apiKey}`,
        },
        body: JSON.stringify({
          model: options.model,
          messages: options.messages,
          stream: true,
          stream_options: { include_usage: true },
          ...(options.temperature !== undefined
            ? { temperature: options.temperature }
            : {}),
          ...(options.maxTokens !== undefined
            ? { max_tokens: options.maxTokens }
            : {}),
        }),
      },
      options.timeoutMs,
      options.signal
    );

    let tokensIn = 0;
    let tokensOut = 0;

    for await (const frame of parseSseStream(response.body)) {
      if (frame.data === "[DONE]") break;
      let parsed: OpenAiChatResponse;
      try {
        parsed = JSON.parse(frame.data) as OpenAiChatResponse;
      } catch {
        continue;
      }

      const deltaText = parsed.choices?.[0]?.delta?.content;
      if (deltaText) {
        yield { type: "delta", text: deltaText };
      }
      if (parsed.usage) {
        tokensIn = parsed.usage.prompt_tokens ?? tokensIn;
        tokensOut = parsed.usage.completion_tokens ?? tokensOut;
      }
    }

    yield { type: "done", tokensIn, tokensOut };
  }
}
