import { z } from "zod";
import { AppError } from "./errors";

export const chatMessageSchema = z.object({
  role: z.enum(["user", "assistant", "system"]),
  content: z.string().trim().min(1, "Message content cannot be empty.").max(32_000),
});

export const chatRequestSchema = z.object({
  messages: z
    .array(chatMessageSchema)
    .min(1, "At least one message is required.")
    .max(50, "Too many messages in conversation."),
  conversationId: z.string().uuid("conversationId must be a valid UUID.").optional(),
  voiceMode: z.boolean().optional(),
});

export const rewriteModeSchema = z.enum([
  "grammar",
  "formal",
  "casual",
  "shorter",
  "longer",
  "polish",
  "custom",
]);

export const rewriteRequestSchema = z
  .object({
    text: z.string().trim().min(1, "Text to rewrite cannot be empty.").max(32_000),
    mode: rewriteModeSchema,
    instruction: z.string().trim().max(1_000).optional(),
  })
  .superRefine((val, ctx) => {
    if (val.mode === "custom" && (!val.instruction || val.instruction.length === 0)) {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        path: ["instruction"],
        message: "Instruction is required when mode is 'custom'.",
      });
    }
  });

export const summarizeRequestSchema = z.object({
  text: z.string().trim().min(1, "Text to summarize cannot be empty.").max(48_000),
});

export const translateRequestSchema = z.object({
  text: z.string().trim().min(1, "Text to translate cannot be empty.").max(32_000),
  source: z.string().trim().min(2).max(64).optional(),
  target: z.string().trim().min(2, "Target language is required.").max(64),
});

export const supportRequestSchema = z.object({
  name: z.string().trim().min(2, "Please provide your name.").max(100),
  email: z.string().trim().email("Please provide a valid email address.").max(200),
  subject: z.string().trim().min(3, "Please provide a brief subject.").max(160),
  message: z
    .string()
    .trim()
    .min(10, "Message must be at least 10 characters.")
    .max(4_000),
  appVersion: z.string().trim().max(40).optional(),
  deviceModel: z.string().trim().max(80).optional(),
  // Honeypot field: real users leave this empty
  website: z.string().max(200).optional(),
});

export type ChatRequest = z.infer<typeof chatRequestSchema>;
export type RewriteMode = z.infer<typeof rewriteModeSchema>;
export type RewriteRequest = z.infer<typeof rewriteRequestSchema>;
export type SummarizeRequest = z.infer<typeof summarizeRequestSchema>;
export type TranslateRequest = z.infer<typeof translateRequestSchema>;
export type SupportRequest = z.infer<typeof supportRequestSchema>;

async function readRequestTextWithLimit(
  req: Request,
  maxBytes: number
): Promise<string> {
  if (!req.body) {
    let rawText: string;
    try {
      rawText = await req.text();
    } catch {
      throw new AppError("BAD_REQUEST", 400, "Failed to read request body.");
    }
    const actualBytes = new TextEncoder().encode(rawText).byteLength;
    if (actualBytes > maxBytes) {
      throw new AppError(
        "PAYLOAD_TOO_LARGE",
        413,
        `Request body exceeds maximum size of ${maxBytes} bytes.`
      );
    }
    return rawText;
  }

  const reader = req.body.getReader();
  const chunks: Uint8Array[] = [];
  let totalBytes = 0;

  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      if (!value) continue;

      totalBytes += value.byteLength;
      if (totalBytes > maxBytes) {
        await reader.cancel().catch(() => {});
        throw new AppError(
          "PAYLOAD_TOO_LARGE",
          413,
          `Request body exceeds maximum size of ${maxBytes} bytes.`
        );
      }
      chunks.push(value);
    }
  } catch (err) {
    if (err instanceof AppError) {
      throw err;
    }
    throw new AppError("BAD_REQUEST", 400, "Failed to read request body.");
  } finally {
    reader.releaseLock();
  }

  const combined = new Uint8Array(totalBytes);
  let offset = 0;
  for (const chunk of chunks) {
    combined.set(chunk, offset);
    offset += chunk.byteLength;
  }

  return new TextDecoder().decode(combined);
}

export async function parseJsonBody<T>(
  req: Request,
  schema: z.ZodSchema<T>,
  maxBytes: number
): Promise<T> {
  const contentType = req.headers.get("content-type")?.trim();
  if (!contentType || !/^application\/json\b/i.test(contentType)) {
    throw new AppError(
      "BAD_REQUEST",
      400,
      "Content-Type header must be application/json."
    );
  }

  const contentLengthHeader = req.headers.get("content-length");
  if (contentLengthHeader) {
    const declaredLength = Number.parseInt(contentLengthHeader, 10);
    if (Number.isFinite(declaredLength) && declaredLength > maxBytes) {
      throw new AppError(
        "PAYLOAD_TOO_LARGE",
        413,
        `Request body exceeds maximum size of ${maxBytes} bytes.`
      );
    }
  }

  const rawText = await readRequestTextWithLimit(req, maxBytes);

  let jsonValue: unknown;
  try {
    jsonValue = rawText.length > 0 ? JSON.parse(rawText) : {};
  } catch {
    throw new AppError("BAD_REQUEST", 400, "Request body must be valid JSON.");
  }

  const parsed = schema.safeParse(jsonValue);
  if (!parsed.success) {
    const firstIssue = parsed.error.issues[0];
    const path = firstIssue?.path?.length ? `${firstIssue.path.join(".")}: ` : "";
    throw new AppError(
      "BAD_REQUEST",
      400,
      `Validation error: ${path}${firstIssue?.message ?? "Invalid request payload."}`
    );
  }

  return parsed.data;
}
