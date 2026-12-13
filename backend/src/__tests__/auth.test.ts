import { describe, expect, it, vi } from "vitest";
import { authenticateRequest } from "@/lib/auth";
import { AppError } from "@/lib/errors";

describe("Authentication", () => {
  it("rejects requests missing Authorization header with 401", async () => {
    const req = new Request("https://example.com/api/v1/ai/chat", {
      method: "POST",
    });

    await expect(authenticateRequest(req)).rejects.toMatchObject({
      code: "UNAUTHORIZED",
      status: 401,
    } satisfies Partial<AppError>);
  });

  it("rejects non-Bearer Authorization headers with 401", async () => {
    const req = new Request("https://example.com/api/v1/ai/chat", {
      method: "POST",
      headers: { Authorization: "Basic abc123" },
    });

    await expect(authenticateRequest(req)).rejects.toMatchObject({
      code: "UNAUTHORIZED",
      status: 401,
    } satisfies Partial<AppError>);
  });

  it("rejects invalid Supabase tokens with 401", async () => {
    const req = new Request("https://example.com/api/v1/ai/chat", {
      method: "POST",
      headers: { Authorization: "Bearer bad-token" },
    });

    const failingVerifier = vi.fn().mockRejectedValue(
      new AppError("UNAUTHORIZED", 401, "Invalid token")
    );

    await expect(authenticateRequest(req, failingVerifier)).rejects.toMatchObject({
      code: "UNAUTHORIZED",
      status: 401,
    } satisfies Partial<AppError>);
    expect(failingVerifier).toHaveBeenCalledWith("bad-token");
  });

  it("returns authenticated userId when Supabase token is valid", async () => {
    const req = new Request("https://example.com/api/v1/ai/chat", {
      method: "POST",
      headers: { Authorization: "Bearer valid-jwt-token" },
    });

    const verifier = vi.fn().mockResolvedValue({
      userId: "user-123",
      email: "user@example.com",
    });

    const user = await authenticateRequest(req, verifier);
    expect(user).toEqual({ userId: "user-123", email: "user@example.com" });
    expect(verifier).toHaveBeenCalledWith("valid-jwt-token");
  });
});
