import type { NextResponse } from "next/server";
import { handleDeleteAccountRequest } from "@/lib/account/service";

export const dynamic = "force-dynamic";

export async function DELETE(req: Request): Promise<NextResponse> {
  return handleDeleteAccountRequest(req);
}
