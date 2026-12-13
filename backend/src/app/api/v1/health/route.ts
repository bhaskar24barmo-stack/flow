import { NextResponse } from "next/server";

export const dynamic = "force-dynamic";

export async function GET(): Promise<NextResponse> {
  const provider = process.env.AI_PROVIDER?.trim().toLowerCase() || "unconfigured";

  return NextResponse.json(
    {
      ok: true,
      status: "healthy",
      provider,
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
