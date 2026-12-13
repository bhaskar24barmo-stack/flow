import { describe, expect, it } from "vitest";
import type { RuntimeLimits } from "@/lib/config";
import {
  enforceRateAndQuota,
  InMemoryRateLimiter,
  type DailyUsage,
  type UsageStore,
} from "@/lib/rate-limit";

class FakeUsageStore implements UsageStore {
  private readonly records = new Map<string, DailyUsage>();

  seed(usage: DailyUsage): void {
    this.records.set(`${usage.userId}:${usage.day}`, usage);
  }

  async getDailyUsage(userId: string, day: string): Promise<DailyUsage> {
    return (
      this.records.get(`${userId}:${day}`) ?? {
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
    delta: { requests: number; tokensIn: number; tokensOut: number }
  ): Promise<void> {
    const current = await this.getDailyUsage(userId, day);
    this.records.set(`${userId}:${day}`, {
      userId,
      day,
      requests: current.requests + delta.requests,
      tokensIn: current.tokensIn + delta.tokensIn,
      tokensOut: current.tokensOut + delta.tokensOut,
    });
  }
}

const DEFAULT_LIMITS: RuntimeLimits = {
  dailyRequestLimit: 5,
  dailyTokenLimit: 1000,
  rateLimitRpm: 2,
  supportRateLimitRpm: 5,
  maxRequestBytes: 65_536,
  maxAudioBytes: 10 * 1024 * 1024,
  aiTimeoutMs: 10_000,
};

describe("Rate limiting and daily quotas", () => {
  it("enforces in-memory RPM burst limit and resets after window", () => {
    const limiter = new InMemoryRateLimiter(60_000);
    const t0 = 1_700_000_000_000;

    expect(limiter.consume("u1", 2, t0).allowed).toBe(true);
    expect(limiter.consume("u1", 2, t0 + 100).allowed).toBe(true);

    const blocked = limiter.consume("u1", 2, t0 + 200);
    expect(blocked.allowed).toBe(false);
    expect(blocked.retryAfterSeconds).toBeGreaterThan(0);

    // After 61 seconds the sliding window resets
    expect(limiter.consume("u1", 2, t0 + 61_000).allowed).toBe(true);
  });

  it("blocks requests when burst RPM is exceeded", async () => {
    const limiter = new InMemoryRateLimiter(60_000);
    const store = new FakeUsageStore();
    const now = new Date("2026-12-12T12:00:00Z");

    await enforceRateAndQuota({
      userId: "u1",
      limits: DEFAULT_LIMITS,
      rateLimiter: limiter,
      usageStore: store,
      now,
    });
    await enforceRateAndQuota({
      userId: "u1",
      limits: DEFAULT_LIMITS,
      rateLimiter: limiter,
      usageStore: store,
      now,
    });

    await expect(
      enforceRateAndQuota({
        userId: "u1",
        limits: DEFAULT_LIMITS,
        rateLimiter: limiter,
        usageStore: store,
        now,
      })
    ).rejects.toMatchObject({ code: "RATE_LIMITED", status: 429 });
  });

  it("blocks when daily request quota is reached", async () => {
    const limiter = new InMemoryRateLimiter(60_000);
    const store = new FakeUsageStore();
    store.seed({
      userId: "u1",
      day: "2026-12-12",
      requests: 5,
      tokensIn: 100,
      tokensOut: 100,
    });

    await expect(
      enforceRateAndQuota({
        userId: "u1",
        limits: DEFAULT_LIMITS,
        rateLimiter: limiter,
        usageStore: store,
        now: new Date("2026-12-12T15:00:00Z"),
      })
    ).rejects.toMatchObject({ code: "QUOTA_EXCEEDED", status: 429 });
  });

  it("blocks when daily token quota is reached", async () => {
    const limiter = new InMemoryRateLimiter(60_000);
    const store = new FakeUsageStore();
    store.seed({
      userId: "u1",
      day: "2026-12-12",
      requests: 1,
      tokensIn: 600,
      tokensOut: 400,
    });

    await expect(
      enforceRateAndQuota({
        userId: "u1",
        limits: DEFAULT_LIMITS,
        rateLimiter: limiter,
        usageStore: store,
        now: new Date("2026-12-12T15:00:00Z"),
      })
    ).rejects.toMatchObject({ code: "QUOTA_EXCEEDED", status: 429 });
  });
});
