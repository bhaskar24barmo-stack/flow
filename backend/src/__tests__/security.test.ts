import { describe, expect, it } from "vitest";
import nextConfig from "../../next.config";
import { GET as getHealth } from "@/app/api/v1/health/route";
import { AppError } from "@/lib/errors";
import { handleSupportRequest } from "@/lib/support/service";
import { parseJsonBody, summarizeRequestSchema } from "@/lib/validation";

describe("Security Hardening", () => {
  it("configures strict HTTP security headers and disables X-Powered-By", async () => {
    expect(nextConfig.poweredByHeader).toBe(false);
    expect(typeof nextConfig.headers).toBe("function");

    const headerRules = await nextConfig.headers!();
    expect(headerRules.length).toBeGreaterThan(0);

    const rootRule = headerRules.find((rule) => rule.source === "/(.*)");
    expect(rootRule).toBeDefined();

    const headerMap = new Map(
      (rootRule?.headers ?? []).map((h) => [h.key, h.value])
    );

    expect(headerMap.get("X-Content-Type-Options")).toBe("nosniff");
    expect(headerMap.get("X-Frame-Options")).toBe("DENY");
    expect(headerMap.get("Referrer-Policy")).toBe(
      "strict-origin-when-cross-origin"
    );
    expect(headerMap.get("Permissions-Policy")).toBe(
      "camera=(), microphone=(), geolocation=()"
    );
    expect(headerMap.get("Strict-Transport-Security")).toBe(
      "max-age=63072000; includeSubDomains; preload"
    );

    const csp = headerMap.get("Content-Security-Policy") ?? "";
    expect(csp).toContain("default-src 'self'");
    expect(csp).toContain("object-src 'none'");
    expect(csp).toContain("frame-ancestors 'none'");
    expect(csp).toContain("base-uri 'self'");
    expect(csp).toContain("form-action 'self'");
  });

  it("rejects non-JSON Content-Type headers with 400 BAD_REQUEST", async () => {
    const req = new Request("https://example.com/api/v1/ai/summarize", {
      method: "POST",
      headers: { "Content-Type": "text/plain" },
      body: JSON.stringify({ text: "hello world" }),
    });

    await expect(
      parseJsonBody(req, summarizeRequestSchema, 4096)
    ).rejects.toMatchObject({
      code: "BAD_REQUEST",
      status: 400,
    } satisfies Partial<AppError>);
  });

  it("rejects streamed payloads exceeding maxBytes even without Content-Length", async () => {
    const chunk = new TextEncoder().encode("x".repeat(60));
    const stream = new ReadableStream<Uint8Array>({
      start(controller) {
        controller.enqueue(chunk);
        controller.enqueue(chunk);
        controller.close();
      },
    });

    const req = new Request("https://example.com/api/v1/ai/summarize", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: stream,
      duplex: "half",
    } as RequestInit);

    await expect(
      parseJsonBody(req, summarizeRequestSchema, 100)
    ).rejects.toMatchObject({
      code: "PAYLOAD_TOO_LARGE",
      status: 413,
    } satisfies Partial<AppError>);
  });

  it("does not expose wildcard CORS headers on API responses", async () => {
    const healthRes = await getHealth();
    expect(healthRes.headers.get("Access-Control-Allow-Origin")).toBeNull();
    expect(healthRes.headers.get("Cache-Control")).toBe("no-store");

    const badSupportReq = new Request("https://example.com/api/v1/support", {
      method: "POST",
      headers: {
        "Content-Type": "text/plain",
        "x-forwarded-for": "198.51.100.42",
      },
      body: "invalid",
    });

    const errorRes = await handleSupportRequest(badSupportReq);
    expect(errorRes.status).toBe(400);
    expect(errorRes.headers.get("Access-Control-Allow-Origin")).toBeNull();
    expect(errorRes.headers.get("Cache-Control")).toBe("no-store");
    expect(errorRes.headers.get("X-Request-Id")).toBeTruthy();
  });
});
