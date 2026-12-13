import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const { getUserMock, deleteUserMock, createClientMock } = vi.hoisted(() => {
  const getUser = vi.fn();
  const deleteUser = vi.fn();
  const createClient = vi.fn(() => ({
    auth: {
      getUser,
      admin: {
        deleteUser,
      },
    },
  }));
  return {
    getUserMock: getUser,
    deleteUserMock: deleteUser,
    createClientMock: createClient,
  };
});

vi.mock("@supabase/supabase-js", () => ({
  createClient: createClientMock,
}));

import { DELETE as deleteAccount } from "@/app/api/v1/account/route";

describe("DELETE /api/v1/account", () => {
  const originalEnv = { ...process.env };

  beforeEach(() => {
    process.env = {
      ...originalEnv,
      NEXT_PUBLIC_SUPABASE_URL: "https://example.supabase.co",
      SUPABASE_SERVICE_ROLE_KEY: "test-service-role-key",
    };
    getUserMock.mockReset();
    deleteUserMock.mockReset();
    createClientMock.mockClear();
  });

  afterEach(() => {
    process.env = originalEnv;
    vi.restoreAllMocks();
  });

  it("rejects missing Authorization header with 401 UNAUTHORIZED", async () => {
    const infoSpy = vi.spyOn(console, "info").mockImplementation(() => {});
    const req = new Request("https://example.com/api/v1/account", {
      method: "DELETE",
    });

    const res = await deleteAccount(req);
    expect(res.status).toBe(401);
    expect(res.headers.get("Cache-Control")).toBe("no-store");
    expect(res.headers.get("X-Request-Id")).toBeTruthy();

    const body = await res.json();
    expect(body.error.code).toBe("UNAUTHORIZED");
    expect(deleteUserMock).not.toHaveBeenCalled();
    expect(infoSpy).toHaveBeenCalledTimes(1);
  });

  it("rejects non-Bearer Authorization headers with 401 UNAUTHORIZED", async () => {
    vi.spyOn(console, "info").mockImplementation(() => {});
    const req = new Request("https://example.com/api/v1/account", {
      method: "DELETE",
      headers: { Authorization: "Basic dXNlcjpwYXNz" },
    });

    const res = await deleteAccount(req);
    expect(res.status).toBe(401);
    const body = await res.json();
    expect(body.error.code).toBe("UNAUTHORIZED");
    expect(getUserMock).not.toHaveBeenCalled();
    expect(deleteUserMock).not.toHaveBeenCalled();
  });

  it("rejects invalid or expired Supabase tokens with 401 and never calls deleteUser", async () => {
    vi.spyOn(console, "info").mockImplementation(() => {});
    getUserMock.mockResolvedValueOnce({
      data: { user: null },
      error: { message: "JWT expired" },
    });

    const req = new Request("https://example.com/api/v1/account", {
      method: "DELETE",
      headers: { Authorization: "Bearer expired-token" },
    });

    const res = await deleteAccount(req);
    expect(res.status).toBe(401);
    const body = await res.json();
    expect(body.error.code).toBe("UNAUTHORIZED");
    expect(getUserMock).toHaveBeenCalledWith("expired-token");
    expect(deleteUserMock).not.toHaveBeenCalled();
  });

  it("deletes authenticated user via service_role admin client and logs privacy-safe metadata", async () => {
    const infoSpy = vi.spyOn(console, "info").mockImplementation(() => {});
    getUserMock.mockResolvedValueOnce({
      data: {
        user: {
          id: "550e8400-e29b-41d4-a716-446655440001",
          email: "private-user@example.com",
        },
      },
      error: null,
    });
    deleteUserMock.mockResolvedValueOnce({
      data: { user: null },
      error: null,
    });

    const req = new Request("https://example.com/api/v1/account", {
      method: "DELETE",
      headers: { Authorization: "Bearer valid-user-token" },
    });

    const res = await deleteAccount(req);
    expect(res.status).toBe(200);
    expect(res.headers.get("Cache-Control")).toBe("no-store");
    expect(res.headers.get("Access-Control-Allow-Origin")).toBeNull();
    const requestId = res.headers.get("X-Request-Id");
    expect(requestId).toBeTruthy();

    const body = await res.json();
    expect(body).toMatchObject({
      ok: true,
      deletedUserId: "550e8400-e29b-41d4-a716-446655440001",
      requestId,
    });

    expect(deleteUserMock).toHaveBeenCalledTimes(1);
    expect(deleteUserMock).toHaveBeenCalledWith(
      "550e8400-e29b-41d4-a716-446655440001"
    );

    expect(infoSpy).toHaveBeenCalledTimes(1);
    const loggedRaw = infoSpy.mock.calls[0]?.[0] as string;
    expect(loggedRaw).not.toContain("private-user@example.com");
    const logged = JSON.parse(loggedRaw) as Record<string, unknown>;
    expect(logged).toMatchObject({
      requestId,
      userId: "550e8400-e29b-41d4-a716-446655440001",
      route: "/api/v1/account",
      status: 200,
    });
    expect(typeof logged.latencyMs).toBe("number");
  });

  it("returns 500 INTERNAL_ERROR without leaking upstream error details when deleteUser fails", async () => {
    const errorSpy = vi.spyOn(console, "error").mockImplementation(() => {});
    getUserMock.mockResolvedValueOnce({
      data: {
        user: {
          id: "user-delete-fail",
          email: "secret-email@example.com",
        },
      },
      error: null,
    });
    deleteUserMock.mockResolvedValueOnce({
      data: { user: null },
      error: { message: "Database foreign key constraint internal detail" },
    });

    const req = new Request("https://example.com/api/v1/account", {
      method: "DELETE",
      headers: { Authorization: "Bearer valid-user-token" },
    });

    const res = await deleteAccount(req);
    expect(res.status).toBe(500);
    expect(res.headers.get("Cache-Control")).toBe("no-store");

    const body = await res.json();
    expect(body.error.code).toBe("INTERNAL_ERROR");
    expect(JSON.stringify(body)).not.toContain("foreign key");
    expect(JSON.stringify(body)).not.toContain("secret-email@example.com");

    expect(errorSpy).toHaveBeenCalledTimes(1);
    const loggedRaw = errorSpy.mock.calls[0]?.[0] as string;
    expect(loggedRaw).not.toContain("secret-email@example.com");
    expect(JSON.parse(loggedRaw)).toMatchObject({
      userId: "user-delete-fail",
      route: "/api/v1/account",
      status: 500,
      errorCode: "INTERNAL_ERROR",
    });
  });

  it("returns 500 CONFIG_ERROR when SUPABASE_SERVICE_ROLE_KEY is missing", async () => {
    vi.spyOn(console, "error").mockImplementation(() => {});
    process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY = "test-anon-key";
    delete process.env.SUPABASE_SERVICE_ROLE_KEY;

    getUserMock.mockResolvedValueOnce({
      data: {
        user: { id: "user-no-service-key", email: "user@example.com" },
      },
      error: null,
    });

    const req = new Request("https://example.com/api/v1/account", {
      method: "DELETE",
      headers: { Authorization: "Bearer valid-user-token" },
    });

    const res = await deleteAccount(req);
    expect(res.status).toBe(500);
    const body = await res.json();
    expect(body.error.code).toBe("CONFIG_ERROR");
    expect(deleteUserMock).not.toHaveBeenCalled();
  });
});
