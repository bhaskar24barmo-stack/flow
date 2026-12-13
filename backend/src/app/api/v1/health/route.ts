import { NextResponse } from "next/server";

export const dynamic = "force-dynamic";

export async function GET(): Promise<NextResponse> {
  const provider = process.env.AI_PROVIDER?.trim().toLowerCase() || "unconfigured";
  const sttReady = Boolean(process.env.GROQ_API_KEY?.trim());

  return NextResponse.json(
    {
      ok: true,
      service: "Flowba AI",
      status: "healthy",
      provider,
      sttReady,
      timestamp: new Date().toISOString(),
    },
    {
      status: 200,
      headers: {
        "Cache-Control": "no-store",
      },
    }
  );
}
