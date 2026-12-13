# WhisperFlow AI — Database Architecture & Supabase Setup

This document describes the Supabase Postgres schema, Row Level Security (RLS) model, RPC functions, local testing setup, and manual Supabase Dashboard configuration for **WhisperFlow AI**.

---

## 1. Entity-Relationship Diagram

```mermaid
erDiagram
    AUTH_USERS ||--|| PROFILES : "1:1 (on_auth_user_created)"
    AUTH_USERS ||--o{ CONVERSATIONS : "owns"
    AUTH_USERS ||--o{ MESSAGES : "owns"
    AUTH_USERS ||--o{ USAGE_DAILY : "tracks"
    AUTH_USERS ||--o{ DICTATIONS : "owns (opt-in)"
    CONVERSATIONS ||--o{ MESSAGES : "contains"

    AUTH_USERS {
        uuid id PK
        text email
        timestamptz created_at
    }

    PROFILES {
        uuid id PK,FK
        text display_name
        text speech_language
        text target_language
        boolean cloud_sync_enabled
        timestamptz created_at
    }

    CONVERSATIONS {
        uuid id PK
        uuid user_id FK
        text title
        timestamptz created_at
        timestamptz updated_at
    }

    MESSAGES {
        uuid id PK
        uuid conversation_id FK
        uuid user_id FK
        text role
        text content
        timestamptz created_at
    }

    USAGE_DAILY {
        uuid user_id PK,FK
        date day PK
        integer requests
        integer tokens_in
        integer tokens_out
    }

    DICTATIONS {
        uuid id PK
        uuid user_id FK
        text original_text
        text final_text
        text speech_language
        text translated_to
        timestamptz created_at
    }

    SUPPORT_MESSAGES {
        uuid id PK
        text name
        text email
        text subject
        text message
        timestamptz created_at
    }
```

---

## 2. Schema Reference

Migration file: [`supabase/migrations/20261213000001_initial_schema.sql`](../supabase/migrations/20261213000001_initial_schema.sql)

### `public.profiles`
Stores per-user preferences and privacy opt-in flags (1:1 with `auth.users`).

| Column | Type | Nullable | Default | Notes |
| --- | --- | --- | --- | --- |
| `id` | `uuid` | No | — | PK, FK → `auth.users(id) ON DELETE CASCADE` |
| `display_name` | `text` | Yes | `null` | Populated from user metadata on signup when available |
| `speech_language` | `text` | No | `'en-IN'` | Preferred speech recognition BCP-47 tag |
| `target_language` | `text` | No | `'en'` | Preferred translation target language |
| `cloud_sync_enabled` | `boolean` | No | `false` | Opt-in flag for syncing dictation history to `public.dictations` |
| `created_at` | `timestamptz` | No | `now()` | Profile creation timestamp |

### `public.conversations`
Stores assistant chat threads.

| Column | Type | Nullable | Default | Notes |
| --- | --- | --- | --- | --- |
| `id` | `uuid` | No | `gen_random_uuid()` | Primary key |
| `user_id` | `uuid` | No | — | FK → `auth.users(id) ON DELETE CASCADE` |
| `title` | `text` | No | `'New chat'` | Conversation title |
| `created_at` | `timestamptz` | No | `now()` | Creation timestamp |
| `updated_at` | `timestamptz` | No | `now()` | Auto-updated via `set_conversations_updated_at` trigger |

### `public.messages`
Stores turns inside a conversation.

| Column | Type | Nullable | Default | Notes |
| --- | --- | --- | --- | --- |
| `id` | `uuid` | No | `gen_random_uuid()` | Primary key |
| `conversation_id` | `uuid` | No | — | FK → `public.conversations(id) ON DELETE CASCADE` |
| `user_id` | `uuid` | No | — | FK → `auth.users(id) ON DELETE CASCADE` |
| `role` | `text` | No | — | `CHECK (role IN ('user', 'assistant', 'system'))` |
| `content` | `text` | No | — | Message body |
| `created_at` | `timestamptz` | No | `now()` | Creation timestamp |

### `public.usage_daily`
Daily AI metering per user. Written exclusively by the Next.js backend via `service_role`.

| Column | Type | Nullable | Default | Notes |
| --- | --- | --- | --- | --- |
| `user_id` | `uuid` | No | — | Composite PK, FK → `auth.users(id) ON DELETE CASCADE` |
| `day` | `date` | No | `current_date` | Composite PK |
| `requests` | `integer` | No | `0` | `CHECK (requests >= 0)` |
| `tokens_in` | `integer` | No | `0` | `CHECK (tokens_in >= 0)` |
| `tokens_out` | `integer` | No | `0` | `CHECK (tokens_out >= 0)` |

### `public.dictations`
Opt-in cloud-synced dictation history. Dictation history remains strictly on-device (Room database) unless `profiles.cloud_sync_enabled` is `true`.

| Column | Type | Nullable | Default | Notes |
| --- | --- | --- | --- | --- |
| `id` | `uuid` | No | `gen_random_uuid()` | Primary key |
| `user_id` | `uuid` | No | — | FK → `auth.users(id) ON DELETE CASCADE` |
| `original_text` | `text` | No | — | Raw recognized speech transcript |
| `final_text` | `text` | No | — | Polished/translated text typed into target app |
| `speech_language` | `text` | No | — | Source speech language code |
| `translated_to` | `text` | Yes | `null` | Target language code if translated |
| `created_at` | `timestamptz` | No | `now()` | Creation timestamp |

### `public.support_messages`
Website contact/support submissions. RLS is enabled with zero `anon`/`authenticated` policies; only the backend `service_role` client can insert or query rows.

| Column | Type | Nullable | Default | Notes |
| --- | --- | --- | --- | --- |
| `id` | `uuid` | No | `gen_random_uuid()` | Primary key |
| `name` | `text` | No | — | Sender name |
| `email` | `text` | No | — | Sender email |
| `subject` | `text` | No | — | Inquiry subject |
| `message` | `text` | No | — | Inquiry body |
| `created_at` | `timestamptz` | No | `now()` | Submission timestamp |

---

## 3. Indexes, Triggers, and RPC Functions

### Indexes
- `conversations_user_id_updated_at_idx` on `public.conversations (user_id, updated_at desc)`
- `messages_conversation_id_created_at_idx` on `public.messages (conversation_id, created_at asc)`
- `messages_user_id_idx` on `public.messages (user_id)` (supports fast `ON DELETE CASCADE` and RLS checks)
- `dictations_user_id_created_at_idx` on `public.dictations (user_id, created_at desc)`

### Triggers
- `on_auth_user_created` (`AFTER INSERT ON auth.users`): calls `public.handle_new_user()` (`SECURITY DEFINER`, `set search_path = ''`) to insert a `public.profiles` row automatically (`ON CONFLICT (id) DO NOTHING`).
- `set_conversations_updated_at` (`BEFORE UPDATE ON public.conversations`): calls `public.set_updated_at()` to refresh `updated_at = now()`.

### Functions
1. `public.increment_usage_daily(p_user_id uuid, p_day date, p_requests integer, p_tokens_in integer, p_tokens_out integer) -> public.usage_daily`
   - `SECURITY DEFINER`, `set search_path = ''`, atomic `INSERT ... ON CONFLICT (user_id, day) DO UPDATE`.
   - Rejects `null` `p_user_id` or negative counters.
   - `EXECUTE` revoked from `PUBLIC`, `anon`, and `authenticated`; granted **only** to `service_role`.
2. `public.export_my_data() -> jsonb`
   - `SECURITY INVOKER`, `set search_path = ''` (enforces RLS as the calling `authenticated` user).
   - Returns `{ exported_at, user_id, profile, conversations, messages, dictations, usage_daily }`.
   - `EXECUTE` granted to `authenticated` only.
3. `public.delete_my_data() -> jsonb`
   - `SECURITY INVOKER`, `set search_path = ''`.
   - Deletes the caller's rows in `dictations`, `messages`, and `conversations`, and resets `profiles.cloud_sync_enabled = false`.
   - For **full account deletion** (removing `auth.users` and cascading `profiles` + `usage_daily`), the backend must revoke/sign out active user sessions and call `supabaseAdmin.auth.admin.deleteUser(userId)` using `service_role`.

---

## 4. Row Level Security (RLS) Summary

RLS is enabled on **all six** tables in `public`. Policies specify `TO authenticated` explicitly (no deprecated `auth.role()` checks) and wrap `auth.uid()` in `(select auth.uid())` so Postgres evaluates the user ID once per query instead of per row.

| Table | `anon` | `authenticated` | `service_role` | Ownership / Constraint Rule |
| --- | --- | --- | --- | --- |
| `profiles` | None | `SELECT`, `INSERT`, `UPDATE`, `DELETE` | Full | `id = (select auth.uid())` |
| `conversations` | None | `SELECT`, `INSERT`, `UPDATE`, `DELETE` | Full | `user_id = (select auth.uid())` |
| `messages` | None | `SELECT`, `INSERT`, `UPDATE`, `DELETE` | Full | `user_id = (select auth.uid())` **and** `conversation_id` belongs to `(select auth.uid())` |
| `usage_daily` | None | `SELECT` only | Full | `user_id = (select auth.uid())`; writes strictly via `service_role` |
| `dictations` | None | `SELECT`, `INSERT`, `UPDATE`, `DELETE` | Full | `user_id = (select auth.uid())` |
| `support_messages` | None | None | Full | Zero public/user policies; backend `service_role` only |

---

## 5. Local Development & Verification

1. Install the [Supabase CLI](https://supabase.com/docs/guides/local-development/cli/getting-started) and Docker Desktop.
2. Start the local stack from the repository root:
   ```bash
   supabase start
   ```
3. Apply migrations and load [`supabase/seed.sql`](../supabase/seed.sql):
   ```bash
   supabase db reset
   ```
4. Run the pgTAP RLS verification suite ([`supabase/tests/rls_test.sql`](../supabase/tests/rls_test.sql)):
   ```bash
   supabase test db
   ```
5. Inspect local Email OTP messages in Mailpit at `http://127.0.0.1:54324`.

---

## 6. Manual Supabase Dashboard Setup (Production / Staging)

### Step 1: Create Project & Apply Migration
1. Create a new project in the [Supabase Dashboard](https://supabase.com/dashboard).
2. Link and push migrations from your terminal:
   ```bash
   supabase link --project-ref <your-project-ref>
   supabase db push
   ```
   *(Alternatively, paste [`supabase/migrations/20261213000001_initial_schema.sql`](../supabase/migrations/20261213000001_initial_schema.sql) into **SQL Editor → New Query** and run it.)*
3. Copy your project's **Project URL** and **Publishable / Anon Key** (safe for Android and browser clients) and **Service Role / Secret Key** (strictly for the Vercel backend — **never** embed in `/android` or `NEXT_PUBLIC_*` env vars).

### Step 2: Configure Email OTP Authentication
1. In the Supabase Dashboard, go to **Authentication → Providers → Email**.
2. Ensure **Enable Email provider** is **ON** and **Confirm email** is **ON**.
3. Set **Email OTP Expiration** to `3600` seconds (or stricter, e.g. `600` seconds) and **OTP Length** to `6`.
4. Go to **Authentication → Email Templates**:
   - Open **Magic Link** (and **Confirm signup** if using sign-up confirmation) and include `{{ .Token }}` in the email body so users receive a 6-digit OTP code they can type directly into the Android app or web login form.
5. Go to **Authentication → URL Configuration**:
   - Set **Site URL** to your production web URL (e.g., `https://whisperflow.example.com`).
   - Add **Redirect URLs**:
     - `https://whisperflow.example.com/**`
     - `http://localhost:3000/**`
     - `com.whisperflow.ai://auth/callback` (Android deep link)
6. *(Recommended for production)* Configure a custom SMTP provider under **Project Settings → Authentication → SMTP Settings** to avoid Supabase's built-in 2-emails/hour rate limit.

### Step 3: Configure Google Sign-In
1. Open [Google Cloud Console → APIs & Services → Credentials](https://console.cloud.google.com/apis/credentials).
2. Configure the **OAuth consent screen** (External, add `email` and `profile` scopes).
3. Create an **OAuth 2.0 Client ID** of type **Web application**:
   - **Authorized JavaScript origins**: `https://<your-project-ref>.supabase.co` and your web domain (`https://whisperflow.example.com`).
   - **Authorized redirect URIs**: `https://<your-project-ref>.supabase.co/auth/v1/callback` (and `http://127.0.0.1:54321/auth/v1/callback` if testing locally).
4. Copy the **Client ID** and **Client Secret**.
5. In the Supabase Dashboard, go to **Authentication → Providers → Google**:
   - Toggle **Google enabled** to **ON**.
   - Paste the **Client ID** and **Client Secret** and save.
6. For native Android Credential Manager / Google Sign-In with `signInWithIdToken`:
   - Also create an **Android** OAuth 2.0 Client ID in Google Cloud Console using package name `com.whisperflow.ai` and your app's SHA-1 signing certificate fingerprint.
   - Add the **Web** Client ID (not the Android Client ID) as the `serverClientId` when requesting the Google ID token on Android, and list any additional client IDs in Supabase Dashboard **Authentication → Providers → Google → Authorized Client IDs** if needed.
7. For local CLI testing with `supabase start`:
   - Create `supabase/.env` (untracked/gitignored) containing `SUPABASE_AUTH_EXTERNAL_GOOGLE_CLIENT_ID` and `SUPABASE_AUTH_EXTERNAL_GOOGLE_SECRET`, and set `enabled = true` under `[auth.external.google]` in [`supabase/config.toml`](../supabase/config.toml).
