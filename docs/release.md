# WhisperFlow AI — Release, Distribution & Play Store Plan

## 1. Versioning Scheme

- **Android (`android/app/build.gradle.kts`):**
  - `versionName`: Semantic Versioning (`MAJOR.MINOR.PATCH`, e.g., `0.1.0`, `1.0.0`).
  - `versionCode`: Monotonically increasing integer (`1`, `2`, `3`, ...; or `MAJOR * 10000 + MINOR * 100 + PATCH` for automated CI bumps).
  - Git release tags: `vMAJOR.MINOR.PATCH` (e.g., `v0.1.0`).
- **Backend (`/backend`):**
  - Versioned HTTP routes under `/api/v1/*` with non-breaking additive fields; breaking payload changes bump to `/api/v2/*`.

---

## 2. Signed Release APK & AAB Distribution

1. **Keystore Setup (One-Time Local Generation):**
   ```bash
   keytool -genkeypair -v -keystore release-keystore.jks \
     -alias whisperflow -keyalg RSA -keysize 2048 -validity 10000
   ```
   Base64-encode the `.jks` file and store it in GitHub Actions Secrets (never commit the keystore or passwords to git):
   - `ANDROID_KEYSTORE_BASE64`
   - `ANDROID_KEYSTORE_PASSWORD`
   - `ANDROID_KEY_ALIAS`
   - `ANDROID_KEY_PASSWORD`
   - Optional build config secrets for release builds: `WHISPERFLOW_BACKEND_URL`, `WHISPERFLOW_SUPABASE_URL`, `WHISPERFLOW_SUPABASE_ANON_KEY`, `WHISPERFLOW_GOOGLE_WEB_CLIENT_ID`.
2. **GitHub Actions Workflow (`.github/workflows/android-release.yml`):**
   - Triggered manually via `workflow_dispatch`.
   - Decodes the keystore only for the build step, runs `./gradlew assembleRelease bundleRelease --no-daemon` with R8 minification & resource shrinking enabled, uploads both `.apk` and `.aab` artifacts, and deletes the temporary keystore in `if: always()`.
3. **Update Path:**
   - **Sideload / Direct Beta (GitHub Releases):** Publish signed `app-release.apk` under GitHub Releases; the `/download` page on Vercel fetches the latest GitHub Release tag and APK asset link automatically. Users on Android 13+ follow the *"Allow restricted settings"* guide on `/download` before enabling Accessibility.
   - **Google Play Store:** Upload the signed `app-release.aab` to Play Console (Internal Testing -> Closed Beta -> Production).

---

## 3. GitHub Releases Notes Template

```markdown
## WhisperFlow AI vX.Y.Z

### Highlights
- Hold-to-talk floating assistant with optional on-device ML Kit translation
- Cloud AI chat, rewrite, summarize, and voice replies (signed-in users)
- Opt-in Screen Intelligence & confirmation-gated Phone Operator

### Android Sideload Notes (Android 13+)
If the Accessibility toggle is greyed out after installing the APK:
Settings > Apps > WhisperFlow AI > ⋮ (top-right) > Allow restricted settings.

### Verification
- SHA-256 (`app-release.apk`): `<sha256>`
```

---

## 4. Google Play Store Compliance Plan

### A. AccessibilityService Policy Declaration
Google Play strictly reviews `BIND_ACCESSIBILITY_SERVICE` usage. WhisperFlow AI's Accessibility Service is **not** a generic automation tool; its sole permitted functions are:
1. **Accessibility Text Insertion:** Inserting user-dictated text into the currently focused editable field on explicit gesture (hold-and-release or preview bubble Insert) when the user enables it.
2. **Opt-In Screen Context Extraction (when explicitly requested):** Reading visible non-password text from the active window only after explicit in-app consent and an explicit user-triggered Screen Intelligence action.
- **Required Play Console Video & Disclosure:**
  - Provide an in-app prominent disclosure dialog *before* opening `ACTION_ACCESSIBILITY_SETTINGS` (implemented in `DashboardScreen`).
  - Record an unlisted YouTube walkthrough showing: launch -> prominent disclosure -> enabling Accessibility -> hold-to-talk insertion -> password field skipped -> blocklisted app skipped.

### B. Microphone & Overlay Disclosures
- **Microphone (`RECORD_AUDIO`, `FOREGROUND_SERVICE_MICROPHONE`):** Captured only while holding the mic control or active dictation gesture; persistent Android foreground notification + visible `MIC` badge on the floating character.
- **Display over other apps (`SYSTEM_ALERT_WINDOW`):** Used solely to float the assistant character and optional edit-before-insert bubble above the active app.
- **MediaProjection (`FOREGROUND_SERVICE_MEDIA_PROJECTION`):** Used only on-demand during explicit opt-in Screen Intelligence capture with a persistent "Screen shared" indicator and immediate teardown after OCR extraction.

### C. Google Play Data Safety Form Answers (Reference)

| Category | Collected / Shared? | Notes |
|---|---|---|
| **Audio / Voice** | Processed transiently on-device (or by system SpeechRecognizer); not stored on our servers | Dictated transcripts stay on-device unless user enables Cloud Sync |
| **Messages / AI Prompts** | Optional (only if signed in and user invokes Cloud AI or Cloud Sync) | Encrypted in transit (HTTPS/TLS); not used to train models; server does not log prompt content |
| **Email Address & User ID** | Collected only if user signs in (Email OTP / Google Sign-In) | Used strictly for authentication & per-user quota; deletable in-app (`DELETE /api/v1/account`) |
| **Diagnostics / Crash Logs** | Optional, **opt-in only** | Redacted of user text; off by default |
| **App Activity / Screen Content** | Not collected in background; transient only when user triggers Opt-In Screen Intelligence | Password fields and blocklisted banking/password apps redacted/skipped locally |
| **Data Deletion & Encryption** | Yes — encrypted in transit (TLS) and encrypted auth tokens on-device (AndroidKeyStore AES-GCM); in-app export & permanent account deletion | |

---

## 5. Android 10–15 & OEM Test Matrix

| OS / OEM | Focus Areas | In-App Guidance / Mitigation |
|---|---|---|
| **Android 10 (API 29)** | `SYSTEM_ALERT_WINDOW`, `RECORD_AUDIO`, legacy `AccessibilityService`, `MediaProjection` | Fallback to `Toast` + clipboard when overlay/a11y restricted; standard `FOREGROUND_SERVICE` |
| **Android 11–12 (API 30–32)** | `<queries>` package visibility for `RecognitionService` & launcher apps, one-time mic permission | `<queries>` declared in `AndroidManifest.xml`; `foregroundServiceType="microphone"` |
| **Android 13 (API 33)** | `POST_NOTIFICATIONS`, **Restricted Settings** lock on sideloaded Accessibility | In-app setup instructions + `/download` guide for *Allow restricted settings* |
| **Android 14–15 (API 34–35)** | Strict `FOREGROUND_SERVICE_MICROPHONE` & `MEDIA_PROJECTION` start rules, targetSdk 35 edge-to-edge | FGS started only from foreground user interaction; per-capture `MediaProjection` token; recovery notification if mic blocked |
| **Samsung (One UI)** | Sleeping / Deep Sleeping apps killing `OverlayService`, Edge Panel touch conflict | In-app OEM Battery & Autostart Guide -> Unrestricted battery mode |
| **Xiaomi (MIUI / HyperOS)** | "Display pop-up windows while running in background", Autostart toggle, MIUI optimization | In-app OEM guide: enable *Autostart* + *Display pop-up windows while running in background* + *No restrictions* battery |
| **Oppo / Realme / Vivo (ColorOS / FuntouchOS)** | Aggressive background process killer, Accessibility auto-revocation on memory pressure | In-app OEM guide: lock app in Recents, enable *Allow background activity* / *Auto-start* |

---

## 6. Final End-to-End Launch Checklist

- [ ] **Repo & CI:** Push to `main`; verify `android-ci` and `backend-ci` pass green.
- [ ] **Supabase:** Apply `supabase/migrations/*.sql` to production project, run `supabase/tests/rls_test.sql`, enable Email OTP + Google OAuth redirect URIs in Dashboard.
- [ ] **Vercel:** Link `/backend`, set all production env vars (`AI_PROVIDER`, `AI_MODEL`, provider API key, Supabase URL/keys, quota limits), verify `GET /api/v1/health` and `POST /api/v1/ai/rewrite` with a real Bearer token.
- [ ] **Android Release Build:** Configure `ANDROID_KEYSTORE_*` secrets + public URLs, run `android-release` workflow, verify R8 release APK installs and runs without `ClassNotFoundException` or serialization crashes.
- [ ] **Physical Device Sign-Off:** Run the full device checklist in `android/README.md` across target Android 10–15 devices (including WhatsApp dictation, bubble edit, IME fallback, blocklist, 3D/2D switch, Screen Intelligence consent/redaction, Phone Operator confirmation, and account export/delete).
