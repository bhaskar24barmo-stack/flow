# WhisperFlow AI Backend API Reference (`v1`)

Base URL (production): `https://<your-vercel-domain>/api/v1`  
Base URL (local): `http://localhost:3000/api/v1`

---

## Authentication

All `/api/v1/account` endpoints require a valid Supabase user access token in the `Authorization` header:

```http
Authorization: Bearer <supabase_access_token>
```

For `/api/v1/ai/*` and `/api/v1/stt`, clients may present either `Authorization: Bearer <supabase_access_token>` OR a passwordless app installation identifier header (`X-Flowba-Client: <6-96 alphanumeric/_/- chars>`), allowing zero-sign-up voice conversation, dictation polish, and Groq Whisper transcription while still enforcing strict RPM burst and daily quotas per client. Missing, malformed, or expired credentials return `401 UNAUTHORIZED`.

> **Security note:** The Android app authenticates users using only the public Supabase anon key and sends the resulting JWT to this backend. AI provider keys and the Supabase service-role key stay exclusively on the server.

---

## Rate Limiting & Daily Quotas

Every `/api/v1/ai/*` request is subject to:
1. **Burst Rate Limit** (`RATE_LIMIT_RPM`, default `20` requests/minute per user, sliding window).
2. **Daily Request Quota** (`DAILY_REQUEST_LIMIT`, default `100` requests/UTC day per user).
3. **Daily Token Quota** (`DAILY_TOKEN_LIMIT`, default `250000` total `tokens_in + tokens_out` per UTC day per user).

Daily totals are persisted in Supabase Postgres table `usage_daily (user_id, day, requests, tokens_in, tokens_out)`.

The public `/api/v1/support` endpoint is rate-limited per client IP (`SUPPORT_RATE_LIMIT_RPM`, default `5` requests/minute) and includes a honeypot field (`website`).

---

## Request Size & Timeout Limits

- **Max JSON body size:** `MAX_REQUEST_BYTES` (default `65536` bytes / 64 KB). Larger payloads return `413 PAYLOAD_TOO_LARGE`.
- **Upstream LLM timeout:** `AI_TIMEOUT_MS` (default `25000` ms) enforced via `AbortSignal.timeout`.

---

## Standard Error Format

All non-2xx JSON responses share a consistent envelope and include an `X-Request-Id` header. Upstream provider error payloads and API keys are never exposed.

```json
{
  "error": {
    "code": "RATE_LIMITED",
    "message": "Rate limit exceeded. Please wait before sending more requests.",
    "requestId": "9d8d1c2e-7b5f-4c28-8e4c-77f514f9033b"
  }
}
```

### Error Codes

| HTTP Status | `error.code` | Meaning |
|---|---|---|
| `400` | `BAD_REQUEST` | Invalid JSON or Zod schema validation error. |
| `401` | `UNAUTHORIZED` | Missing, malformed, or invalid Supabase Bearer token. |
| `403` | `FORBIDDEN` | Access forbidden. |
| `413` | `PAYLOAD_TOO_LARGE` | Request body exceeded `MAX_REQUEST_BYTES`. |
| `429` | `RATE_LIMITED` | Per-minute burst limit exceeded (`Retry-After` header included). |
| `429` | `QUOTA_EXCEEDED` | Daily request or token quota reached (resets `00:00 UTC`). |
| `500` | `CONFIG_ERROR` | Missing `AI_PROVIDER`, `AI_MODEL`, or required server environment variable. |
| `500` | `INTERNAL_ERROR` | Unexpected internal or database error. |
| `502` | `PROVIDER_ERROR` | Upstream LLM provider returned an invalid or failed response. |
| `504` | `PROVIDER_TIMEOUT` | Upstream LLM provider exceeded `AI_TIMEOUT_MS`. |

---

## Endpoints

### 1. `GET /api/v1/health`

Unauthenticated health check. Never returns secrets or keys.

**Response (`200 OK`):**

```json
{
  "ok": true,
  "service": "Flowba AI",
  "status": "healthy",
  "provider": "openrouter",
  "sttReady": true,
  "timestamp": "2026-12-13T17:00:00.000Z"
}
```

---

### 2. `POST /api/v1/ai/chat` (SSE Streaming)

Streams assistant responses over Server-Sent Events (`text/event-stream`).

**Request Body:**

| Field | Type | Required | Constraints |
|---|---|---|---|
| `messages` | `Array<{ role, content }>` | Yes | `1..50` items; `role` in `"user" \| "assistant" \| "system"`; `content` `1..32000` chars |
| `conversationId` | `string (UUID)` | No | Valid UUID v4 |
| `voiceMode` | `boolean` | No | When `true`, tunes system prompt for clear, natural text-to-speech playback without Markdown clutter |

**Example Request:**

```bash
curl -N -X POST "http://localhost:3000/api/v1/ai/chat" \
  -H "Authorization: Bearer $SUPABASE_ACCESS_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "conversationId": "550e8400-e29b-41d4-a716-446655440000",
    "messages": [
      { "role": "user", "content": "Draft a short reply confirming tomorrow at 10am." }
    ]
  }'
```

**SSE Response (`200 OK`, `Content-Type: text/event-stream; charset=utf-8`):**

```text
event: delta
data: {"text":"Sure — "}

event: delta
data: {"text":"tomorrow at 10:00 AM works great for me. See you then!"}

event: done
data: {"requestId":"f1c4b239-01a2-4d3e-8a99-821b0fd1c901","model":"gemini-2.5-flash","tokensIn":24,"tokensOut":15,"conversationId":"550e8400-e29b-41d4-a716-446655440000"}
```

If an upstream error occurs mid-stream, the server emits an `error` event and closes the stream:

```text
event: error
data: {"code":"PROVIDER_TIMEOUT","message":"AI provider stream timed out.","requestId":"..."}
```

Pre-flight failures (auth, validation, rate limit, quota) return standard JSON (`4xx`/`5xx`) before opening the stream.

---

### 3. `POST /api/v1/ai/rewrite`

Rewrites dictated or drafted text according to a mode.

**Request Body:**

| Field | Type | Required | Constraints |
|---|---|---|---|
| `text` | `string` | Yes | `1..32000` chars |
| `mode` | `string` | Yes | `"grammar" \| "formal" \| "casual" \| "shorter" \| "longer" \| "polish" \| "custom"` |
| `instruction` | `string` | Conditional | Required (`1..1000` chars) when `mode === "custom"` |

**Example Request:**

```bash
curl -X POST "http://localhost:3000/api/v1/ai/rewrite" \
  -H "Authorization: Bearer $SUPABASE_ACCESS_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "text": "hey can we move the call to 4pm got stuck in traffic",
    "mode": "formal"
  }'
```

**Response (`200 OK`):**

```json
{
  "text": "Hello, could we please reschedule our call to 4:00 PM? I am currently delayed in traffic.",
  "mode": "formal",
  "model": "gemini-2.5-flash",
  "usage": {
    "tokensIn": 68,
    "tokensOut": 21
  },
  "requestId": "44d31f4c-5762-4e78-9d25-ef0304f8786a"
}
```

---

### 4. `POST /api/v1/ai/summarize`

Summarizes long transcripts, notes, or messages.

**Request Body:**

| Field | Type | Required | Constraints |
|---|---|---|---|
| `text` | `string` | Yes | `1..48000` chars |

**Example Request:**

```bash
curl -X POST "http://localhost:3000/api/v1/ai/summarize" \
  -H "Authorization: Bearer $SUPABASE_ACCESS_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "text": "Today we agreed to ship the Android beta APK on Friday..."
  }'
```

**Response (`200 OK`):**

```json
{
  "summary": "The team agreed to ship the Android beta APK on Friday.",
  "model": "gemini-2.5-flash",
  "usage": {
    "tokensIn": 54,
    "tokensOut": 13
  },
  "requestId": "a2b9102e-18bb-4b02-9a3f-19cb0c82e702"
}
```

---

### 5. `POST /api/v1/ai/translate`

Translates text into a target language.

**Request Body:**

| Field | Type | Required | Constraints |
|---|---|---|---|
| `text` | `string` | Yes | `1..32000` chars |
| `source` | `string` | No | `2..64` chars (auto-detected if omitted) |
| `target` | `string` | Yes | `2..64` chars |

**Example Request:**

```bash
curl -X POST "http://localhost:3000/api/v1/ai/translate" \
  -H "Authorization: Bearer $SUPABASE_ACCESS_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "text": "I am running five minutes late.",
    "source": "English",
    "target": "Hindi"
  }'
```

**Response (`200 OK`):**

```json
{
  "translatedText": "मैं पाँच मिनट देरी से आ रहा हूँ।",
  "source": "English",
  "target": "Hindi",
  "model": "gemini-2.5-flash",
  "usage": {
    "tokensIn": 46,
    "tokensOut": 12
  },
  "requestId": "c1f88b1b-d95d-4ea7-b001-2fa467a8a311"
}
```

---

### 6. `POST /api/v1/support`

Public endpoint used by the `/support` web form. Validates input with Zod, silently discards honeypot spam (`website` non-empty), enforces per-IP burst rate limits, and inserts into Supabase `support_messages`.

**Request Body:**

| Field | Type | Required | Constraints |
|---|---|---|---|
| `name` | `string` | Yes | `2..100` chars |
| `email` | `string` | Yes | Valid email, max `200` chars |
| `subject` | `string` | Yes | `3..160` chars |
| `message` | `string` | Yes | `10..4000` chars |
| `appVersion` | `string` | No | max `40` chars |
| `deviceModel` | `string` | No | max `80` chars |
| `website` | `string` | No | Honeypot field (must be empty for normal submissions) |

**Response (`201 Created`):**

```json
{
  "ok": true,
  "ticketId": "8c5d92a4-f8cc-48ce-9aa2-345bc9a11234",
  "message": "Thank you. Your support message has been received."
}
```

---

### 7. `DELETE /api/v1/account`

Permanently deletes the authenticated user from Supabase Auth (`auth.users`) using the server-side `service_role` client (`supabase.auth.admin.deleteUser(userId)`). Database foreign-key cascades (`ON DELETE CASCADE`) remove the user's rows in `profiles`, `conversations`, `messages`, `dictations`, and `usage_daily`.

- **Authentication:** Required (`Authorization: Bearer <supabase_access_token>`).
- **Privacy-safe logging:** Logs only `requestId`, `userId`, `route`, `status`, and `latencyMs` (never email or PII).
- **Cache-Control:** `no-store`

**Example Request:**

```bash
curl -X DELETE "http://localhost:3000/api/v1/account" \
  -H "Authorization: Bearer $SUPABASE_ACCESS_TOKEN"
```

**Response (`200 OK`):**

```json
{
  "ok": true,
  "deletedUserId": "550e8400-e29b-41d4-a716-446655440001",
  "requestId": "7e1a2b3c-4d5e-4f6a-8b9c-0d1e2f3a4b5c",
  "message": "Account and associated cloud data permanently deleted."
}
```

**Error Responses:**
- `401 UNAUTHORIZED`: Missing, malformed, or expired Bearer token.
- `500 CONFIG_ERROR`: Server `SUPABASE_SERVICE_ROLE_KEY` or Supabase URL is not configured.
- `500 INTERNAL_ERROR`: Supabase Admin deletion failed (internal error details are never exposed to the client).

---

### 8. `POST /api/v1/stt` (and alias `POST /api/v1/audio/transcriptions`)

Multipart speech-to-text endpoint proxying audio (`wav`, `m4a`, `webm`, `ogg`, up to `10 MB` via `MAX_AUDIO_BYTES`, independent of `64 KB` `MAX_REQUEST_BYTES`) to Groq's Whisper API (`model=whisper-large-v3-turbo`, 30s timeout) using server-side `GROQ_API_KEY`.

- **Authentication:** Required (`Authorization: Bearer <supabase_access_token>`).
- **Content-Type:** `multipart/form-data` (`file` up to 10 MB WAV/M4A/WEBM/OGG, optional `language` ISO-639-1 / BCP-47 tag or `"auto"`).
- **Privacy-safe logging:** Logs only `requestId`, `userId`, `route`, `status`, and `latencyMs` (never audio or transcript text).

**Response (`200 OK`):**

```json
{
  "text": "Send that report now.",
  "language": "en",
  "durationMs": 412,
  "requestId": "9f10b2c3-44d1-4a7e-9b22-1c2d3e4f5a6b"
}
```
