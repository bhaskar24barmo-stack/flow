# Flowba AI: Android App (`v1.2.1`)

An always-on floating companion (**Kai (Boy)**, **Hana (Girl)**, **Mochi Jelly**, **Neko Cat**, **Kitsune Fox**, **Night Owl**, and **Flowba Orb** 3D/2D) that sits, runs, waves, and talks with customizable skins, a **Rotatable Half-Circle Tool Dock** (`RadialControlRing`), seamless **1-to-1 Talk Mode** (smart silence auto-stop + Groq Whisper STT with automatic Device fallback + AI chat with `voiceMode` clarity + Android `TextToSpeech` with Markdown sanitization, audio focus ducking, and tap-to-barge-in), permissionless safe app launching (e.g. "Open Instagram" without nagging prompts), a 4-tab app shell, and direct hold-to-talk dictation into WhatsApp, Chrome, and any app.

## Always-On Lifecycle & Android Force-Stop Limitation
- **Foreground service & reboot recovery:** `OverlayService` runs with `START_STICKY` and a persistent notification (**Open**, **Pause/Resume**, **Stop**). `BootReceiver` listens for `BOOT_COMPLETED` / `MY_PACKAGE_REPLACED` and restarts `OverlayService` if the user had it enabled (or posts a tap-to-restart notification if Android 14+ restricts background mic FGS start at boot).
- **Force-stop limitation (important):** When a user taps **Force stop** in Android Settings, the OS kills all processes and stops delivering `BOOT_COMPLETED` broadcasts until the user manually opens Flowba AI again. Flowba AI detects unexpected stops via a persisted service heartbeat (`overlayHeartbeatMs` + `overlayExpectedRunning`) and shows a clear **"Tap to restart your assistant"** banner on the next app launch.
- **Privacy auto-hide & keyboard nudge:** Automatically hides on the lock screen, password fields, and banking/payment apps in `Blocklist.kt`, and nudges above the soft keyboard so it does not cover the Send button.

**Clean clones build with zero keys.** When `android/local.properties` omits Cloud/Supabase properties, they default to `""` on `BuildConfig`: on-device speech dictation, preview/edit, ML Kit translation, and local history all keep working offline, while Cloud AI & Sign-In display clear setup guidance.

## Run & verify
1. Open `android/` in **Android Studio** (Ladybug or newer, JDK 17+) with the Android SDK installed. Let Gradle sync.
2. Optional: configure Cloud AI & Supabase Auth in `android/local.properties` (never commit this file — it is gitignored; **never** put AI provider keys or Supabase `service_role` keys in Android):
   ```properties
   WHISPERFLOW_BACKEND_URL=https://your-vercel-backend.vercel.app
   WHISPERFLOW_SUPABASE_URL=https://your-project.supabase.co
   WHISPERFLOW_SUPABASE_ANON_KEY=your-public-supabase-anon-key
   # Optional: Google OAuth Web Client ID for native Credential Manager ID-token sign-in.
   # If omitted, Google Sign-In falls back cleanly to Supabase OAuth PKCE in Chrome Custom Tabs.
   WHISPERFLOW_GOOGLE_WEB_CLIENT_ID=
   ```
3. Plug in a **physical phone** (USB debugging on). An emulator is not enough for overlay + mic + accessibility + IME verification.
4. Build & verify both distribution flavors (`sideload` = Play-Protect-safe website APK without Accessibility/MediaProjection; `full` = Accessibility + Screen AI for `adb` testing & Google Play `.aab`):
   ```powershell
   .\gradlew.bat testSideloadDebugUnitTest testFullDebugUnitTest lintSideloadDebug lintFullDebug assembleSideloadDebug assembleFullDebug --console=plain
   ```
   Outputs:
   - `app/build/outputs/apk/sideload/debug/app-sideload-debug.apk` (recommended for browser download on Android phones)
   - `app/build/outputs/apk/full/debug/app-full-debug.apk` (full Accessibility + Screen AI for `adb install` or Play Store)

## Dependency version rationale
- **Hilt `2.52` + `androidx.hilt:hilt-navigation-compose:1.2.0` + KSP `2.0.21-1.0.25`**: Stable Hilt release with full Kotlin `2.0.21` + KSP + AGP `8.7.2` compatibility.
- **OkHttp `4.12.0` & Retrofit `2.11.0`**: Mature LTS HTTP stack; OkHttp handles SSE streaming cleanly, and Retrofit `2.11.0` includes official `converter-kotlinx-serialization`.
- **`kotlinx-serialization-json:1.7.3`** (with Kotlin `2.0.21` serialization plugin): Fast, reflection-free JSON serialization aligned with Kotlin 2.0.
- **Keystore AES-256-GCM (`SecureTokenStore`)**: Uses `java.security.KeyStore("AndroidKeyStore")` + `javax.crypto.Cipher` (`AES/GCM/NoPadding`) + `SharedPreferences` behind a `TokenStore` interface instead of deprecated alpha `security-crypto`, avoiding alpha library issues while keeping `AuthRepository` 100% JVM unit-testable.
- **`androidx.credentials:1.3.0` + `googleid:1.1.1` + `androidx.browser:1.8.0`**: Stable Android Credential Manager for native Google ID-token sign-in, paired with Chrome Custom Tabs for Supabase OAuth PKCE (`com.whisperflow.ai://auth/callback`).
- **Google Filament `1.56.0` (`filament-android`, `gltfio-android`, `filament-utils-android`)**: Renders GLB models onto a transparent `TextureView` with clip cross-fading and audio-driven jaw motion; requires OpenGL ES 3.0+, throttles to ~24 fps when Idle, pauses when Sleeping or screen off, and automatically falls back to the Compose Canvas 2D renderer on low-end or incompatible GPUs.
- **ML Kit Text Recognition `16.0.1` (`com.google.mlkit:text-recognition`)**: On-device OCR for opt-in MediaProjection screenshots so images never leave the phone.

## Architecture (single module, package-per-concern)
| Package | Responsibility |
|---|---|
| `di/` | Hilt `SingletonComponent` bindings (`AppProvidesModule`, `AppBindsModule`) |
| `model/` | `AppSettings`, `SettingsCodec`, `CharacterState`, `Languages` |
| `data/` | DataStore `SettingsRepository`, Room `AppDatabase` v3 (`DictationEntity`, `ConversationEntity`, `ChatMessageEntity`, `OperatorLogEntity`, `MIGRATION_1_2`, `MIGRATION_2_3`), opt-in `CloudSyncRepository`, `DataExportHelper` |
| `core/auth/` | `AppConfig`, `TokenStore`, `SecureTokenStore` (AndroidKeyStore AES-GCM), `PkceUtils`, `SupabaseAuthClient`, `AuthRepository` (OTP, Google ID token / PKCE, single-flight refresh, `DELETE /api/v1/account`, `export_my_data`) |
| `core/ai/` | `AiProvider`, `BackendAiProvider` (OkHttp SSE streaming + 401 refresh retry + typed `AiError`), `SseParser`, `LocalModel` + `UnavailableLocalModel`, `AiRepository` |
| `core/screen/` | `ScreenRedactor` (password/OTP/card/API-key redaction + blocklist check), `ScreenCaptureStore` (transient memory-only), `ScreenCaptureService` (`foregroundServiceType="mediaProjection"` single-frame OCR) |
| `core/operator/` | `OperatorActionType`, `ActionWhitelistValidator`, `CommandParser` (local + Cloud AI JSON), `IntentActionExecutor` (official Intents first, compose-only SMS, dialer-only calls) |
| `core/diagnostics/` | `AppLogger` + `DiagnosticLogBuffer` (ring buffer, redacts user speech in release builds), opt-in `CrashReporter` |
| `core/voice/` | `SpeechEngine` + `AndroidSpeechEngine`, `SpeechSpeaker` + `VoiceSpeaker` (`TextToSpeech` lifecycle wrapper) |
| `core/text/` | `TextMerge`, `TextCleaner`, `Blocklist`, `InsertModels`, `TextInserter` (3-step fallback chain) |
| `core/translate/` | ML Kit language-id and on-device translation |
| `core/design/`, `core/permissions/` | Theme, glass card, skins, permission / IME / recognizer checks |
| `feature/auth/` | `AuthViewModel`, `AuthAccountCard` (Email OTP, Google Sign-In, sign-out, delete account/cloud data) |
| `feature/chat/` | `ChatViewModel`, `ChatScreen` (streaming replies, conversation history, Copy / Speak / Insert into focused app) |
| `feature/floating/` | `CharacterView` (Filament 3D GLB + 2D fallback, `MIC` badge, `Speaking` mouth/jaw animation), `CharacterManifest`, `FilamentCharacterView`, `QuickActionMenu`, `BubbleView`, `BubbleEditActivity` |
| `feature/screen/`, `feature/operator/` | Opt-in `ScreenIntelligenceActivity` (consent, persistent indicator, confirm-before-insert) and confirmation-gated `PhoneOperatorActivity` + action log |
| `feature/dashboard, settings, history, diagnostics/` | Hilt-injected Compose screens + ViewModels |
| `service/overlay/` | `OverlayService` (`@AndroidEntryPoint`, `foregroundServiceType="microphone"`, quick-action menu, preview bubble, TTS speaking state, kill switch) |
| `service/accessibility/` | Passive `@AndroidEntryPoint` `WhisperAccessibilityService` used only for text insertion |
| `service/ime/` | `@AndroidEntryPoint` `WhisperInputMethodService` fallback voice keyboard |

## Key reliability & privacy behaviors
- **No secrets in APK:** Android holds only public `WHISPERFLOW_BACKEND_URL`, `WHISPERFLOW_SUPABASE_URL`, and `WHISPERFLOW_SUPABASE_ANON_KEY`. All LLM calls go through `/backend` with the user's Supabase JWT.
- **Offline-first privacy:** Dictation history and chat conversations stay local in Room unless the user explicitly enables **Cloud sync (opt-in)** in Settings while signed in.
- **3-step text-insertion fallback chain (`TextInserter`):** `ACTION_SET_TEXT` -> Clipboard + `ACTION_PASTE` -> Clipboard-only fallback.
- **Edit-before-insert bubble & Rewrite (`BubbleView` + `BubbleEditActivity`):** Preview bubble supports **Edit**, **Translate** (on-device ML Kit), **Rewrite ▾** (`Grammar`, `Formal`, `Casual`, `Shorter` via Cloud AI), **Clean**, **Speak**, **Insert**, and **Quick language switch**.
- **Character Quick-Action Menu (`QuickActionMenu`):** Tapping the floating character opens **Dictate**, **Chat**, **Rewrite**, **Translate**, **Screen AI**, **Command**, and **Open App**; holding the floating character immediately starts hold-to-talk dictation.
- **Privacy & Release Hardening:** Pulsing `MIC` badge while listening, ongoing notification **"Stop & Turn Off"** kill switch, password-field skip, per-app blocklist, speech redaction in release logs, HTTPS-only `network_security_config.xml`, R8 minification (`proguard-rules.pro`), opt-in crash reporting, and in-app JSON data export & deletion.

## Physical-device test checklist (`v1.1.0` — needs device test)
1. **Onboarding & Permissions:** Open Flowba AI and complete the 5-step checklist: Display over other apps, Microphone, Accessibility (or Flowba AI Keyboard IME in Sideload edition), Ignore battery optimization, and OEM autostart/background settings (Xiaomi/Oppo/Vivo/Realme/OnePlus/Samsung).
2. **Always-on survival:** Show the avatar over WhatsApp, Instagram, and Chrome. Swipe Flowba AI away from Recents, lock/unlock screen, and reboot your phone — verify `OverlayService` persists/restarts (or surfaces the recovery notice on Android 14+ boot restrictions). Test Force Stop in App Info, reopen Flowba AI, and confirm **"Tap to restart your assistant"** appears.
3. **Sensitive-context auto-hide & keyboard nudge:** Open a password field, a banking/UPI app from `Blocklist`, and the lock screen — verify the avatar hides cleanly. Open the keyboard in WhatsApp and confirm the avatar nudges up above the Send key.
4. **Hold-to-talk (Groq Whisper STT + Offline fallback):** Hold the avatar, speak (`>0.5s`) in English/Hindi/Bengali/Auto-detect, release, and insert into WhatsApp & Chrome. Toggle Airplane Mode and verify automatic fallback to `AndroidSpeechEngine` (plus crisp error banner if offline/401/429).
5. **Talk mode & Barge-in:** Tap the avatar -> **Talk**, speak, confirm reply streams into the reply bubble while `VoiceSpeaker` reads it aloud (`Speaking` animation). Tap the avatar mid-sentence to verify immediate **barge-in** stop. Test TTS speed/voice/English & Hindi in Settings, opt-in **Hands-free** with visible `MIC ON` indicator, and **Clear conversation history**.
