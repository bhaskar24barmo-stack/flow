import { AppError } from "./errors";
import {
  verifySupabaseAccessToken,
  type AuthenticatedUser,
  type TokenVerifier,
} from "./supabase/server";

export interface RequestIdentity extends AuthenticatedUser {
  isGuest: boolean;
}

const GUEST_CLIENT_REGEX = /^[a-zA-Z0-9_-]{6,96}$/;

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

/**
 * Supports signed-in Supabase JWT requests as well as passwordless Flowba Android
 * clients identified via `X-Flowba-Client`, keeping AI/Groq API keys strictly server-side
 * without forcing user registration.
 */
export async function authenticateAppOrUser(
  req: Request,
  verifier: TokenVerifier = verifySupabaseAccessToken
): Promise<RequestIdentity> {
  const authHeader = req.headers.get("authorization")?.trim();
  if (authHeader) {
    const user = await authenticateRequest(req, verifier);
    return { ...user, isGuest: false };
  }

  const allowGuest = process.env.ALLOW_GUEST_APP?.trim().toLowerCase() !== "false";
  const clientHeader = req.headers.get("x-flowba-client")?.trim();
  if (allowGuest && clientHeader && GUEST_CLIENT_REGEX.test(clientHeader)) {
    return {
      userId: `guest:${clientHeader}`,
      isGuest: true,
    };
  }

  throw new AppError("UNAUTHORIZED", 401, "Missing Authorization header.");
}
