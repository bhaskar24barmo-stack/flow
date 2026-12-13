import { randomUUID } from "node:crypto";
import { NextResponse } from "next/server";
import { authenticateRequest } from "@/lib/auth";
import { AppError, jsonError, normalizeError } from "@/lib/errors";
import { logApiEvent } from "@/lib/logger";
import {
  createSupabaseAdminClient,
  type TokenVerifier,
} from "@/lib/supabase/server";

export interface AccountAdminStore {
  deleteUserById(userId: string): Promise<void>;
}

export class SupabaseAccountAdminStore implements AccountAdminStore {
  async deleteUserById(userId: string): Promise<void> {
    const supabase = createSupabaseAdminClient();
    const { error } = await supabase.auth.admin.deleteUser(userId);
    if (error) {
      throw new AppError(
        "INTERNAL_ERROR",
        500,
        "Unable to delete account right now. Please try again later."
      );
    }
  }
}

export const defaultAccountAdminStore = new SupabaseAccountAdminStore();

export interface AccountHandlerDeps {
  verifyToken?: TokenVerifier;
  store?: AccountAdminStore;
}

/**
 * Permanently deletes the authenticated user from Supabase Auth (`auth.users`),
 * cascading deletion across profiles, conversations, messages, dictations, and usage_daily.
 */
export async function handleDeleteAccountRequest(
  req: Request,
  deps?: AccountHandlerDeps
): Promise<NextResponse> {
  const requestId = randomUUID();
  const startedAt = Date.now();
  let userId: string | undefined;

  try {
    const user = await authenticateRequest(req, deps?.verifyToken);
    userId = user.userId;

    const store = deps?.store ?? defaultAccountAdminStore;
    await store.deleteUserById(userId);

    logApiEvent({
      requestId,
      userId,
      route: "/api/v1/account",
      status: 200,
      latencyMs: Date.now() - startedAt,
    });

    return NextResponse.json(
      {
        ok: true,
        deletedUserId: userId,
        requestId,
        message: "Account and associated cloud data permanently deleted.",
      },
      {
        status: 200,
        headers: {
          "X-Request-Id": requestId,
          "Cache-Control": "no-store",
        },
      }
    );
  } catch (err) {
    const appErr = normalizeError(err);
    logApiEvent({
      requestId,
      userId,
      route: "/api/v1/account",
      status: appErr.status,
      latencyMs: Date.now() - startedAt,
      errorCode: appErr.code,
    });
    return jsonError(appErr, requestId);
  }
}
