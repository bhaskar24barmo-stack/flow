import { randomUUID } from "node:crypto";
import { NextResponse } from "next/server";
import { getRuntimeLimits } from "@/lib/config";
import { AppError, jsonError, normalizeError } from "@/lib/errors";
import { logApiEvent } from "@/lib/logger";
import {
  supportBurstLimiter,
  type InMemoryRateLimiter,
} from "@/lib/rate-limit";
import { createSupabaseAdminClient } from "@/lib/supabase/server";
import { parseJsonBody, supportRequestSchema, type SupportRequest } from "@/lib/validation";

export interface SupportMessageRecord {
  id: string;
  name: string;
  email: string;
  subject: string;
  message: string;
}

function formatSupportBody(input: SupportRequest): string {
  const meta: string[] = [];
  if (input.appVersion) meta.push(`App Version: ${input.appVersion}`);
  if (input.deviceModel) meta.push(`Device: ${input.deviceModel}`);
  if (meta.length === 0) return input.message;
  return `${input.message}\n\n---\n${meta.join("\n")}`;
}

export interface SupportStore {
  insertSupportMessage(record: SupportMessageRecord): Promise<void>;
}

export class SupabaseSupportStore implements SupportStore {
  async insertSupportMessage(record: SupportMessageRecord): Promise<void> {
    const supabase = createSupabaseAdminClient();
    const { error } = await supabase.from("support_messages").insert(record);
    if (error) {
      throw new AppError(
        "INTERNAL_ERROR",
        500,
        "Unable to save your support request right now. Please try again later."
      );
    }
  }
}

export const defaultSupportStore = new SupabaseSupportStore();

export interface SupportHandlerDeps {
  rateLimiter?: InMemoryRateLimiter;
  store?: SupportStore;
}

function getClientIp(req: Request): string {
  const forwarded = req.headers.get("x-forwarded-for");
  if (forwarded) {
    const first = forwarded.split(",")[0]?.trim();
    if (first) return first;
  }
  const realIp = req.headers.get("x-real-ip")?.trim();
  return realIp || "unknown-ip";
}

export async function handleSupportRequest(
  req: Request,
  deps?: SupportHandlerDeps
): Promise<NextResponse> {
  const requestId = randomUUID();
  const startedAt = Date.now();

  try {
    const limits = getRuntimeLimits();
    const limiter = deps?.rateLimiter ?? supportBurstLimiter;
    const ip = getClientIp(req);

    const rateCheck = limiter.consume(ip, limits.supportRateLimitRpm);
    if (!rateCheck.allowed) {
      throw new AppError(
        "RATE_LIMITED",
        429,
        "Too many support requests submitted. Please try again in a few minutes.",
        rateCheck.retryAfterSeconds
      );
    }

    const input: SupportRequest = await parseJsonBody(
      req,
      supportRequestSchema,
      limits.maxRequestBytes
    );

    // Honeypot triggered: silently succeed without storing spam
    if (input.website && input.website.trim().length > 0) {
      logApiEvent({
        requestId,
        route: "/api/v1/support",
        status: 200,
        latencyMs: Date.now() - startedAt,
      });
      return NextResponse.json(
        {
          ok: true,
          ticketId: requestId,
          message: "Support request received.",
        },
        { status: 200, headers: { "X-Request-Id": requestId } }
      );
    }

    const store = deps?.store ?? defaultSupportStore;
    await store.insertSupportMessage({
      id: requestId,
      name: input.name,
      email: input.email,
      subject: input.subject,
      message: formatSupportBody(input),
    });

    logApiEvent({
      requestId,
      route: "/api/v1/support",
      status: 201,
      latencyMs: Date.now() - startedAt,
    });

    return NextResponse.json(
      {
        ok: true,
        ticketId: requestId,
        message: "Thank you. Your support message has been received.",
      },
      { status: 201, headers: { "X-Request-Id": requestId } }
    );
  } catch (err) {
    const appErr = normalizeError(err);
    logApiEvent({
      requestId,
      route: "/api/v1/support",
      status: appErr.status,
      latencyMs: Date.now() - startedAt,
      errorCode: appErr.code,
    });
    return jsonError(appErr, requestId);
  }
}
