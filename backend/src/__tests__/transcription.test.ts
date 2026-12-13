import { describe, expect, it, vi } from "vitest";
import {
  handleAudioTranscriptionRequest,
  normalizeSttLanguage,
} from "@/lib/ai/transcription";
import { InMemoryRateLimiter, type UsageStore } from "@/lib/rate-limit";

function createUsageStore(): UsageStore {
  return {
    async getDailyUsage(userId, day) {
      return { userId, day, requests: 0, tokensIn: 0, tokensOut: 0 };
    },
    async incrementDailyUsage() {},
  };
}

function buildAudioRequest(params: {
  audioBytes: Uint8Array;
  fileName?: string;
  mimeType?: string;
  language?: string;
  authHeader?: string;
}): Request {
  const copy = new Uint8Array(params.audioBytes.byteLength);
  copy.set(params.audioBytes);
  const form = new FormData();
  form.append(
    "file",
    new Blob([copy.buffer], { type: params.mimeType ?? "audio/wav" }),
    params.fileName ?? "clip.wav"
  );
  if (params.language !== undefined) {
    form.append("language", params.language);
  }

  return new Request("https://example.com/api/v1/stt", {
    method: "POST",
    headers: params.authHeader !== "" ? { Authorization: params.authHeader ?? "Bearer valid-jwt" } : {},
    body: form,
  });
}

describe("POST /api/v1/stt (Groq Whisper proxy)", () => {
  it("normalizes BCP-47 speech tags to ISO-639-1 codes", () => {
    expect(normalizeSttLanguage("en-IN")).toBe("en");
    expect(normalizeSttLanguage("hi-IN")).toBe("hi");
    expect(normalizeSttLanguage("bn-IN")).toBe("bn");
    expect(normalizeSttLanguage("auto")).toBeUndefined();
    expect(normalizeSttLanguage("")).toBeUndefined();
  });

  it("rejects unauthenticated requests with 401", async () => {
    const req = buildAudioRequest({
      audioBytes: new Uint8Array([1, 2, 3, 4]),
      language: "en-IN",
      authHeader: "",
    });
    const res = await handleAudioTranscriptionRequest(req);
    expect(res.status).toBe(401);
  });

  it("rejects empty audio and unsupported formats cleanly", async () => {
    const emptyReq = buildAudioRequest({
      audioBytes: new Uint8Array(0),
      fileName: "empty.wav",
    });
    const emptyRes = await handleAudioTranscriptionRequest(emptyReq, {
      verifyToken: vi.fn().mockResolvedValue({ userId: "u1" }),
      rateLimiter: new InMemoryRateLimiter(60_000),
      usageStore: createUsageStore(),
      getGroqKey: () => "gsk_test",
    });
    expect(emptyRes.status).toBe(400);

    const badFmtReq = buildAudioRequest({
      audioBytes: new Uint8Array(16),
      fileName: "malware.exe",
      mimeType: "application/octet-stream",
    });
    const badFmtRes = await handleAudioTranscriptionRequest(badFmtReq, {
      verifyToken: vi.fn().mockResolvedValue({ userId: "u1" }),
      rateLimiter: new InMemoryRateLimiter(60_000),
      usageStore: createUsageStore(),
      getGroqKey: () => "gsk_test",
    });
    expect(badFmtRes.status).toBe(400);
  });

  it("allows audio larger than 64KB MAX_REQUEST_BYTES up to 10MB and forwards to Groq", async () => {
    let seenUrl = "";
    let seenModel: FormDataEntryValue | null = null;
    let seenLang: FormDataEntryValue | null = null;
    let seenFormat: FormDataEntryValue | null = null;
    let seenAuth = "";

    const mockFetch: typeof fetch = async (input, init) => {
      seenUrl = String(input);
      seenAuth = String(
        (init?.headers as Record<string, string>)?.Authorization ?? ""
      );
      const body = init?.body as FormData;
      seenModel = body.get("model");
      seenLang = body.get("language");
      seenFormat = body.get("response_format");
      return new Response(
        JSON.stringify({ text: "  Send that report now. " }),
        { status: 200, headers: { "Content-Type": "application/json" } }
      );
    };

    const req = buildAudioRequest({
      audioBytes: new Uint8Array(100_000), // > 64 KB
      fileName: "voice.m4a",
      mimeType: "audio/mp4",
      language: "bn-IN",
    });
    const res = await handleAudioTranscriptionRequest(req, {
      verifyToken: vi.fn().mockResolvedValue({ userId: "u1" }),
      rateLimiter: new InMemoryRateLimiter(60_000),
      usageStore: createUsageStore(),
      getGroqKey: () => "gsk_server_secret",
      fetchImpl: mockFetch,
    });

    expect(res.status).toBe(200);
    const json = await res.json();
    expect(json.text).toBe("Send that report now.");
    expect(json.language).toBe("bn");
    expect(typeof json.durationMs).toBe("number");
    expect(typeof json.requestId).toBe("string");
    expect(seenUrl).toBe("https://api.groq.com/openai/v1/audio/transcriptions");
    expect(seenAuth).toBe("Bearer gsk_server_secret");
    expect(seenModel).toBe("whisper-large-v3-turbo");
    expect(seenLang).toBe("bn");
    expect(seenFormat).toBe("json");
  });

  it("enforces per-minute rate limit and maps Groq 401/429/5xx/timeout cleanly", async () => {
    const limiter = new InMemoryRateLimiter(60_000);
    const verify = vi.fn().mockResolvedValue({ userId: "u-rl" });
    const usageStore = createUsageStore();

    const r401 = await handleAudioTranscriptionRequest(
      buildAudioRequest({ audioBytes: new Uint8Array(32), language: "en-IN" }),
      {
        verifyToken: verify,
        rateLimiter: limiter,
        usageStore,
        getGroqKey: () => "gsk_bad_secret",
        fetchImpl: async () => new Response("invalid api key", { status: 401 }),
      }
    );
    expect(r401.status).toBe(502);
    expect(await r401.text()).not.toContain("gsk_bad_secret");

    const r429 = await handleAudioTranscriptionRequest(
      buildAudioRequest({ audioBytes: new Uint8Array(32), language: "en-IN" }),
      {
        verifyToken: verify,
        rateLimiter: limiter,
        usageStore,
        getGroqKey: () => "gsk_secret",
        fetchImpl: async () =>
          new Response("rate limited", {
            status: 429,
            headers: { "Retry-After": "12" },
          }),
      }
    );
    expect(r429.status).toBe(429);

    const r500 = await handleAudioTranscriptionRequest(
      buildAudioRequest({ audioBytes: new Uint8Array(32), language: "en-IN" }),
      {
        verifyToken: verify,
        rateLimiter: limiter,
        usageStore,
        getGroqKey: () => "gsk_secret",
        fetchImpl: async () => new Response("upstream failure", { status: 503 }),
      }
    );
    expect(r500.status).toBe(502);

    const rTimeout = await handleAudioTranscriptionRequest(
      buildAudioRequest({ audioBytes: new Uint8Array(32), language: "en-IN" }),
      {
        verifyToken: verify,
        rateLimiter: limiter,
        usageStore,
        getGroqKey: () => "gsk_secret",
        fetchImpl: async () => {
          const err = new Error("Aborted");
          err.name = "AbortError";
          throw err;
        },
      }
    );
    expect(rTimeout.status).toBe(504);

    // Exhaust burst limit (mock small limit via env)
    process.env.RATE_LIMIT_RPM = "1";
    try {
      const tinyLimiter = new InMemoryRateLimiter(60_000);
      await handleAudioTranscriptionRequest(
        buildAudioRequest({ audioBytes: new Uint8Array(32) }),
        {
          verifyToken: verify,
          rateLimiter: tinyLimiter,
          usageStore,
          getGroqKey: () => "gsk_secret",
          fetchImpl: async () => new Response(JSON.stringify({ text: "ok" })),
        }
      );
      const blocked = await handleAudioTranscriptionRequest(
        buildAudioRequest({ audioBytes: new Uint8Array(32) }),
        {
          verifyToken: verify,
          rateLimiter: tinyLimiter,
          usageStore,
          getGroqKey: () => "gsk_secret",
          fetchImpl: async () => new Response(JSON.stringify({ text: "ok" })),
        }
      );
      expect(blocked.status).toBe(429);
    } finally {
      delete process.env.RATE_LIMIT_RPM;
    }
  });
});
