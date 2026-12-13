import type { ErrorCode } from "./errors";

export interface ApiLogEvent {
  requestId: string;
  userId?: string;
  route: string;
  status: number;
  latencyMs: number;
  tokensIn?: number;
  tokensOut?: number;
  errorCode?: ErrorCode;
}

/**
 * Privacy-safe structured logger.
 * Never logs message content, prompts, transcripts, or credentials.
 */
export function logApiEvent(event: ApiLogEvent): void {
  const payload = {
    timestamp: new Date().toISOString(),
    requestId: event.requestId,
    userId: event.userId ?? "anonymous",
    route: event.route,
    status: event.status,
    latencyMs: Math.max(0, Math.round(event.latencyMs)),
    tokensIn: event.tokensIn ?? 0,
    tokensOut: event.tokensOut ?? 0,
    ...(event.errorCode ? { errorCode: event.errorCode } : {}),
  };

  const line = JSON.stringify(payload);
  if (event.status >= 500) {
    console.error(line);
  } else {
    console.info(line);
  }
}
