# WhisperFlow AI — Backend & Web (`/backend`)

Next.js App Router backend proxy and public web portal for WhisperFlow AI, deployed on Vercel and backed by Supabase Auth + Postgres.

## Features

- **AI Proxy (`/api/v1/ai/*`)**: Authenticated SSE chat streaming (`/ai/chat`), text rewriting (`/ai/rewrite`), summarization (`/ai/summarize`), and translation (`/ai/translate`).
- **Provider Abstraction (`src/lib/ai/`)**: Swappable `LlmProvider` interface with single-file adapters for `gemini.ts`, `openai.ts`, and `anthropic.ts`, driven strictly by `AI_PROVIDER` and `AI_MODEL` environment variables.
- **Rate Limiting & Daily Quotas**: In-memory sliding-window burst limiter (`RATE_LIMIT_RPM`) plus persistent per-user daily request and token tracking in Supabase `usage_daily`.
- **Privacy-Safe Logging**: Never logs message content, prompts, or credentials—only `requestId`, `userId`, `route`, `status`, `latencyMs`, `tokensIn`, and `tokensOut`.
- **Public Web Portal**: Dark-themed landing page (`/`), GitHub-powered APK download guide (`/download`), Privacy Policy (`/privacy`), Terms (`/terms`), and rate-limited Support form (`/support` -> `POST /api/v1/support`).

## Dependency Version Choices

| Package | Version | Rationale |
|---|---|---|
| `next` | `15.5.29` | Latest security-patched 15.5.x release with stable App Router, Route Handlers, and React 19 support. |
| `react` / `react-dom` | `^19.1.0` | Stable React 19 release paired with Next.js 15.5.x. |
| `@supabase/supabase-js` | `^2.120.0` | Stable v2 SDK supporting server-side JWT verification (`auth.getUser(token)`) and service-role DB operations. |
| `zod` | `^3.24.4` | Battle-tested Zod v3 runtime schema validation without v4 breaking changes. |
| `tailwindcss` | `^3.4.17` | Mature v3 release with deterministic `tailwind.config.ts` support for Next.js 15. |
| `vitest` | `^3.2.4` | Fast TypeScript-native unit test runner compatible with Node 22. |
| `typescript` | `^5.8.3` | Strict typechecking for App Router and provider interfaces. |

## Local Setup

1. Copy `.env.example` to `.env.local` and configure required values:
   - `NEXT_PUBLIC_SUPABASE_URL`
   - `NEXT_PUBLIC_SUPABASE_ANON_KEY`
   - `SUPABASE_SERVICE_ROLE_KEY` (server-side only, never ship in Android)
   - `AI_PROVIDER` (`gemini` | `openai` | `anthropic`) and `AI_MODEL` (no model is hardcoded)
   - Matching provider key (`GEMINI_API_KEY`, `OPENAI_API_KEY`, or `ANTHROPIC_API_KEY`)
2. Install dependencies and run checks:

```bash
npm install
npm run typecheck
npm run lint
npm test
npm run build
```

3. Start the dev server:

```bash
npm run dev
```

## Vercel Deployment

Deploy directly with Root Directory set to `backend`:

- `vercel.json` configures Next.js and extends `/api/v1/ai/**` function `maxDuration` to `60` seconds for SSE streaming.
- Set all environment variables from `.env.example` in Vercel Project Settings (Production & Preview).

## Adding a New LLM Provider

1. Create `src/lib/ai/<provider>.ts` implementing `LlmProvider` (`generate` + `stream`).
2. Register it in `PROVIDER_REGISTRY` inside `src/lib/ai/registry.ts`.
3. Set `AI_PROVIDER=<provider>` and `AI_MODEL=<model>` in your environment.
