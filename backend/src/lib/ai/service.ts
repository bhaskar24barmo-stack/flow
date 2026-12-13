import { randomUUID } from "node:crypto";
import { NextResponse } from "next/server";
import type { z } from "zod";
import { authenticateRequest } from "@/lib/auth";
import { getRuntimeLimits, type AiRuntimeConfig } from "@/lib/config";
import { AppError, jsonError, normalizeError } from "@/lib/errors";
import { logApiEvent } from "@/lib/logger";
import {
  aiBurstLimiter,
  defaultUsageStore,
  enforceRateAndQuota,
  type InMemoryRateLimiter,
  type UsageStore,
} from "@/lib/rate-limit";
import type { TokenVerifier } from "@/lib/supabase/server";
import { parseJsonBody } from "@/lib/validation";
import { buildChatMessages } from "./prompts";
import { getConfiguredAiClient } from "./registry";
import type { LlmMessage, LlmProvider, LlmResult } from "./types";

function isRetryableModelFailure(err: unknown): boolean {
  const appErr = normalizeError(err);
  return appErr.code === "PROVIDER_ERROR" || appErr.code === "PROVIDER_TIMEOUT";
}

function resolveCandidateModels(config: AiRuntimeConfig): string[] {
  return [config.model, ...(config.fallbackModels ?? [])];
}

export interface AiHandlerDeps {
  verifyToken?: TokenVerifier;
  rateLimiter?: InMemoryRateLimiter;
  usageStore?: UsageStore;
  getAiClient?: () => { provider: LlmProvider; config: AiRuntimeConfig };
}

export async function handleUnaryAiRequest<TInput, TOutput>(params: {
  req: Request;
  route: string;
  schema: z.ZodSchema<TInput>;
  buildMessages: (input: TInput) => LlmMessage[];
  formatResponse: (
    input: TInput,
    result: { text: string; tokensIn: number; tokensOut: number; model: string },
    requestId: string
  ) => TOutput;
  deps?: AiHandlerDeps;
}): Promise<NextResponse> {
  const requestId = randomUUID();
  const startedAt = Date.now();
  let userId: string | undefined;

  try {
    const limits = getRuntimeLimits();
    const user = await authenticateRequest(params.req, params.deps?.verifyToken);
    userId = user.userId;

    const input = await parseJsonBody(
      params.req,
      params.schema,
      limits.maxRequestBytes
    );

    const { day } = await enforceRateAndQuota({
      userId,
      limits,
      rateLimiter: params.deps?.rateLimiter ?? aiBurstLimiter,
      usageStore: params.deps?.usageStore ?? defaultUsageStore,
    });

    const { provider, config } = (
      params.deps?.getAiClient ?? getConfiguredAiClient
    )();

    const builtMessages = params.buildMessages(input);
    const candidateModels = resolveCandidateModels(config);
    let result: LlmResult | undefined;
    let lastErr: unknown;

    for (let i = 0; i < candidateModels.length; i++) {
      const candidateModel = candidateModels[i]!;
      try {
        result = await provider.generate({
          model: candidateModel,
          messages: builtMessages,
          temperature: 0.25,
          timeoutMs: config.timeoutMs,
          signal: params.req.signal,
        });
        break;
      } catch (err) {
        lastErr = err;
        const hasNext = i < candidateModels.length - 1;
        if (!hasNext || !isRetryableModelFailure(err) || params.req.signal.aborted) {
          throw err;
        }
      }
    }

    if (!result) {
      throw lastErr instanceof Error ? lastErr : new AppError("PROVIDER_ERROR", 502, "AI provider failed.");
    }

    const usageStore = params.deps?.usageStore ?? defaultUsageStore;
    await usageStore.incrementDailyUsage(userId, day, {
      requests: 1,
      tokensIn: result.tokensIn,
      tokensOut: result.tokensOut,
    });

    logApiEvent({
      requestId,
      userId,
      route: params.route,
      status: 200,
      latencyMs: Date.now() - startedAt,
      tokensIn: result.tokensIn,
      tokensOut: result.tokensOut,
    });

    const body = params.formatResponse(input, result, requestId);
    return NextResponse.json(body, {
      status: 200,
      headers: {
        "X-Request-Id": requestId,
        "Cache-Control": "no-store",
      },
    });
  } catch (err) {
    const appErr = normalizeError(err);
    logApiEvent({
      requestId,
      userId,
      route: params.route,
      status: appErr.status,
      latencyMs: Date.now() - startedAt,
      errorCode: appErr.code,
    });
    return jsonError(appErr, requestId);
  }
}

function encodeSseEvent(event: string, data: unknown): Uint8Array {
  const payload = `event: ${event}\ndata: ${JSON.stringify(data)}\n\n`;
  return new TextEncoder().encode(payload);
}

export async function handleStreamingChatRequest(params: {
  req: Request;
  route: string;
  schema: z.ZodSchema<{
    messages: LlmMessage[];
    conversationId?: string;
    voiceMode?: boolean;
  }>;
  deps?: AiHandlerDeps;
}): Promise<Response> {
  const requestId = randomUUID();
  const startedAt = Date.now();
  let userId: string | undefined;

  try {
    const limits = getRuntimeLimits();
    const user = await authenticateRequest(params.req, params.deps?.verifyToken);
    userId = user.userId;

    const input = await parseJsonBody(
      params.req,
      params.schema,
      limits.maxRequestBytes
    );

    const { day } = await enforceRateAndQuota({
      userId,
      limits,
      rateLimiter: params.deps?.rateLimiter ?? aiBurstLimiter,
      usageStore: params.deps?.usageStore ?? defaultUsageStore,
    });

    const { provider, config } = (
      params.deps?.getAiClient ?? getConfiguredAiClient
    )();

    const usageStore = params.deps?.usageStore ?? defaultUsageStore;
    const chatMessages = buildChatMessages(input.messages, input.voiceMode);
    const candidateModels = resolveCandidateModels(config);
    const chatTemperature = input.voiceMode ? 0.45 : undefined;

    const readable = new ReadableStream<Uint8Array>({
      async start(controller) {
        let tokensIn = 0;
        let tokensOut = 0;
        let status = 200;
        let errorCode: AppError["code"] | undefined;
        let usedModel = config.model;

        try {
          for (let i = 0; i < candidateModels.length; i++) {
            const candidateModel = candidateModels[i]!;
            let emittedAnyDelta = false;
            try {
              const streamSource = provider.stream({
                model: candidateModel,
                messages: chatMessages,
                ...(chatTemperature !== undefined ? { temperature: chatTemperature } : {}),
                timeoutMs: config.timeoutMs,
                signal: params.req.signal,
              });
              for await (const chunk of streamSource) {
                if (chunk.type === "delta") {
                  emittedAnyDelta = true;
                  controller.enqueue(encodeSseEvent("delta", { text: chunk.text }));
                } else if (chunk.type === "done") {
                  tokensIn = chunk.tokensIn;
                  tokensOut = chunk.tokensOut;
                }
              }
              usedModel = candidateModel;
              break;
            } catch (err) {
              const hasNext = i < candidateModels.length - 1;
              if (
                emittedAnyDelta ||
                !hasNext ||
                !isRetryableModelFailure(err) ||
                params.req.signal.aborted
              ) {
                throw err;
              }
            }
          }

          await usageStore.incrementDailyUsage(userId!, day, {
            requests: 1,
            tokensIn,
            tokensOut,
          });

          controller.enqueue(
            encodeSseEvent("done", {
              requestId,
              model: usedModel,
              tokensIn,
              tokensOut,
              ...(input.conversationId
                ? { conversationId: input.conversationId }
                : {}),
            })
          );
        } catch (err) {
          const appErr = normalizeError(err);
          status = appErr.status;
          errorCode = appErr.code;
          controller.enqueue(
            encodeSseEvent("error", {
              code: appErr.code,
              message: appErr.message,
              requestId,
            })
          );
        } finally {
          logApiEvent({
            requestId,
            userId,
            route: params.route,
            status,
            latencyMs: Date.now() - startedAt,
            tokensIn,
            tokensOut,
            errorCode,
          });
          controller.close();
        }
      },
    });

    return new Response(readable, {
      status: 200,
      headers: {
        "Content-Type": "text/event-stream; charset=utf-8",
        "Cache-Control": "no-cache, no-transform",
        Connection: "keep-alive",
        "X-Request-Id": requestId,
      },
    });
  } catch (err) {
    const appErr = normalizeError(err);
    logApiEvent({
      requestId,
      userId,
      route: params.route,
      status: appErr.status,
      latencyMs: Date.now() - startedAt,
      errorCode: appErr.code,
    });
    return jsonError(appErr, requestId);
  }
}
