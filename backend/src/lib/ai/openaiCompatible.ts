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

export interface OpenAiCompatibleConfig {
  readonly name: string;
  readonly endpointUrl: string;
  readonly apiKeyEnvName: string;
  readonly apiKeyLabel: string;
  readonly extraHeaders?: () => Record<string, string>;
}

/**
 * Shared OpenAI Chat Completions JSON + SSE implementation used by OpenAI and OpenRouter.
 */
export class OpenAiCompatibleProvider implements LlmProvider {
  readonly name: string;
  private readonly cfg: OpenAiCompatibleConfig;

  constructor(cfg: OpenAiCompatibleConfig) {
    this.name = cfg.name;
    this.cfg = cfg;
  }

  private buildHeaders(): Record<string, string> {
    const apiKey = getRequiredEnv(this.cfg.apiKeyEnvName, this.cfg.apiKeyLabel);
    return {
      "Content-Type": "application/json",
      Authorization: `Bearer ${apiKey}`,
      ...(this.cfg.extraHeaders ? this.cfg.extraHeaders() : {}),
    };
  }

  async generate(options: LlmGenerateOptions): Promise<LlmResult> {
    const response = await providerFetch(
      this.cfg.endpointUrl,
      {
        method: "POST",
        headers: this.buildHeaders(),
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
    const response = await providerFetch(
      this.cfg.endpointUrl,
      {
        method: "POST",
        headers: this.buildHeaders(),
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
