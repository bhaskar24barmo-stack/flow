import type { NextResponse } from "next/server";
import { buildRewriteMessages } from "@/lib/ai/prompts";
import { handleUnaryAiRequest } from "@/lib/ai/service";
import { rewriteRequestSchema } from "@/lib/validation";

export const dynamic = "force-dynamic";

export async function POST(req: Request): Promise<NextResponse> {
  return handleUnaryAiRequest({
    req,
    route: "/api/v1/ai/rewrite",
    schema: rewriteRequestSchema,
    buildMessages: (input) =>
      buildRewriteMessages({
        text: input.text,
        mode: input.mode,
        instruction: input.instruction,
      }),
    formatResponse: (input, result, requestId) => ({
      text: result.text,
      mode: input.mode,
      model: result.model,
      usage: {
        tokensIn: result.tokensIn,
        tokensOut: result.tokensOut,
      },
      requestId,
    }),
  });
}
