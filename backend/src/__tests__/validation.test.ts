import { describe, expect, it } from "vitest";
import { AppError } from "@/lib/errors";
import {
  chatRequestSchema,
  parseJsonBody,
  rewriteRequestSchema,
  summarizeRequestSchema,
  supportRequestSchema,
  translateRequestSchema,
} from "@/lib/validation";

describe("Zod request validation", () => {
  it("validates chat requests and optional UUID conversationId", () => {
    const valid = chatRequestSchema.safeParse({
      messages: [{ role: "user", content: "Hello WhisperFlow" }],
      conversationId: "550e8400-e29b-41d4-a716-446655440000",
    });
    expect(valid.success).toBe(true);

    const invalidRole = chatRequestSchema.safeParse({
      messages: [{ role: "tool", content: "nope" }],
    });
    expect(invalidRole.success).toBe(false);

    const invalidUuid = chatRequestSchema.safeParse({
      messages: [{ role: "user", content: "Hi" }],
      conversationId: "not-a-uuid",
    });
    expect(invalidUuid.success).toBe(false);
  });

  it("enforces rewrite modes and requires instruction for custom mode", () => {
    expect(
      rewriteRequestSchema.safeParse({
        text: "me go store yesterday",
        mode: "grammar",
      }).success
    ).toBe(true);

    expect(
      rewriteRequestSchema.safeParse({
        text: "um yeah lets meet at 3 actually 4 pm tomorrow",
        mode: "polish",
      }).success
    ).toBe(true);

    const missingInstruction = rewriteRequestSchema.safeParse({
      text: "Hello world",
      mode: "custom",
    });
    expect(missingInstruction.success).toBe(false);

    expect(
      rewriteRequestSchema.safeParse({
        text: "Hello world",
        mode: "custom",
        instruction: "Turn into a haiku",
      }).success
    ).toBe(true);
  });

  it("validates summarize and translate schemas", () => {
    expect(
      summarizeRequestSchema.safeParse({ text: "Long meeting notes..." }).success
    ).toBe(true);
    expect(summarizeRequestSchema.safeParse({ text: "   " }).success).toBe(false);

    expect(
      translateRequestSchema.safeParse({
        text: "Good morning",
        target: "Hindi",
      }).success
    ).toBe(true);
    expect(
      translateRequestSchema.safeParse({
        text: "Good morning",
        source: "English",
        target: "Telugu",
      }).success
    ).toBe(true);
  });

  it("validates support form payload", () => {
    const valid = supportRequestSchema.safeParse({
      name: "Priya",
      email: "priya@example.com",
      subject: "Mic permission question",
      message: "How do I enable restricted settings on Android 14?",
      appVersion: "v1.0.0-beta",
      deviceModel: "Pixel 8",
      website: "",
    });
    expect(valid.success).toBe(true);

    const invalidEmail = supportRequestSchema.safeParse({
      name: "Priya",
      email: "not-an-email",
      subject: "Help",
      message: "Long enough message here.",
    });
    expect(invalidEmail.success).toBe(false);
  });

  it("rejects oversized request bodies with 413 PAYLOAD_TOO_LARGE", async () => {
    const oversizedReq = new Request("https://example.com/api/v1/ai/summarize", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "a".repeat(500) }),
    });

    await expect(
      parseJsonBody(oversizedReq, summarizeRequestSchema, 100)
    ).rejects.toMatchObject({
      code: "PAYLOAD_TOO_LARGE",
      status: 413,
    } satisfies Partial<AppError>);
  });

  it("rejects malformed JSON with 400 BAD_REQUEST", async () => {
    const badJsonReq = new Request("https://example.com/api/v1/ai/summarize", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: "{not valid json",
    });

    await expect(
      parseJsonBody(badJsonReq, summarizeRequestSchema, 4096)
    ).rejects.toMatchObject({
      code: "BAD_REQUEST",
      status: 400,
    } satisfies Partial<AppError>);
  });
});
