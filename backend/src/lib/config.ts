import { AppError } from "./errors";

export interface RuntimeLimits {
  dailyRequestLimit: number;
  dailyTokenLimit: number;
  rateLimitRpm: number;
  supportRateLimitRpm: number;
  maxRequestBytes: number;
  maxAudioBytes: number;
  aiTimeoutMs: number;
}

export interface AiRuntimeConfig {
  provider: string;
  model: string;
  timeoutMs: number;
  fallbackModels?: string[];
}

function parsePositiveInt(raw: string | undefined, fallback: number): number {
  if (!raw) return fallback;
  const parsed = Number.parseInt(raw, 10);
  if (!Number.isFinite(parsed) || parsed <= 0) {
    return fallback;
  }
  return parsed;
}

export function getRuntimeLimits(): RuntimeLimits {
  return {
    dailyRequestLimit: parsePositiveInt(process.env.DAILY_REQUEST_LIMIT, 100),
    dailyTokenLimit: parsePositiveInt(process.env.DAILY_TOKEN_LIMIT, 250_000),
    rateLimitRpm: parsePositiveInt(process.env.RATE_LIMIT_RPM, 20),
    supportRateLimitRpm: parsePositiveInt(process.env.SUPPORT_RATE_LIMIT_RPM, 5),
    maxRequestBytes: parsePositiveInt(process.env.MAX_REQUEST_BYTES, 65_536),
    maxAudioBytes: parsePositiveInt(process.env.MAX_AUDIO_BYTES, 10 * 1024 * 1024),
    aiTimeoutMs: parsePositiveInt(process.env.AI_TIMEOUT_MS, 25_000),
  };
}

export function getAiRuntimeConfig(): AiRuntimeConfig {
  const provider = process.env.AI_PROVIDER?.trim().toLowerCase();
  const model = process.env.AI_MODEL?.trim();

  if (!provider) {
    throw new AppError(
      "CONFIG_ERROR",
      500,
      "AI service configuration is incomplete: AI_PROVIDER is missing."
    );
  }
  if (!model) {
    throw new AppError(
      "CONFIG_ERROR",
      500,
      "AI service configuration is incomplete: AI_MODEL is missing."
    );
  }

  const { aiTimeoutMs } = getRuntimeLimits();
  const fallbackModels = (process.env.AI_FALLBACK_MODELS ?? "")
    .split(",")
    .map((m) => m.trim())
    .filter((m) => m.length > 0 && m !== model);

  return {
    provider,
    model,
    timeoutMs: aiTimeoutMs,
    ...(fallbackModels.length > 0 ? { fallbackModels } : {}),
  };
}

export function getRequiredEnv(name: string, publicContext: string): string {
  const value = process.env[name]?.trim();
  if (!value) {
    throw new AppError(
      "CONFIG_ERROR",
      500,
      `${publicContext} is not configured on the server.`
    );
  }
  return value;
}
