import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { AnthropicProvider } from "@/lib/ai/anthropic";
import { GeminiProvider } from "@/lib/ai/gemini";
import { OpenAiProvider } from "@/lib/ai/openai";
import { OpenRouterProvider } from "@/lib/ai/openrouter";
import { getConfiguredAiClient, resolveProvider } from "@/lib/ai/registry";
import { getAiRuntimeConfig } from "@/lib/config";

function createSseResponse(chunks: string[]): Response {
  const encoder = new TextEncoder();
  const stream = new ReadableStream<Uint8Array>({
    start(controller) {
      for (const chunk of chunks) {
        controller.enqueue(encoder.encode(chunk));
      }
      controller.close();
    },
  });
  return new Response(stream, {
    status: 200,
    headers: { "Content-Type": "text/event-stream" },
  });
}

describe("AI Provider abstraction and implementations", () => {
  const originalEnv = { ...process.env };

  beforeEach(() => {
    process.env = { ...originalEnv };
  });

  afterEach(() => {
    process.env = originalEnv;
    vi.restoreAllMocks();
  });

  it("fails safely with CONFIG_ERROR when AI_PROVIDER or AI_MODEL is missing", () => {
    delete process.env.AI_PROVIDER;
    delete process.env.AI_MODEL;
    expect(() => getAiRuntimeConfig()).toThrowError(/AI_PROVIDER/);

    process.env.AI_PROVIDER = "gemini";
    delete process.env.AI_MODEL;
    expect(() => getAiRuntimeConfig()).toThrowError(/AI_MODEL/);
  });

  it("fails safely with CONFIG_ERROR on unknown AI_PROVIDER", () => {
    expect(() => resolveProvider("unknown-llm")).toThrowError(/Unsupported AI_PROVIDER/);
  });

  it("selects provider and model dynamically from env", () => {
    process.env.AI_PROVIDER = "openai";
    process.env.AI_MODEL = "gpt-test-model";

    const { provider, config } = getConfiguredAiClient();
    expect(provider.name).toBe("openai");
    expect(config.model).toBe("gpt-test-model");
  });

  it("calls Gemini generate and stream endpoints cleanly", async () => {
    process.env.GEMINI_API_KEY = "secret-gemini-key";
    const fetchMock = vi
      .spyOn(globalThis, "fetch")
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            candidates: [{ content: { parts: [{ text: "Polished text." }] } }],
            usageMetadata: { promptTokenCount: 12, candidatesTokenCount: 4 },
          }),
          { status: 200 }
        )
      )
      .mockResolvedValueOnce(
        createSseResponse([
          'data: {"candidates":[{"content":{"parts":[{"text":"Hello "}]}}]}\n\n',
          'data: {"candidates":[{"content":{"parts":[{"text":"world"}]}}],"usageMetadata":{"promptTokenCount":5,"candidatesTokenCount":3}}\n\n',
        ])
      );

    const provider = new GeminiProvider();
    const res = await provider.generate({
      model: "gemini-test",
      messages: [
        { role: "system", content: "Be concise" },
        { role: "user", content: "Fix this" },
      ],
      timeoutMs: 5000,
    });

    expect(res).toEqual({
      text: "Polished text.",
      tokensIn: 12,
      tokensOut: 4,
      model: "gemini-test",
      provider: "gemini",
    });

    const [firstUrl, firstInit] = fetchMock.mock.calls[0]!;
    expect(String(firstUrl)).toContain("gemini-test:generateContent");
    expect((firstInit?.headers as Record<string, string>)["x-goog-api-key"]).toBe(
      "secret-gemini-key"
    );

    const streamed: string[] = [];
    let finalUsage = { tokensIn: 0, tokensOut: 0 };
    for await (const chunk of provider.stream({
      model: "gemini-test",
      messages: [{ role: "user", content: "Hi" }],
      timeoutMs: 5000,
    })) {
      if (chunk.type === "delta") streamed.push(chunk.text);
      if (chunk.type === "done") {
        finalUsage = { tokensIn: chunk.tokensIn, tokensOut: chunk.tokensOut };
      }
    }

    expect(streamed.join("")).toBe("Hello world");
    expect(finalUsage).toEqual({ tokensIn: 5, tokensOut: 3 });
  });

  it("calls OpenAI generate and stream endpoints cleanly", async () => {
    process.env.OPENAI_API_KEY = "secret-openai-key";
    vi.spyOn(globalThis, "fetch")
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            choices: [{ message: { content: "OpenAI output" } }],
            usage: { prompt_tokens: 10, completion_tokens: 6 },
          }),
          { status: 200 }
        )
      )
      .mockResolvedValueOnce(
        createSseResponse([
          'data: {"choices":[{"delta":{"content":"Hi "}}]}\n\n',
          'data: {"choices":[{"delta":{"content":"there"}}],"usage":{"prompt_tokens":4,"completion_tokens":2}}\n\n',
          "data: [DONE]\n\n",
        ])
      );

    const provider = new OpenAiProvider();
    const res = await provider.generate({
      model: "gpt-test",
      messages: [{ role: "user", content: "Test" }],
      timeoutMs: 5000,
    });
    expect(res.text).toBe("OpenAI output");
    expect(res.tokensIn).toBe(10);
    expect(res.tokensOut).toBe(6);

    const deltas: string[] = [];
    for await (const chunk of provider.stream({
      model: "gpt-test",
      messages: [{ role: "user", content: "Hi" }],
      timeoutMs: 5000,
    })) {
      if (chunk.type === "delta") deltas.push(chunk.text);
    }
    expect(deltas.join("")).toBe("Hi there");
  });

  it("calls OpenRouter generate endpoint cleanly with OPENROUTER_API_KEY", async () => {
    process.env.AI_PROVIDER = "openrouter";
    process.env.AI_MODEL = "google/gemini-2.5-flash";
    process.env.OPENROUTER_API_KEY = "sk-or-test-key";
    process.env.NEXT_PUBLIC_APP_URL = "https://whisperflow-ai.vercel.app";

    const { provider, config } = getConfiguredAiClient();
    expect(provider).toBeInstanceOf(OpenRouterProvider);
    expect(provider.name).toBe("openrouter");
    expect(config.model).toBe("google/gemini-2.5-flash");

    const fetchMock = vi.spyOn(globalThis, "fetch").mockResolvedValueOnce(
      new Response(
        JSON.stringify({
          choices: [{ message: { content: "OpenRouter output" } }],
          usage: { prompt_tokens: 9, completion_tokens: 5 },
        }),
        { status: 200 }
      )
    );

    const res = await provider.generate({
      model: config.model,
      messages: [{ role: "user", content: "Hello" }],
      timeoutMs: 5000,
    });
    expect(res.text).toBe("OpenRouter output");
    const [url, init] = fetchMock.mock.calls[0]!;
    expect(String(url)).toBe("https://openrouter.ai/api/v1/chat/completions");
    const headers = init?.headers as Record<string, string>;
    expect(headers.Authorization).toBe("Bearer sk-or-test-key");
    expect(headers["X-Title"]).toBe("Flowba AI");
  });

  it("calls Anthropic generate and stream endpoints cleanly", async () => {
    process.env.ANTHROPIC_API_KEY = "secret-anthropic-key";
    vi.spyOn(globalThis, "fetch")
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            content: [{ type: "text", text: "Claude output" }],
            usage: { input_tokens: 15, output_tokens: 8 },
          }),
          { status: 200 }
        )
      )
      .mockResolvedValueOnce(
        createSseResponse([
          'event: message_start\ndata: {"type":"message_start","message":{"usage":{"input_tokens":7}}}\n\n',
          'event: content_block_delta\ndata: {"type":"content_block_delta","delta":{"type":"text_delta","text":"Streamed "}}\n\n',
          'event: content_block_delta\ndata: {"type":"content_block_delta","delta":{"type":"text_delta","text":"Claude"}}\n\n',
          'event: message_delta\ndata: {"type":"message_delta","usage":{"output_tokens":5}}\n\n',
        ])
      );

    const provider = new AnthropicProvider();
    const res = await provider.generate({
      model: "claude-test",
      messages: [
        { role: "system", content: "System instruction" },
        { role: "user", content: "Hello" },
      ],
      timeoutMs: 5000,
    });
    expect(res.text).toBe("Claude output");
    expect(res.tokensIn).toBe(15);
    expect(res.tokensOut).toBe(8);

    const deltas: string[] = [];
    let usage = { tokensIn: 0, tokensOut: 0 };
    for await (const chunk of provider.stream({
      model: "claude-test",
      messages: [{ role: "user", content: "Hello" }],
      timeoutMs: 5000,
    })) {
      if (chunk.type === "delta") deltas.push(chunk.text);
      if (chunk.type === "done") usage = { tokensIn: chunk.tokensIn, tokensOut: chunk.tokensOut };
    }
    expect(deltas.join("")).toBe("Streamed Claude");
    expect(usage).toEqual({ tokensIn: 7, tokensOut: 5 });
  });

  it("sanitizes upstream provider errors and never leaks API keys", async () => {
    process.env.OPENAI_API_KEY = "sk-super-secret-leak-check";
    vi.spyOn(globalThis, "fetch").mockResolvedValueOnce(
      new Response(
        JSON.stringify({
          error: { message: "Incorrect API key sk-super-secret-leak-check" },
        }),
        { status: 500 }
      )
    );

    const provider = new OpenAiProvider();
    let caught: unknown;
    try {
      await provider.generate({
        model: "gpt-test",
        messages: [{ role: "user", content: "Hi" }],
        timeoutMs: 5000,
      });
    } catch (err) {
      caught = err;
    }

    expect(caught).toMatchObject({ code: "PROVIDER_ERROR", status: 502 });
    expect((caught as Error).message).not.toContain("sk-super-secret-leak-check");
  });

  it("maps AbortError/TimeoutError to PROVIDER_TIMEOUT (504)", async () => {
    process.env.GEMINI_API_KEY = "secret-gemini-key";
    const timeoutErr = new Error("The operation timed out");
    timeoutErr.name = "TimeoutError";
    vi.spyOn(globalThis, "fetch").mockRejectedValueOnce(timeoutErr);

    const provider = new GeminiProvider();
    await expect(
      provider.generate({
        model: "gemini-test",
        messages: [{ role: "user", content: "Hi" }],
        timeoutMs: 100,
      })
    ).rejects.toMatchObject({ code: "PROVIDER_TIMEOUT", status: 504 });
  });

  it("resolves and calls Groq LLM provider using GROQ_API_KEY", async () => {
    process.env.AI_PROVIDER = "groq";
    process.env.AI_MODEL = "openai/gpt-oss-20b";
    process.env.GROQ_API_KEY = "gsk-test-secret";

    const fetchMock = vi.spyOn(globalThis, "fetch").mockResolvedValueOnce(
      new Response(
        JSON.stringify({
          choices: [{ message: { content: "Groq reply ok" } }],
          usage: { prompt_tokens: 8, completion_tokens: 4 },
        }),
        { status: 200 }
      )
    );

    const { provider, config } = getConfiguredAiClient();
    expect(provider.name).toBe("groq");
    const res = await provider.generate({
      model: config.model,
      messages: [{ role: "user", content: "Hi" }],
      timeoutMs: 5000,
    });
    expect(res.text).toBe("Groq reply ok");
    expect(fetchMock).toHaveBeenCalledWith(
      "https://api.groq.com/openai/v1/chat/completions",
      expect.objectContaining({ method: "POST" })
    );
  });
});
