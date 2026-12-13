import { getRequiredEnv } from "@/lib/config";
import { AppError } from "@/lib/errors";
import { parseSseStream, providerFetch } from "./http";
import type {
  LlmGenerateOptions,
  LlmProvider,
  LlmResult,
  LlmStreamChunk,
} from "./types";

interface GeminiResponsePayload {
  candidates?: Array<{
    content?: {
      parts?: Array<{ text?: string }>;
    };
  }>;
  usageMetadata?: {
    promptTokenCount?: number;
    candidatesTokenCount?: number;
  };
}

function buildGeminiBody(options: LlmGenerateOptions): Record<string, unknown> {
  const systemTexts = options.messages
    .filter((m) => m.role === "system")
    .map((m) => m.content);

  const contents = options.messages
    .filter((m) => m.role !== "system")
    .map((m) => ({
      role: m.role === "assistant" ? "model" : "user",
      parts: [{ text: m.content }],
    }));

  const body: Record<string, unknown> = { contents };

  if (systemTexts.length > 0) {
    body.systemInstruction = {
      parts: [{ text: systemTexts.join("\n\n") }],
    };
  }

  if (
    options.temperature !== undefined ||
    options.maxTokens !== undefined
  ) {
    body.generationConfig = {
      ...(options.temperature !== undefined
        ? { temperature: options.temperature }
        : {}),
      ...(options.maxTokens !== undefined
        ? { maxOutputTokens: options.maxTokens }
        : {}),
    };
  }

  return body;
}

function extractGeminiText(payload: GeminiResponsePayload): string {
  const parts = payload.candidates?.[0]?.content?.parts ?? [];
  return parts.map((p) => p.text ?? "").join("");
}

export class GeminiProvider implements LlmProvider {
  readonly name = "gemini";

  async generate(options: LlmGenerateOptions): Promise<LlmResult> {
    const apiKey = getRequiredEnv("GEMINI_API_KEY", "Gemini API key");
    const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(options.model)}:generateContent`;

    const response = await providerFetch(
      url,
      {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "x-goog-api-key": apiKey,
        },
        body: JSON.stringify(buildGeminiBody(options)),
      },
      options.timeoutMs,
      options.signal
    );

    const payload = (await response.json()) as GeminiResponsePayload;
    const text = extractGeminiText(payload);
    if (!text) {
      throw new AppError(
        "PROVIDER_ERROR",
        502,
        "AI provider returned an empty response."
      );
    }

    return {
      text,
      tokensIn: payload.usageMetadata?.promptTokenCount ?? 0,
      tokensOut: payload.usageMetadata?.candidatesTokenCount ?? 0,
      model: options.model,
      provider: this.name,
    };
  }

  async *stream(options: LlmGenerateOptions): AsyncIterable<LlmStreamChunk> {
    const apiKey = getRequiredEnv("GEMINI_API_KEY", "Gemini API key");
    const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(options.model)}:streamGenerateContent?alt=sse`;

    const response = await providerFetch(
      url,
      {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "x-goog-api-key": apiKey,
        },
        body: JSON.stringify(buildGeminiBody(options)),
      },
      options.timeoutMs,
      options.signal
    );

    let tokensIn = 0;
    let tokensOut = 0;

    for await (const frame of parseSseStream(response.body)) {
      if (frame.data === "[DONE]") break;
      let parsed: GeminiResponsePayload;
      try {
        parsed = JSON.parse(frame.data) as GeminiResponsePayload;
      } catch {
        continue;
      }

      const chunkText = extractGeminiText(parsed);
      if (chunkText) {
        yield { type: "delta", text: chunkText };
      }
      if (parsed.usageMetadata) {
        tokensIn = parsed.usageMetadata.promptTokenCount ?? tokensIn;
        tokensOut = parsed.usageMetadata.candidatesTokenCount ?? tokensOut;
      }
    }

    yield { type: "done", tokensIn, tokensOut };
  }
}
