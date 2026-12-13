import type { NextResponse } from "next/server";
import { buildSummarizeMessages } from "@/lib/ai/prompts";
import { handleUnaryAiRequest } from "@/lib/ai/service";
import { summarizeRequestSchema } from "@/lib/validation";

export const dynamic = "force-dynamic";

export async function POST(req: Request): Promise<NextResponse> {
  return handleUnaryAiRequest({
    req,
    route: "/api/v1/ai/summarize",
    schema: summarizeRequestSchema,
    buildMessages: (input) => buildSummarizeMessages(input.text),
    formatResponse: (_input, result, requestId) => ({
      summary: result.text,
      model: result.model,
      usage: {
        tokensIn: result.tokensIn,
        tokensOut: result.tokensOut,
      },
      requestId,
    }),
  });
}
