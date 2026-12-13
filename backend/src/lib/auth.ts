import { AppError } from "./errors";
import {
  verifySupabaseAccessToken,
  type AuthenticatedUser,
  type TokenVerifier,
} from "./supabase/server";

export function extractBearerToken(req: Request): string {
  const authHeader = req.headers.get("authorization");
  if (!authHeader) {
    throw new AppError(
      "UNAUTHORIZED",
      401,
      "Missing Authorization header."
    );
  }

  const match = /^Bearer\s+([^\s]+)$/i.exec(authHeader.trim());
  if (!match || !match[1]) {
    throw new AppError(
      "UNAUTHORIZED",
      401,
      "Authorization header must use Bearer token format."
    );
  }

  return match[1];
}

export async function authenticateRequest(
  req: Request,
  verifier: TokenVerifier = verifySupabaseAccessToken
): Promise<AuthenticatedUser> {
  const token = extractBearerToken(req);
  try {
    return await verifier(token);
  } catch (err) {
    if (err instanceof AppError) {
      throw err;
    }
    throw new AppError(
      "UNAUTHORIZED",
      401,
      "Authentication verification failed."
    );
  }
}
