import { NextResponse } from "next/server";

export type ErrorCode =
  | "UNAUTHORIZED"
  | "FORBIDDEN"
  | "BAD_REQUEST"
  | "PAYLOAD_TOO_LARGE"
  | "RATE_LIMITED"
  | "QUOTA_EXCEEDED"
  | "CONFIG_ERROR"
  | "PROVIDER_ERROR"
  | "PROVIDER_TIMEOUT"
  | "INTERNAL_ERROR";

export interface PublicErrorBody {
  error: {
    code: ErrorCode;
    message: string;
    requestId: string;
  };
}

export class AppError extends Error {
  readonly code: ErrorCode;
  readonly status: number;
  readonly retryAfterSeconds?: number;

  constructor(
    code: ErrorCode,
    status: number,
    message: string,
    retryAfterSeconds?: number
  ) {
    super(message);
    this.name = "AppError";
    this.code = code;
    this.status = status;
    this.retryAfterSeconds = retryAfterSeconds;
  }
}

export function normalizeError(err: unknown): AppError {
  if (err instanceof AppError) {
    return err;
  }
  return new AppError(
    "INTERNAL_ERROR",
    500,
    "An unexpected server error occurred."
  );
}

export function jsonError(
  err: unknown,
  requestId: string
): NextResponse<PublicErrorBody> {
  const appErr = normalizeError(err);
  const headers: Record<string, string> = {
    "X-Request-Id": requestId,
    "Cache-Control": "no-store",
  };
  if (appErr.retryAfterSeconds && appErr.retryAfterSeconds > 0) {
    headers["Retry-After"] = String(appErr.retryAfterSeconds);
  }

  return NextResponse.json(
    {
      error: {
        code: appErr.code,
        message: appErr.message,
        requestId,
      },
    },
    { status: appErr.status, headers }
  );
}
