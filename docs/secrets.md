# Secrets & Environment Variables Guide

WhisperFlow AI follows a strict zero-secret-in-client policy. The Android APK and browser bundles must **never** contain privileged backend keys, AI provider keys, database credentials, or signing keystores.

---

## Placement Matrix

| Key / Variable | Classification | Where It Goes | Where It Must **NEVER** Go |
|---|---|---|---|
| `ANDROID_KEYSTORE_BASE64` | Signing Secret | GitHub Actions Secrets (encrypted) | Git repo, `/android`, `/backend`, Vercel, Slack/chat |
| `ANDROID_KEYSTORE_PASSWORD` | Signing Secret | GitHub Actions Secrets, local password manager | Git repo, `gradle.properties`, `build.gradle.kts`, Vercel |
| `ANDROID_KEY_ALIAS` | Signing Metadata | GitHub Actions Secrets, local password manager | Git repo (`build.gradle.kts` hardcoded) |
| `ANDROID_KEY_PASSWORD` | Signing Secret | GitHub Actions Secrets, local password manager | Git repo, `gradle.properties`, `build.gradle.kts`, Vercel |
| `GEMINI_API_KEY` | Server Secret | Vercel Env Vars (Server), `backend/.env.local` (dev) | `/android` (`BuildConfig`, `local.properties`, resources), `NEXT_PUBLIC_*`, Git repo |
| `OPENAI_API_KEY` | Server Secret | Vercel Env Vars (Server), `backend/.env.local` (dev) | `/android` (`BuildConfig`, `local.properties`, resources), `NEXT_PUBLIC_*`, Git repo |
| `ANTHROPIC_API_KEY` | Server Secret | Vercel Env Vars (Server), `backend/.env.local` (dev) | `/android`, `NEXT_PUBLIC_*`, Git repo |
| `OPENROUTER_API_KEY` | Server Secret | Vercel Env Vars (Server), `backend/.env.local` (dev) | `/android`, `NEXT_PUBLIC_*`, Git repo |
| `GROQ_API_KEY` | Server Secret | Vercel Env Vars (Server), `backend/.env.local` (dev) | `/android` (`BuildConfig`, `local.properties`), `NEXT_PUBLIC_*`, Git repo |
| `AI_PROVIDER` | Server Config | Vercel Env Vars, `backend/.env.local` | Hardcoded secret stores (non-secret selector: `gemini` \| `openai` \| `anthropic` \| `openrouter`) |
| `AI_MODEL` | Server Config | Vercel Env Vars, `backend/.env.local` | Hardcoded in source files (non-secret model identifier, e.g., `gemini-2.5-flash`) |
| `AI_FALLBACK_MODELS` | Server Config | Vercel Env Vars, `backend/.env.local` | Comma-separated fallback models tried automatically if `AI_MODEL` fails before emitting output |
| `DAILY_REQUEST_LIMIT` | Server Config | Vercel Env Vars, `backend/.env.local` | Client secrets (default `100` requests/UTC day/user) |
| `DAILY_TOKEN_LIMIT` | Server Config | Vercel Env Vars, `backend/.env.local` | Client secrets (default `250000` tokens/UTC day/user) |
| `RATE_LIMIT_RPM` | Server Config | Vercel Env Vars, `backend/.env.local` | Client secrets (default `20` req/min/user) |
| `SUPPORT_RATE_LIMIT_RPM` | Server Config | Vercel Env Vars, `backend/.env.local` | Client secrets (default `5` req/min/IP) |
| `MAX_REQUEST_BYTES` | Server Config | Vercel Env Vars, `backend/.env.local` | Client secrets (default `65536` bytes for JSON routes) |
| `MAX_AUDIO_BYTES` | Server Config | Vercel Env Vars, `backend/.env.local` | Client secrets (default `10485760` bytes / 10 MB for `/api/v1/stt`) |
| `AI_TIMEOUT_MS` | Server Config | Vercel Env Vars, `backend/.env.local` | Client secrets (default `25000` ms) |
| `SUPABASE_SERVICE_ROLE_KEY` | Privileged Server Secret | Vercel Env Vars (Server), `backend/.env.local` (dev) | `/android`, `NEXT_PUBLIC_*`, browser JS, Git repo |
| `SUPABASE_URL` | Server Config (Alias) | Vercel Env Vars (Server), `backend/.env.local` | Never confuse with `DATABASE_URL` |
| `SUPABASE_ANON_KEY` | Public Key (Server Alias) | Vercel Env Vars (Server), `backend/.env.local` | Safe **only** when Supabase RLS is enabled on every table |
| `DATABASE_URL` | Privileged Server Secret | Local migration shell / admin scripts only | `/android`, `NEXT_PUBLIC_*`, browser JS, Git repo |
| `SUPABASE_DB_PASSWORD` | Privileged DB Secret | Local shell / CI migration secret | `/android`, `/backend` client bundle, Git repo |
| `SUPABASE_ACCESS_TOKEN` | CLI / CI Secret | GitHub Actions Secrets (if running CI migrations), local CLI | `/android`, Vercel runtime, Git repo |
| `SUPABASE_PROJECT_REF` | Project Identifier | Local `.env`, CI vars | Not a secret, but keep environment-specific |
| `NEXT_PUBLIC_SUPABASE_URL` | Public Config | Vercel Env Vars, `backend/.env.local` | Never confuse with `DATABASE_URL` |
| `NEXT_PUBLIC_SUPABASE_ANON_KEY` | Public Client Key | Vercel Env Vars, `backend/.env.local` | Safe for client **only** when Supabase RLS is enabled on every table |
| `NEXT_PUBLIC_APP_URL` | Public Config | Vercel Env Vars, `backend/.env.local` | — |
| `GITHUB_REPO` | Public Config | Vercel Env Vars, `backend/.env.local` | — (default `whisperflow-ai/WhisperFlowAI`) |
| `NEXT_PUBLIC_GITHUB_RELEASES_URL` | Public Config | Vercel Env Vars, `backend/.env.local` | — (optional fallback releases URL override) |
| `sdk.dir` | Local Machine Path | `android/local.properties` (untracked) | Git repo, CI secrets |
| `WHISPERFLOW_BACKEND_URL` | Public Client Config | `android/local.properties` (untracked) | Must point to `/backend` proxy, never directly to AI providers |
| `WHISPERFLOW_SUPABASE_URL` | Public Client Config | `android/local.properties` (untracked) | — |
| `WHISPERFLOW_SUPABASE_ANON_KEY` | Public Client Key | `android/local.properties` (untracked) | Must be the `anon` key only — **never** `service_role` |

---

## 1. GitHub Actions Secrets

Configure under **Repository Settings → Secrets and variables → Actions**:

| Secret Name | Used By | Description |
|---|---|---|
| `ANDROID_KEYSTORE_BASE64` | `.github/workflows/android-release.yml` | Base64-encoded release `.jks` or `.keystore` file. |
| `ANDROID_KEYSTORE_PASSWORD` | `.github/workflows/android-release.yml` | Password protecting the keystore container. |
| `ANDROID_KEY_ALIAS` | `.github/workflows/android-release.yml` | Alias of the release signing key inside the keystore. |
| `ANDROID_KEY_PASSWORD` | `.github/workflows/android-release.yml` | Password for the specific key alias. |
| `SUPABASE_ACCESS_TOKEN` *(optional)* | Future DB migration workflow | Supabase CLI access token for automated schema pushes. |
| `SUPABASE_DB_PASSWORD` *(optional)* | Future DB migration workflow | Postgres password for `supabase db push`. |

### Generating `ANDROID_KEYSTORE_BASE64`

1. Generate a release keystore (if you do not already have one) outside the git repo:
   ```bash
   keytool -genkeypair -v \
     -keystore whisperflow-release.jks \
     -keyalg RSA -keysize 2048 -validity 10000 \
     -alias whisperflow
   ```
2. Back up `whisperflow-release.jks` and passwords in a password manager (losing the upload/release key prevents Play Store updates).
3. Encode it to single-line base64:
   - **macOS / Linux**:
     ```bash
     base64 -w 0 whisperflow-release.jks   # Linux
     base64 -i whisperflow-release.jks | tr -d '\n'   # macOS
     ```
   - **Windows PowerShell**:
     ```powershell
     [Convert]::ToBase64String([IO.File]::ReadAllBytes("whisperflow-release.jks")) | Set-Clipboard
     ```
4. Paste into the `ANDROID_KEYSTORE_BASE64` GitHub Actions secret.

---

## 2. Vercel Environment Variables

Configure under **Vercel Project → Settings → Environment Variables** (scope appropriately across **Production**, **Preview**, and **Development**):

- **Server-only secrets** (never prefixed with `NEXT_PUBLIC_`):
  - `SUPABASE_SERVICE_ROLE_KEY`
  - `GEMINI_API_KEY` / `OPENAI_API_KEY` / `ANTHROPIC_API_KEY` / `OPENROUTER_API_KEY` (configure the key matching `AI_PROVIDER`)
  - `GROQ_API_KEY` (for `POST /api/v1/audio/transcriptions` using Groq `whisper-large-v3-turbo`)
- **Server configuration & limits** (non-secret runtime controls read by `backend/src/lib/config.ts`, `supabase/server.ts`, and `github-releases.ts`):
  - `AI_PROVIDER` (`gemini` | `openai` | `anthropic`)
  - `AI_MODEL` (e.g., `gemini-2.5-flash`)
  - `DAILY_REQUEST_LIMIT` (default `100`)
  - `DAILY_TOKEN_LIMIT` (default `250000`)
  - `RATE_LIMIT_RPM` (default `20`)
  - `SUPPORT_RATE_LIMIT_RPM` (default `5`)
  - `MAX_REQUEST_BYTES` (default `65536`)
  - `AI_TIMEOUT_MS` (default `25000`)
  - `GITHUB_REPO` (default `whisperflow-ai/WhisperFlowAI`)
  - `SUPABASE_URL`, `SUPABASE_ANON_KEY` (optional server-side fallbacks if `NEXT_PUBLIC_SUPABASE_*` are omitted)
- **Public client-safe variables** (`NEXT_PUBLIC_*`):
  - `NEXT_PUBLIC_APP_URL`
  - `NEXT_PUBLIC_SUPABASE_URL`
  - `NEXT_PUBLIC_SUPABASE_ANON_KEY`
  - `NEXT_PUBLIC_GITHUB_RELEASES_URL` (optional public fallback URL for APK releases)

---

## 3. Supabase Keys

- **`anon` (`NEXT_PUBLIC_SUPABASE_ANON_KEY` / `SUPABASE_ANON_KEY` / `WHISPERFLOW_SUPABASE_ANON_KEY`)**:
  - Public, client-safe **only** because Row Level Security (RLS) restricts every table to authorized rows.
  - Used by the web app, Android Supabase Auth client, and as a fallback in server token verification if `SUPABASE_SERVICE_ROLE_KEY` is absent.
- **`service_role` (`SUPABASE_SERVICE_ROLE_KEY`)**:
  - **Bypasses all RLS policies.** Grants full read/write access across the entire database.
  - Allowed **only** in server-side `/backend` routes/functions on Vercel and local `backend/.env.local`.
  - **Must never** appear in `/android`, `NEXT_PUBLIC_*` variables, or client-side code.
- **`SUPABASE_DB_PASSWORD` / `DATABASE_URL` / `SUPABASE_ACCESS_TOKEN`**:
  - Used only for database administration and `supabase db push` migrations. Never ship to mobile or browser clients.

---

## 4. Android `local.properties`

`android/local.properties` is ignored by Git (see root `.gitignore` and `android/.gitignore`).

```properties
sdk.dir=/path/to/Android/Sdk
WHISPERFLOW_BACKEND_URL=https://your-project.vercel.app
WHISPERFLOW_SUPABASE_URL=https://your-project.supabase.co
WHISPERFLOW_SUPABASE_ANON_KEY=your-public-anon-key
```

Rules for Android configuration:
- Only `WHISPERFLOW_BACKEND_URL`, `WHISPERFLOW_SUPABASE_URL`, and `WHISPERFLOW_SUPABASE_ANON_KEY` belong here.
- Never add `SUPABASE_SERVICE_ROLE_KEY`, `GEMINI_API_KEY`, `OPENAI_API_KEY`, `ANTHROPIC_API_KEY`, or keystore passwords to `local.properties` or `build.gradle.kts` for distribution.

---

## Incident Response: If a Secret Is Committed

1. **Rotate/revoke immediately** in the issuing provider (Supabase dashboard, Google AI Studio / OpenAI / Anthropic console, Vercel, or replace signing key if compromised).
2. Remove the secret from tracked files and ensure the path is covered by `.gitignore`.
3. Purge history if necessary before public exposure, and audit provider usage logs.
