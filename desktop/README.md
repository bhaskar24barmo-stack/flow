# Flowba AI Desktop (`v1.2.1`)

Native **Windows Desktop** companion app (Electron + TypeScript) built cleanly on the shared Flowba AI cloud proxy (`https://whisperflow-ai.vercel.app`) with **zero API keys embedded in the client**.

## Features

- **Always-On Floating Companion**: Transparent, frameless, non-focus-stealing overlay featuring **Kai (Boy)**, **Hana (Girl)**, **Mochi Jelly**, **Neko Cat**, **Kitsune Fox**, **Night Owl**, and **Flowba Orb** — complete with **Sit**, **Run**, **Wave**, **Hop**, **Listen (`MIC` indicator)**, **Think**, and **Speak (lip-sync)** animations.
- **Rotatable Half-Circle Dock**: Click the floating companion to open a semi-circular arc dock curving toward the center of your screen; spin via mouse wheel or drag to access **Talk**, **Dictate**, **Control**, **Polish**, **Voice**, **Studio**, and **Hide**.
- **Global Hotkey (`Ctrl+Shift+Space`) & Direct Cross-App Typing**: Capture 16 kHz mono WAV audio from anywhere, transcribe via `/api/v1/stt` (Groq Whisper `whisper-large-v3-turbo`), apply WhisperFlow cleanup/AI polish, and paste directly into the active Windows app (or fall back cleanly to clipboard).
- **1-to-1 Voice Talk & Instant PC Control**: Ask questions aloud with Web Speech TTS playback, or say `"Open Instagram"`, `"Open WhatsApp"`, `"Open Calculator"`, `"Open Wi-Fi settings"`, or `"Search Google for ..."` to run immediately without confirmation prompts.

## Commands

```bash
cd desktop
npm install
npm run typecheck
npm test
npm run build
npm start          # Launch Flowba AI Desktop locally
npm run dist:win   # Package portable + NSIS Windows .exe under desktop/release/
```
