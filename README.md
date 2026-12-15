# Flowba AI (WhisperFlow AI)

**Flowba AI (`v1.2.0`)** is a privacy-first, zero-sign-up native Android voice companion (Kotlin + Jetpack Compose) with a floating circular radial control ring, customizable animated creatures, one-to-one voice conversation (**Talk mode** with OpenRouter AI, phone intent control, and Text-to-Speech), and cross-app direct speech-to-text powered by **Groq Whisper (`whisper-large-v3-turbo`)** + WhisperFlow bullet/self-correction polish via our Next.js App Router backend on Vercel.

## Monorepo Layout

| Path | Purpose | Stack |
|---|---|---|
| [`/android`](android/README.md) | Native Android app (floating overlay, hold-to-talk STT, on-device translation, accessibility text insertion, Room history) | Kotlin, Jetpack Compose, Material 3, Room, ML Kit |
| [`/desktop`](desktop/README.md) | Native Windows Desktop companion (transparent floating Kai/Hana/Creatures, rotatable half-circle dock, global hotkey, cross-app typing & PC control) | Electron, TypeScript, HTML5 Canvas, Vitest |
| `/backend` | Backend API proxy for cloud AI/STT, auth verification, rate limiting, and web landing/download pages | Next.js App Router, TypeScript, Vercel |
| `/supabase` | Postgres schema migrations, Row Level Security (RLS) policies, and Supabase CLI configuration | Supabase Postgres, SQL migrations |
| `/docs` | Security, secrets handling, architecture, and operational documentation | Markdown |
| `.github/` | GitHub Actions CI/CD workflows and PR templates | GitHub Actions |

## Architecture & Privacy Principles

1. **Zero secrets in the mobile client**: The Android app never embeds AI provider keys (`OPENAI_API_KEY`, `GROQ_API_KEY`, `ANTHROPIC_API_KEY`) or `SUPABASE_SERVICE_ROLE_KEY`. Android communicates only with our `/backend` API and Supabase Auth using the public `anon` key.
2. **No silent recording & sensitive-context auto-hide**: Audio capture starts only on hold-to-talk or explicit opt-in Talk/Hands-free mode with a pulsing mic indicator, and the floating avatar hides automatically on the lock screen, password fields, and blocklisted banking/payment apps (`Blocklist.kt`).
3. **Android Force-Stop limitation**: If a user explicitly triggers **Force stop** in Android App Info, Android halts all background services and suppresses `BOOT_COMPLETED` receivers until the user next opens the app manually. Flowba AI never attempts to bypass this; instead, it tracks a service heartbeat and shows a **"Tap to restart your assistant"** prompt on the next app launch.
3. **Password field protection**: The Accessibility text inserter detects password / sensitive input fields and refuses to read or type into them.
4. **Local-first history**: Dictation history stays on-device in Room unless the user explicitly opts in to cloud sync.
5. **Android platform compliance**: Features requiring physical hardware permissions (system overlay, microphone foreground service, accessibility service, OEM battery/autostart behavior) must be verified on a real device before being marked complete.

## Prerequisites

- **Android**: JDK 17 (Temurin recommended), Android Studio Ladybug+ (or Android SDK Platform 35 / Build Tools), and a physical Android device (API 26+) for overlay/accessibility testing.
- **Backend**: Node.js 22 LTS and npm.
- **Database**: Supabase CLI and a Supabase project (or local Docker for `supabase start`).

## Quick Start

### 1. Environment Setup

Review [`.env.example`](.env.example) and [`docs/secrets.md`](docs/secrets.md) before configuring credentials.

### 2. Android App (`/android`)

1. Open `/android` in Android Studio (JDK 17) or run from the terminal.
2. Ensure `android/local.properties` has `sdk.dir` (auto-created by Android Studio) and any non-secret client endpoints documented in [`.env.example`](.env.example).
3. Run lint, unit tests, and a debug APK build:

```bash
cd android
./gradlew lintDebug testDebugUnitTest assembleDebug
```

See [`android/README.md`](android/README.md) for the physical-device acceptance test checklist and current V1 status.

### 3. Backend (`/backend`)

```bash
cd backend
cp ../.env.example .env.local   # keep only backend variables in backend/.env.local
npm ci
npm run typecheck
npm run lint
npm test
npm run build
npm run dev
```

### 4. Supabase (`/supabase`)

```bash
supabase link --project-ref <your-project-ref>
supabase db push
```

## CI/CD Workflows

- [Android CI](.github/workflows/android-ci.yml): Runs `lintDebug`, `testDebugUnitTest`, and `assembleDebug` on pushes and PRs affecting `android/**`, uploading `app-debug.apk`.
- [Backend CI](.github/workflows/backend-ci.yml): Runs `typecheck`, `lint`, `test`, and `build` with Node 22 on pushes and PRs affecting `backend/**`.
- [Android Release](.github/workflows/android-release.yml): Manual `workflow_dispatch` build that decodes the release keystore from GitHub Secrets, produces signed APK & AAB artifacts, and cleans up the keystore immediately.

## Documentation & Contributing

- [Engineering Rules (`AGENTS.md`)](AGENTS.md)
- [Secrets & Key Placement Guide (`docs/secrets.md`)](docs/secrets.md)
- [Contributing Guide (`CONTRIBUTING.md`)](CONTRIBUTING.md)
- [Android V1 Guide (`android/README.md`)](android/README.md)
