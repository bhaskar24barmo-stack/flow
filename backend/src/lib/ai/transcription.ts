import { randomUUID } from "node:crypto";
import { NextResponse } from "next/server";
import { authenticateRequest } from "@/lib/auth";
import { getRequiredEnv, getRuntimeLimits } from "@/lib/config";
import { AppError, jsonError, normalizeError } from "@/lib/errors";
import { logApiEvent } from "@/lib/logger";
import {
  aiBurstLimiter,
  defaultUsageStore,
  enforceRateAndQuota,
  type InMemoryRateLimiter,
  type UsageStore,
} from "@/lib/rate-limit";
import type { TokenVerifier } from "@/lib/supabase/server";

const GROQ_TRANSCRIPTIONS_URL =
  "https://api.groq.com/openai/v1/audio/transcriptions";
const GROQ_WHISPER_MODEL = "whisper-large-v3-turbo";
const GROQ_TIMEOUT_MS = 30_000;

const SUPPORTED_AUDIO_FORMATS: Record<string, { ext: string; mime: string }> = {
  wav: { ext: "wav", mime: "audio/wav" },
  "x-wav": { ext: "wav", mime: "audio/wav" },
  wave: { ext: "wav", mime: "audio/wav" },
  m4a: { ext: "m4a", mime: "audio/mp4" },
  mp4: { ext: "m4a", mime: "audio/mp4" },
  webm: { ext: "webm", mime: "audio/webm" },
  ogg: { ext: "ogg", mime: "audio/ogg" },
  opus: { ext: "ogg", mime: "audio/ogg" },
};

export interface TranscriptionDeps {
  verifyToken?: TokenVerifier;
  rateLimiter?: InMemoryRateLimiter;
  usageStore?: UsageStore;
  fetchImpl?: typeof fetch;
  getGroqKey?: () => string;
}

export function normalizeSttLanguage(
  raw: string | null | undefined
): string | undefined {
  if (!raw) return undefined;
  const trimmed = raw.trim().toLowerCase();
  if (!trimmed || trimmed === "auto") return undefined;
  const base = trimmed.split(/[-_]/)[0]?.trim() ?? "";
  if (!/^[a-z]{2,3}$/.test(base)) return undefined;
  return base;
}

function detectAudioFormat(
  uploaded: Blob
): { ext: string; mime: string } | null {
  const fileName =
    "name" in uploaded && typeof uploaded.name === "string"
      ? uploaded.name.trim().toLowerCase()
      : "";
  const extMatch = fileName.match(/\.([a-z0-9]+)$/);
  if (extMatch?.[1] && SUPPORTED_AUDIO_FORMATS[extMatch[1]]) {
    return SUPPORTED_AUDIO_FORMATS[extMatch[1]];
  }
  const typeNorm = uploaded.type.split(";")[0]?.trim().toLowerCase() ?? "";
  if (typeNorm.startsWith("audio/") || typeNorm.startsWith("video/webm")) {
    const subtype = typeNorm.split("/")[1] ?? "";
    if (SUPPORTED_AUDIO_FORMATS[subtype]) {
      return SUPPORTED_AUDIO_FORMATS[subtype];
    }
  }
  return null;
}

export async function handleAudioTranscriptionRequest(
  req: Request,
  deps?: TranscriptionDeps,
  route = "/api/v1/stt"
): Promise<NextResponse> {
  const requestId = randomUUID();
  const startedAt = Date.now();
  let userId: string | undefined;

  try {
    const limits = getRuntimeLimits();
    const user = await authenticateRequest(req, deps?.verifyToken);
    userId = user.userId;

    const { day } = await enforceRateAndQuota({
      userId,
      limits,
      rateLimiter: deps?.rateLimiter ?? aiBurstLimiter,
      usageStore: deps?.usageStore ?? defaultUsageStore,
    });

    let form: FormData;
    try {
      form = await req.formData();
    } catch {
      throw new AppError(
        "BAD_REQUEST",
        400,
        "Request must be multipart/form-data with an audio file."
      );
    }

    const uploaded = form.get("file");
    if (!(uploaded instanceof Blob)) {
      throw new AppError("BAD_REQUEST", 400, "Missing 'file' audio field.");
    }

    if (uploaded.size <= 0) {
      throw new AppError("BAD_REQUEST", 400, "Audio clip is empty.");
    }
    if (uploaded.size > limits.maxAudioBytes) {
      throw new AppError(
        "PAYLOAD_TOO_LARGE",
        413,
        `Audio clip exceeds maximum size of ${limits.maxAudioBytes} bytes.`
      );
    }

    const format = detectAudioFormat(uploaded);
    if (!format) {
      throw new AppError(
        "BAD_REQUEST",
        400,
        "Unsupported audio format. Allowed formats: wav, m4a, webm, ogg."
      );
    }

    const groqKey = deps?.getGroqKey
      ? deps.getGroqKey()
      : getRequiredEnv("GROQ_API_KEY", "Groq speech-to-text API key");

    const langEntry = form.get("language");
    const language = normalizeSttLanguage(
      typeof langEntry === "string" ? langEntry : undefined
    );

    const bytes = await uploaded.arrayBuffer();
    const outbound = new FormData();
    outbound.append(
      "file",
      new Blob([bytes], { type: format.mime }),
      `recording.${format.ext}`
    );
    outbound.append("model", GROQ_WHISPER_MODEL);
    outbound.append("response_format", "json");
    if (language) {
      outbound.append("language", language);
    }

    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), GROQ_TIMEOUT_MS);
    const onParentAbort = () => controller.abort();
    req.signal.addEventListener("abort", onParentAbort, { once: true });

    let upstreamRes: Response;
    try {
      const fetchFn = deps?.fetchImpl ?? fetch;
      upstreamRes = await fetchFn(GROQ_TRANSCRIPTIONS_URL, {
        method: "POST",
        headers: {
          Authorization: `Bearer ${groqKey}`,
        },
        body: outbound,
        signal: controller.signal,
      });
    } catch (err) {
      if (err instanceof Error && err.name === "AbortError") {
        throw new AppError(
          "PROVIDER_TIMEOUT",
          504,
          "Speech transcription timed out after 30 seconds."
        );
      }
      throw new AppError(
        "PROVIDER_ERROR",
        502,
        "Speech transcription service could not be reached."
      );
    } finally {
      clearTimeout(timer);
      req.signal.removeEventListener("abort", onParentAbort);
    }

    if (!upstreamRes.ok) {
      if (upstreamRes.status === 401 || upstreamRes.status === 403) {
        throw new AppError(
          "PROVIDER_ERROR",
          502,
          "Speech transcription provider rejected the configured GROQ_API_KEY."
        );
      }
      if (upstreamRes.status === 429) {
        const retryRaw = upstreamRes.headers.get("retry-after");
        const retrySec = retryRaw ? Number.parseInt(retryRaw, 10) : 15;
        throw new AppError(
          "RATE_LIMITED",
          429,
          "Speech service rate limit reached. Please retry shortly.",
          Number.isFinite(retrySec) && retrySec > 0 ? retrySec : 15
        );
      }
      throw new AppError(
        "PROVIDER_ERROR",
        502,
        "Speech transcription failed upstream. Please try again."
      );
    }

    let payload: { text?: unknown; language?: unknown; duration?: unknown };
    try {
      payload = (await upstreamRes.json()) as {
        text?: unknown;
        language?: unknown;
        duration?: unknown;
      };
    } catch {
      throw new AppError(
        "PROVIDER_ERROR",
        502,
        "Speech transcription returned an invalid response."
      );
    }

    const transcript =
      typeof payload.text === "string" ? payload.text.trim() : "";
    const resolvedLanguage =
      language ??
      (typeof payload.language === "string" && payload.language.trim()
        ? payload.language.trim()
        : "auto");
    const latencyMs = Date.now() - startedAt;

    const usageStore = deps?.usageStore ?? defaultUsageStore;
    await usageStore.incrementDailyUsage(userId, day, {
      requests: 1,
      tokensIn: 0,
      tokensOut: 0,
    });

    logApiEvent({
      requestId,
      userId,
      route,
      status: 200,
      latencyMs,
      tokensIn: 0,
      tokensOut: 0,
    });

    return NextResponse.json(
      {
        text: transcript,
        language: resolvedLanguage,
        durationMs: latencyMs,
        requestId,
      },
      {
        status: 200,
        headers: {
          "X-Request-Id": requestId,
          "Cache-Control": "no-store",
        },
      }
    );
  } catch (err) {
    const appErr = normalizeError(err);
    logApiEvent({
      requestId,
      userId,
      route,
      status: appErr.status,
      latencyMs: Date.now() - startedAt,
      tokensIn: 0,
      tokensOut: 0,
      errorCode: appErr.code,
    });
    return jsonError(appErr, requestId);
  }
}
