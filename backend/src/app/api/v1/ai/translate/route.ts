import type { NextResponse } from "next/server";
import { buildTranslateMessages } from "@/lib/ai/prompts";
import { handleUnaryAiRequest } from "@/lib/ai/service";
import { translateRequestSchema } from "@/lib/validation";

export const dynamic = "force-dynamic";

export async function POST(req: Request): Promise<NextResponse> {
  return handleUnaryAiRequest({
    req,
    route: "/api/v1/ai/translate",
    schema: translateRequestSchema,
    buildMessages: (input) =>
      buildTranslateMessages({
        text: input.text,
        source: input.source,
        target: input.target,
      }),
    formatResponse: (input, result, requestId) => ({
      translatedText: result.text,
      source: input.source ?? "auto",
      target: input.target,
      model: result.model,
      usage: {
        tokensIn: result.tokensIn,
        tokensOut: result.tokensOut,
      },
      requestId,
    }),
  });
}
