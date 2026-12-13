# WhisperFlow AI — Security Architecture & Hardening

This document records the security controls, dependency audit findings, network/TLS decisions, input validation boundaries, and privacy guarantees across **WhisperFlow AI** (`/backend`, `/supabase`, and `/android`).

---

## 1. Dependency Audit Findings

### Backend (`/backend`)

Audited via `npm audit --omit=dev` and `npm audit` against `backend/package-lock.json` (`next@15.5.29`, `@supabase/supabase-js@2.120.0`, `react@19.3.1`, `zod@3.25.76`):

#### Production Dependencies (`npm audit --omit=dev` — 25 prod packages: 1 moderate, 2 high, 0 critical)

| Package | Installed / Range | Advisory | Severity | Remediation Status & Compensating Controls |
|---|---|---|---|---|
| `zod` | `^3.24.4` (`3.25.76`) | `GHSA-mrhx-c7xc-m3w5` — memory exhaustion when validating oversized constrained collections (`<4.6.6`) | High (CVSS 7.5) | Upgrading requires breaking major `zod@4.6.7`. **Mitigated:** `parseJsonBody()` (`backend/src/lib/validation.ts`) enforces `MAX_REQUEST_BYTES` (`65536` bytes / 64 KB) while streaming the request body **before** JSON parsing or Zod schema validation runs, bounding collection sizes in memory. |
| `postcss` (bundled inside `next@15.5.29`) | `<=8.5.22` (`node_modules/next/node_modules/postcss`) | `GHSA-qx2v-qp2m-jg93` (Moderate), `GHSA-6g55-p6wh-862q` (High), `GHSA-fxqj-rqcc-2cmp` (Moderate), `GHSA-r28c-9q8g-f849` (High) | Moderate / High | Upgrading requires breaking major `next@16.5.1`. **Mitigated:** PostCSS runs strictly at build time on trusted, first-party stylesheets (`backend/src/app/globals.css`); no untrusted or user-supplied CSS is parsed at runtime. |

#### Development / Test Dependencies (`npm audit` — 510 total packages: 2 moderate, 2 high, 2 critical)

- The remaining 3 advisories (`@vitest/mocker` `GHSA-82fw-gwwq-j7x9` / `GHSA-qxg6-89mg-rqv8`, `tinypool` `GHSA-5gmw-xhrv-c9v3` / `GHSA-85c8-ppgw-ccpr`, and `vitest` `^3.2.4`; major fix `vitest@5.1.2`) affect **devDependencies only** (`vitest` unit test runner) and are never included in Vercel production builds or serverless runtime bundles.
- Per project policy, stable compatible versions (`next@15.5.29`, `zod@^3.24.4`, `vitest@^3.2.4`) are retained and monitored rather than introducing unverified breaking major upgrades.

### Android (`/android`)

Pinned versions from `android/gradle/libs.versions.toml` and `android/app/build.gradle.kts`:

- **Build & Runtime**: AGP `8.7.2`, Kotlin `2.0.21`, KSP `2.0.21-1.0.25`, `compileSdk = 35`, `targetSdk = 35`, `minSdk = 26`.
- **AndroidX / Compose / Storage**: Compose BOM `2024.10.01`, `androidx.core:core-ktx:1.13.1`, `androidx.lifecycle:*:2.8.7`, `androidx.activity:activity-compose:1.9.3`, `androidx.room:*:2.6.1`, `androidx.datastore:datastore-preferences:1.1.1`.
- **Coroutines & On-Device ML**: `kotlinx-coroutines-android:1.9.0`, `kotlinx-coroutines-play-services:1.9.0`, `com.google.mlkit:translate:17.0.3`, `com.google.mlkit:language-id:17.0.6`.
- **Test-Only**: `junit:junit:4.13.2`.
- **Network Libraries**: V1 contains **zero** third-party HTTP/networking libraries (no Retrofit, OkHttp, or Ktor client in `libs.versions.toml`). Note: automated Gradle CVE scanning (e.g., Dependabot or OWASP Dependency-Check) should be run in Android CI; Gradle was not executed during this backend-scoped audit.

---

## 2. Network & TLS / Certificate-Pinning Decision

### Decision: HTTPS-Only + OS Trust Store (No Hardcoded Leaf/Intermediate Pins)

WhisperFlow AI communicates exclusively over **HTTPS** with the Vercel backend (`NEXT_PUBLIC_APP_URL` / `WHISPERFLOW_BACKEND_URL`) and Supabase Auth (`NEXT_PUBLIC_SUPABASE_URL` / `WHISPERFLOW_SUPABASE_URL`).

We explicitly choose **standard WebPKI validation via the Android OS / Node.js system trust store** rather than hardcoded leaf or intermediate SPKI certificate pinning:

1. **Frequent Managed Edge Rotation**: Both Vercel Edge Network (Let's Encrypt / managed edge certificates) and Supabase (Cloudflare-fronted endpoints) rotate TLS certificates and intermediate CAs automatically across global PoPs.
2. **Outage Prevention**: Hardcoded SPKI pins in an Android APK without a signed OTA pin-refresh channel cause immediate, app-wide connection failures when Vercel or Supabase rotates edge certificates.
3. **Compensating Controls**:
   - **Android Cleartext Prohibition**: Android apps targeting API 28+ (`targetSdk = 35`) block cleartext HTTP by default. When V2 cloud networking is added in `/android`, configure an explicit `network_security_config.xml` with `cleartextTrafficPermitted="false"` for release builds (allowing `10.0.2.2` / `localhost` only in `debug` manifests if needed for local emulator testing) and trust only `system` CAs (never `user` CAs in release builds).
   - **HSTS Preload**: The backend serves `Strict-Transport-Security: max-age=63072000; includeSubDomains; preload` on all routes (`backend/next.config.ts`).
   - **Server-Side Token Verification**: Every `/api/v1/ai/*` request validates the caller's Supabase JWT on the backend via `verifySupabaseAccessToken` (`backend/src/lib/supabase/server.ts`), and privileged AI provider / `SUPABASE_SERVICE_ROLE_KEY` credentials never leave the server.

---

## 3. Backend Security Headers, Input Limits & API Hardening

### HTTP Security Headers (`backend/next.config.ts`)

Applied to `/(.*)` across all pages and API routes, with `poweredByHeader: false`:

| Header | Value | Purpose |
|---|---|---|
| `X-Content-Type-Options` | `nosniff` | Prevents MIME-type sniffing. |
| `X-Frame-Options` | `DENY` | Blocks clickjacking in legacy browsers. |
| `Referrer-Policy` | `strict-origin-when-cross-origin` | Limits cross-origin referrer leakage. |
| `Permissions-Policy` | `camera=(), microphone=(), geolocation=()` | Disables sensitive browser hardware APIs on the web portal. |
| `Strict-Transport-Security` | `max-age=63072000; includeSubDomains; preload` | Enforces HTTPS across domains for 2 years. |
| `Content-Security-Policy` | `default-src 'self'; script-src 'self' 'unsafe-inline' ...; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self' data:; connect-src 'self'; object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'` (+ `upgrade-insecure-requests` on Vercel) | Restricts scripts, styles, connections, objects, form targets, and framing while remaining compatible with Next.js App Router RSC hydration and static caching (`'unsafe-eval'` enabled only in `NODE_ENV=development`). |

### Input Size Limits & Payload Validation (`backend/src/lib/validation.ts`, `backend/src/lib/config.ts`)

- **Content-Type Enforcement**: `parseJsonBody()` requires `Content-Type: application/json` (blocking browser simple-request CSRF payloads such as `text/plain` or `application/x-www-form-urlencoded`).
- **Incremental Body Byte Cap**: `MAX_REQUEST_BYTES` (default `65536` bytes / 64 KB) is checked both against `Content-Length` and incrementally while streaming `req.body` via `readRequestTextWithLimit()`, cancelling the stream immediately with `413 PAYLOAD_TOO_LARGE` if exceeded—even when `Content-Length` is omitted or chunked.
- **Schema Constraints (Zod)**:
  - `/api/v1/ai/chat`: `messages` `1..50` items, `role` in `user | assistant | system`, `content` `1..32000` chars, optional UUID `conversationId`.
  - `/api/v1/ai/rewrite`: `text` `1..32000` chars, `mode` in `grammar | formal | casual | shorter | longer | custom`, optional `instruction` max `1000` chars (required for `custom`).
  - `/api/v1/ai/summarize`: `text` `1..48000` chars.
  - `/api/v1/ai/translate`: `text` `1..32000` chars, `target` `2..64` chars, optional `source` `2..64` chars.
  - `/api/v1/support`: `name` `2..100`, `email` valid email max `200`, `subject` `3..160`, `message` `10..4000`, `appVersion` max `40`, `deviceModel` max `80`, plus `website` honeypot.
- **Upstream Timeout**: `AI_TIMEOUT_MS` (default `25000` ms) enforced via `AbortSignal.timeout` + caller abort signal (`backend/src/lib/ai/http.ts`).

### CORS, HTTP Methods & Rate Limiting

- **HTTP Methods**: Each route handler exports only its supported verb (`GET` for `/api/v1/health`; `POST` for `/api/v1/ai/*` and `/api/v1/support`). Next.js App Router automatically returns `405 Method Not Allowed` for unsupported methods.
- **CORS**: No `Access-Control-Allow-Origin` headers are emitted (`*` wildcard is never used). Browser requests follow strict same-origin policy (used by `/support` -> `/api/v1/support`), while the native Android app makes direct HTTPS requests outside browser CORS.
- **Caching**: All error responses, `/api/v1/health`, and unary AI responses set `Cache-Control: no-store`; SSE streaming sets `Cache-Control: no-cache, no-transform`.
- **Rate Limits & Quotas** (`backend/src/lib/rate-limit.ts`):
  - Per-user AI burst limit (`RATE_LIMIT_RPM`, default `20` req/min, sliding window).
  - Per-user daily quotas persisted in Supabase `usage_daily` (`DAILY_REQUEST_LIMIT` default `100`, `DAILY_TOKEN_LIMIT` default `250000`, UTC day reset).
  - Per-IP support form limit (`SUPPORT_RATE_LIMIT_RPM`, default `5` req/min) + honeypot filtering.

---

## 4. Data Inventory & Privacy Controls

| Data Category | Storage / Processing Location | Retention & Privacy Controls |
|---|---|---|
| **Microphone Audio** | Android on-device (`AndroidSpeechEngine`) | **Hold-to-talk only**; never recorded in background. Visible orb listening state + persistent `FOREGROUND_SERVICE_MICROPHONE` notification while active. |
| **Target Screen Text Fields** | Android `WhisperAccessibilityService` | Used solely to locate focused editable fields and insert dictated text. **Password / sensitive fields are detected and skipped** with a user-facing toast. Per-app blocklist (`Blocklist.kt`) disables insertion in excluded apps. |
| **Dictation History** | On-device Room (`AppDatabase`) by default | Stored locally (`android:allowBackup="false"` prevents cloud ADB/Drive backup leakage). Synced to Supabase `public.dictations` **only** if the user signs in and sets `profiles.cloud_sync_enabled = true`. |
| **Cloud AI Prompts & Responses** | In-transit only (`/backend` -> configured LLM provider) | **Zero content logging**: `logApiEvent()` (`backend/src/lib/logger.ts`) logs only `timestamp`, `requestId`, `userId`, `route`, `status`, `latencyMs`, `tokensIn`, `tokensOut`, and `errorCode`. Upstream provider error bodies are discarded without surfacing to clients. |
| **Account, Conversations & Quotas** | Supabase Postgres (`profiles`, `conversations`, `messages`, `usage_daily`, `dictations`) | Protected by Row Level Security (`TO authenticated`, `(select auth.uid())` ownership checks). Users can export (`public.export_my_data()`) or clear (`public.delete_my_data()`) their cloud data; `usage_daily` writes are restricted to `service_role`. |
| **Support Submissions** | Supabase Postgres (`public.support_messages`) | RLS enabled with zero `anon`/`authenticated` policies; writable only by backend `service_role` via `POST /api/v1/support`. |

For credential placement and secret-leak incident response, see [`docs/secrets.md`](secrets.md).
