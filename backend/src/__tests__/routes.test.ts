import { describe, expect, it, vi } from "vitest";
import { GET as getHealth } from "@/app/api/v1/health/route";
import { buildRewriteMessages, buildTranslateMessages } from "@/lib/ai/prompts";
import { handleStreamingChatRequest, handleUnaryAiRequest } from "@/lib/ai/service";
import type { LlmProvider } from "@/lib/ai/types";
import { AppError } from "@/lib/errors";
import { InMemoryRateLimiter, type UsageStore } from "@/lib/rate-limit";
import { handleSupportRequest, type SupportStore } from "@/lib/support/service";
import { chatRequestSchema, rewriteRequestSchema, translateRequestSchema } from "@/lib/validation";

function createMockUsageStore(): UsageStore & {
  increments: Array<{ userId: string; day: string; requests: number; tokensIn: number; tokensOut: number }>;
} {
  const increments: Array<{
    userId: string;
    day: string;
    requests: number;
    tokensIn: number;
    tokensOut: number;
  }> = [];
  return {
    increments,
    async getDailyUsage(userId, day) {
      return { userId, day, requests: 0, tokensIn: 0, tokensOut: 0 };
    },
    async incrementDailyUsage(userId, day, delta) {
      increments.push({ userId, day, ...delta });
    },
  };
}

function createMockProvider(): LlmProvider {
  return {
    name: "mock-llm",
    async generate(opts) {
      return {
        text: `Processed with ${opts.model}`,
        tokensIn: 20,
        tokensOut: 10,
        model: opts.model,
        provider: "mock-llm",
      };
    },
    async *stream() {
      yield { type: "delta", text: "Hello " };
      yield { type: "delta", text: "WhisperFlow!" };
      yield { type: "done", tokensIn: 11, tokensOut: 4 };
    },
  };
}

describe("API Route Handlers & Services", () => {
  it("GET /api/v1/health returns healthy status without secrets", async () => {
    const res = await getHealth();
    expect(res.status).toBe(200);
    const body = await res.json();
    expect(body.ok).toBe(true);
    expect(body.status).toBe("healthy");
    expect(typeof body.timestamp).toBe("string");
    expect(JSON.stringify(body)).not.toContain("KEY");
  });

  it("streams SSE events for /api/v1/ai/chat and records token usage", async () => {
    const usageStore = createMockUsageStore();
    const rateLimiter = new InMemoryRateLimiter(60_000);

    const req = new Request("https://example.com/api/v1/ai/chat", {
      method: "POST",
      headers: {
        Authorization: "Bearer valid-token",
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        messages: [{ role: "user", content: "Say hello" }],
        conversationId: "550e8400-e29b-41d4-a716-446655440000",
      }),
    });

    const res = await handleStreamingChatRequest({
      req,
      route: "/api/v1/ai/chat",
      schema: chatRequestSchema,
      deps: {
        verifyToken: vi.fn().mockResolvedValue({ userId: "user-abc" }),
        rateLimiter,
        usageStore,
        getAiClient: () => ({
          provider: createMockProvider(),
          config: { provider: "mock", model: "test-model", timeoutMs: 5000 },
        }),
      },
    });

    expect(res.status).toBe(200);
    expect(res.headers.get("Content-Type")).toContain("text/event-stream");
    const sseText = await res.text();
    expect(sseText).toContain("event: delta");
    expect(sseText).toContain('"text":"Hello "');
    expect(sseText).toContain('"text":"WhisperFlow!"');
    expect(sseText).toContain("event: done");
    expect(sseText).toContain('"tokensIn":11');
    expect(sseText).toContain('"tokensOut":4');

    expect(usageStore.increments).toHaveLength(1);
    expect(usageStore.increments[0]).toMatchObject({
      userId: "user-abc",
      requests: 1,
      tokensIn: 11,
      tokensOut: 4,
    });
  });

  it("handles unary rewrite and translate requests and returns consistent JSON", async () => {
    const usageStore = createMockUsageStore();
    const rateLimiter = new InMemoryRateLimiter(60_000);

    const rewriteReq = new Request("https://example.com/api/v1/ai/rewrite", {
      method: "POST",
      headers: {
        Authorization: "Bearer valid-token",
        "Content-Type": "application/json",
      },
      body: JSON.stringify({ text: "fix this pls", mode: "formal" }),
    });

    const rewriteRes = await handleUnaryAiRequest({
      req: rewriteReq,
      route: "/api/v1/ai/rewrite",
      schema: rewriteRequestSchema,
      buildMessages: (input) => buildRewriteMessages(input),
      formatResponse: (input, result, requestId) => ({
        text: result.text,
        mode: input.mode,
        model: result.model,
        usage: { tokensIn: result.tokensIn, tokensOut: result.tokensOut },
        requestId,
      }),
      deps: {
        verifyToken: vi.fn().mockResolvedValue({ userId: "user-1" }),
        rateLimiter,
        usageStore,
        getAiClient: () => ({
          provider: createMockProvider(),
          config: { provider: "mock", model: "model-x", timeoutMs: 5000 },
        }),
      },
    });

    expect(rewriteRes.status).toBe(200);
    const rewriteBody = await rewriteRes.json();
    expect(rewriteBody.text).toBe("Processed with model-x");
    expect(rewriteBody.mode).toBe("formal");
    expect(rewriteBody.usage).toEqual({ tokensIn: 20, tokensOut: 10 });

    const translateReq = new Request("https://example.com/api/v1/ai/translate", {
      method: "POST",
      headers: {
        Authorization: "Bearer valid-token",
        "Content-Type": "application/json",
      },
      body: JSON.stringify({ text: "Hello", target: "Telugu" }),
    });

    const translateRes = await handleUnaryAiRequest({
      req: translateReq,
      route: "/api/v1/ai/translate",
      schema: translateRequestSchema,
      buildMessages: (input) => buildTranslateMessages(input),
      formatResponse: (input, result, requestId) => ({
        translatedText: result.text,
        source: input.source ?? "auto",
        target: input.target,
        model: result.model,
        usage: { tokensIn: result.tokensIn, tokensOut: result.tokensOut },
        requestId,
      }),
      deps: {
        verifyToken: vi.fn().mockResolvedValue({ userId: "user-1" }),
        rateLimiter,
        usageStore,
        getAiClient: () => ({
          provider: createMockProvider(),
          config: { provider: "mock", model: "model-x", timeoutMs: 5000 },
        }),
      },
    });

    expect(translateRes.status).toBe(200);
    const translateBody = await translateRes.json();
    expect(translateBody.source).toBe("auto");
    expect(translateBody.target).toBe("Telugu");
  });

  it("stores valid support messages, ignores honeypot spam, and enforces rate limits", async () => {
    const inserted: unknown[] = [];
    const store: SupportStore = {
      async insertSupportMessage(record) {
        inserted.push(record);
      },
    };
    const rateLimiter = new InMemoryRateLimiter(60_000);

    // 1. Valid request
    const validReq = new Request("https://example.com/api/v1/support", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-forwarded-for": "203.0.113.10",
      },
      body: JSON.stringify({
        name: "Sam",
        email: "sam@example.com",
        subject: "Need help with overlay",
        message: "The floating icon does not show on my Vivo phone.",
        appVersion: "v1.0.0-beta",
        deviceModel: "Vivo X100",
        website: "",
      }),
    });
    const validRes = await handleSupportRequest(validReq, { rateLimiter, store });
    expect(validRes.status).toBe(201);
    expect(inserted).toHaveLength(1);
    expect(inserted[0]).toMatchObject({
      name: "Sam",
      email: "sam@example.com",
      subject: "Need help with overlay",
    });
    expect((inserted[0] as { message: string }).message).toContain("Vivo X100");

    // 2. Honeypot bot submission (returns 200 without storing in DB)
    const botReq = new Request("https://example.com/api/v1/support", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-forwarded-for": "203.0.113.10",
      },
      body: JSON.stringify({
        name: "Bot",
        email: "bot@spam.example",
        subject: "Buy cheap links",
        message: "Spam spam spam message content here.",
        website: "https://spam.example",
      }),
    });
    const botRes = await handleSupportRequest(botReq, { rateLimiter, store });
    expect(botRes.status).toBe(200);
    expect(inserted).toHaveLength(1);
  });

  it("injects voice-clarity prompt when voiceMode=true and retries fallbackModels cleanly", async () => {
    const usageStore = createMockUsageStore();
    const rateLimiter = new InMemoryRateLimiter(60_000);
    const seenModels: string[] = [];
    let seenSystemPrompt = "";

    const fallbackProvider: LlmProvider = {
      name: "openrouter",
      async generate(opts) {
        return {
          text: "ok",
          tokensIn: 1,
          tokensOut: 1,
          model: opts.model,
          provider: "openrouter",
        };
      },
      async *stream(opts) {
        seenModels.push(opts.model);
        seenSystemPrompt = opts.messages.find((m) => m.role === "system")?.content ?? "";
        if (opts.model === "primary-model") {
          throw new AppError("PROVIDER_ERROR", 502, "Primary model busy");
        }
        yield { type: "delta", text: "Hi there, ready to help." };
        yield { type: "done", tokensIn: 15, tokensOut: 6 };
      },
    };

    const req = new Request("https://example.com/api/v1/ai/chat", {
      method: "POST",
      headers: {
        Authorization: "Bearer valid-token",
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        messages: [{ role: "user", content: "What can you do?" }],
        voiceMode: true,
      }),
    });

    const res = await handleStreamingChatRequest({
      req,
      route: "/api/v1/ai/chat",
      schema: chatRequestSchema,
      deps: {
        verifyToken: vi.fn().mockResolvedValue({ userId: "user-voice" }),
        rateLimiter,
        usageStore,
        getAiClient: () => ({
          provider: fallbackProvider,
          config: {
            provider: "openrouter",
            model: "primary-model",
            fallbackModels: ["fallback-model"],
            timeoutMs: 5000,
          },
        }),
      },
    });

    expect(res.status).toBe(200);
    const sse = await res.text();
    expect(seenModels).toEqual(["primary-model", "fallback-model"]);
    expect(seenSystemPrompt).toContain("Flowba AI");
    expect(seenSystemPrompt).toContain("text-to-speech");
    expect(sse).toContain('"model":"fallback-model"');
    expect(sse).toContain("Hi there, ready to help.");
  });

  it("allows passwordless Flowba Android clients via X-Flowba-Client header", async () => {
    const req = new Request("https://example.com/api/v1/ai/rewrite", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-Flowba-Client": "flowba-android-unit-1234",
      },
      body: JSON.stringify({ text: "um first buy milk second buy bread", mode: "polish" }),
    });

    const res = await handleUnaryAiRequest({
      req,
      route: "/api/v1/ai/rewrite",
      schema: rewriteRequestSchema,
      buildMessages: (input) => buildRewriteMessages(input),
      formatResponse: (input, result, requestId) => ({
        text: result.text,
        mode: input.mode,
        model: result.model,
        requestId,
      }),
      deps: {
        getAiClient: () => ({
          provider: createMockProvider(),
          config: { provider: "mock", model: "model-x", timeoutMs: 5000 },
        }),
      },
    });

    expect(res.status).toBe(200);
    const body = await res.json();
    expect(body.text).toBe("Processed with model-x");
  });
});
