import { AppError } from "./errors";
import type { RuntimeLimits } from "./config";
import { createSupabaseAdminClient } from "./supabase/server";

export interface RateLimitResult {
  allowed: boolean;
  remaining: number;
  retryAfterSeconds: number;
}

/**
 * Sliding-window in-memory burst rate limiter.
 */
export class InMemoryRateLimiter {
  private readonly hits = new Map<string, number[]>();
  private readonly windowMs: number;

  constructor(windowMs = 60_000) {
    this.windowMs = windowMs;
  }

  consume(
    key: string,
    maxRequests: number,
    nowMs = Date.now()
  ): RateLimitResult {
    const cutoff = nowMs - this.windowMs;
    const existing = this.hits.get(key) ?? [];
    const recent = existing.filter((ts) => ts > cutoff);

    if (recent.length >= maxRequests) {
      this.hits.set(key, recent);
      const oldest = recent[0] ?? nowMs;
      const retryAfterMs = Math.max(1_000, oldest + this.windowMs - nowMs);
      return {
        allowed: false,
        remaining: 0,
        retryAfterSeconds: Math.ceil(retryAfterMs / 1_000),
      };
    }

    recent.push(nowMs);
    this.hits.set(key, recent);

    if (this.hits.size > 10_000) {
      this.prune(cutoff);
    }

    return {
      allowed: true,
      remaining: Math.max(0, maxRequests - recent.length),
      retryAfterSeconds: 0,
    };
  }

  clear(): void {
    this.hits.clear();
  }

  private prune(cutoff: number): void {
    for (const [key, timestamps] of this.hits.entries()) {
      const valid = timestamps.filter((ts) => ts > cutoff);
      if (valid.length === 0) {
        this.hits.delete(key);
      } else {
        this.hits.set(key, valid);
      }
    }
  }
}

export const aiBurstLimiter = new InMemoryRateLimiter(60_000);
export const supportBurstLimiter = new InMemoryRateLimiter(60_000);

export interface DailyUsage {
  userId: string;
  day: string;
  requests: number;
  tokensIn: number;
  tokensOut: number;
}

export interface UsageDelta {
  requests: number;
  tokensIn: number;
  tokensOut: number;
}

export interface UsageStore {
  getDailyUsage(userId: string, day: string): Promise<DailyUsage>;
  incrementDailyUsage(
    userId: string,
    day: string,
    delta: UsageDelta
  ): Promise<void>;
}

export function getUtcDay(date = new Date()): string {
  return date.toISOString().slice(0, 10);
}

export class SupabaseUsageStore implements UsageStore {
  async getDailyUsage(userId: string, day: string): Promise<DailyUsage> {
    const supabase = createSupabaseAdminClient();
    const { data, error } = await supabase
      .from("usage_daily")
      .select("user_id, day, requests, tokens_in, tokens_out")
      .eq("user_id", userId)
      .eq("day", day)
      .maybeSingle();

    if (error) {
      throw new AppError(
        "INTERNAL_ERROR",
        500,
        "Unable to read daily usage quota."
      );
    }

    if (!data) {
      return {
        userId,
        day,
        requests: 0,
        tokensIn: 0,
        tokensOut: 0,
      };
    }

    return {
      userId,
      day,
      requests: Number(data.requests ?? 0),
      tokensIn: Number(data.tokens_in ?? 0),
      tokensOut: Number(data.tokens_out ?? 0),
    };
  }

  async incrementDailyUsage(
    userId: string,
    day: string,
    delta: UsageDelta
  ): Promise<void> {
    const supabase = createSupabaseAdminClient();
    const { error } = await supabase.rpc("increment_usage_daily", {
      p_user_id: userId,
      p_day: day,
      p_requests: delta.requests,
      p_tokens_in: delta.tokensIn,
      p_tokens_out: delta.tokensOut,
    });

    if (error) {
      throw new AppError(
        "INTERNAL_ERROR",
        500,
        "Unable to update daily usage quota."
      );
    }
  }
}

export const defaultUsageStore = new SupabaseUsageStore();

class InMemoryGuestUsageStore implements UsageStore {
  private readonly usageMap = new Map<string, DailyUsage>();

  async getDailyUsage(userId: string, day: string): Promise<DailyUsage> {
    const key = `${userId}:${day}`;
    return (
      this.usageMap.get(key) ?? {
        userId,
        day,
        requests: 0,
        tokensIn: 0,
        tokensOut: 0,
      }
    );
  }

  async incrementDailyUsage(
    userId: string,
    day: string,
    delta: UsageDelta
  ): Promise<void> {
    const key = `${userId}:${day}`;
    const existing = await this.getDailyUsage(userId, day);
    this.usageMap.set(key, {
      userId,
      day,
      requests: existing.requests + delta.requests,
      tokensIn: existing.tokensIn + delta.tokensIn,
      tokensOut: existing.tokensOut + delta.tokensOut,
    });
    if (this.usageMap.size > 10_000) {
      for (const mapKey of this.usageMap.keys()) {
        if (!mapKey.endsWith(`:${day}`)) {
          this.usageMap.delete(mapKey);
        }
      }
    }
  }
}

export const guestUsageStore = new InMemoryGuestUsageStore();

export function resolveUsageStore(userId: string, customStore?: UsageStore): UsageStore {
  if (customStore && customStore !== defaultUsageStore) {
    return customStore;
  }
  return userId.startsWith("guest:") ? guestUsageStore : defaultUsageStore;
}

export async function enforceRateAndQuota(params: {
  userId: string;
  limits: RuntimeLimits;
  rateLimiter?: InMemoryRateLimiter;
  usageStore?: UsageStore;
  now?: Date;
}): Promise<{ day: string; usage: DailyUsage }> {
  const {
    userId,
    limits,
    rateLimiter = aiBurstLimiter,
    usageStore,
    now = new Date(),
  } = params;
  const effectiveStore = resolveUsageStore(userId, usageStore);

  const burst = rateLimiter.consume(userId, limits.rateLimitRpm, now.getTime());
  if (!burst.allowed) {
    throw new AppError(
      "RATE_LIMITED",
      429,
      "Rate limit exceeded. Please wait before sending more requests.",
      burst.retryAfterSeconds
    );
  }

  const day = getUtcDay(now);
  const usage = await effectiveStore.getDailyUsage(userId, day);

  if (usage.requests >= limits.dailyRequestLimit) {
    throw new AppError(
      "QUOTA_EXCEEDED",
      429,
      "Daily request quota exceeded. Quota resets at 00:00 UTC."
    );
  }

  if (usage.tokensIn + usage.tokensOut >= limits.dailyTokenLimit) {
    throw new AppError(
      "QUOTA_EXCEEDED",
      429,
      "Daily token quota exceeded. Quota resets at 00:00 UTC."
    );
  }

  return { day, usage };
}
