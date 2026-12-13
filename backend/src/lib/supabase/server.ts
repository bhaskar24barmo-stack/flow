import { createClient, type SupabaseClient } from "@supabase/supabase-js";
import { AppError } from "@/lib/errors";

export interface AuthenticatedUser {
  userId: string;
  email?: string;
}

export type TokenVerifier = (token: string) => Promise<AuthenticatedUser>;

function getSupabaseUrl(): string {
  const url =
    process.env.NEXT_PUBLIC_SUPABASE_URL?.trim() ||
    process.env.SUPABASE_URL?.trim();
  if (!url) {
    throw new AppError(
      "CONFIG_ERROR",
      500,
      "Authentication service is not configured."
    );
  }
  return url;
}

function getServiceRoleKey(): string {
  const key = process.env.SUPABASE_SERVICE_ROLE_KEY?.trim();
  if (!key) {
    throw new AppError(
      "CONFIG_ERROR",
      500,
      "Server database credentials are not configured."
    );
  }
  return key;
}

export function createSupabaseAdminClient(): SupabaseClient {
  const url = getSupabaseUrl();
  const serviceKey = getServiceRoleKey();

  return createClient(url, serviceKey, {
    auth: {
      persistSession: false,
      autoRefreshToken: false,
      detectSessionInUrl: false,
    },
  });
}

export const verifySupabaseAccessToken: TokenVerifier = async (
  token: string
): Promise<AuthenticatedUser> => {
  const url = getSupabaseUrl();
  const key =
    process.env.SUPABASE_SERVICE_ROLE_KEY?.trim() ||
    process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY?.trim() ||
    process.env.SUPABASE_ANON_KEY?.trim();

  if (!key) {
    throw new AppError(
      "CONFIG_ERROR",
      500,
      "Authentication service is not configured."
    );
  }

  const client = createClient(url, key, {
    auth: {
      persistSession: false,
      autoRefreshToken: false,
      detectSessionInUrl: false,
    },
  });

  const { data, error } = await client.auth.getUser(token);
  if (error || !data.user) {
    throw new AppError(
      "UNAUTHORIZED",
      401,
      "Invalid or expired authentication token."
    );
  }

  return {
    userId: data.user.id,
    email: data.user.email ?? undefined,
  };
};
