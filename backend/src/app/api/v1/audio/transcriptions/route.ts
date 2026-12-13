import type { NextResponse } from "next/server";
import { handleAudioTranscriptionRequest } from "@/lib/ai/transcription";

export const dynamic = "force-dynamic";

export async function POST(req: Request): Promise<NextResponse> {
  return handleAudioTranscriptionRequest(
    req,
    undefined,
    "/api/v1/audio/transcriptions"
  );
}
