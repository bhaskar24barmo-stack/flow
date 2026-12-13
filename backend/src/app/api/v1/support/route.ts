import type { NextResponse } from "next/server";
import { handleSupportRequest } from "@/lib/support/service";

export const dynamic = "force-dynamic";

export async function POST(req: Request): Promise<NextResponse> {
  return handleSupportRequest(req);
}
