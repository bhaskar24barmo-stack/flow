import type { Metadata } from "next";
import Link from "next/link";

export const metadata: Metadata = {
  title: "Privacy Policy",
  description:
    "How WhisperFlow AI handles hold-to-talk microphone access, password-field and app-blocklist skipping, on-device history, Cloud AI zero-content logging, opt-in Screen Intelligence, Phone Operator confirmations, crash reporting, data export, and account deletion.",
};

export default function PrivacyPage() {
  return (
    <div className="mx-auto max-w-4xl px-4 py-14 sm:px-6 sm:py-20">
      <header>
        <span className="inline-block rounded-full border border-electric/35 bg-electric/10 px-3 py-1 text-xs font-semibold text-electric-light">
          Effective Date: December 2026
        </span>
        <h1 className="mt-4 text-3xl font-extrabold tracking-tight text-white sm:text-4xl">
          WhisperFlow AI Privacy Policy
        </h1>
        <p className="mt-3 text-base leading-relaxed text-slate-300">
          WhisperFlow AI is built around a strict privacy-first principle: your voice, screen
          context, and device actions belong to you. This policy explains what stays on your
          device by default and what happens when you opt in to cloud AI, Screen Intelligence, or
          Phone Operator capabilities.
        </p>
      </header>

      <div className="mt-10 space-y-6">
        <section className="glass-card p-6 sm:p-8">
          <h2 className="text-xl font-bold text-white">
            1. Hold-to-Talk Microphone &amp; Visible Recording Indicator
          </h2>
          <p className="mt-2 text-sm leading-relaxed text-slate-300">
            WhisperFlow AI never records audio silently or listens continuously in the background.
            Microphone capture begins only while you explicitly press and hold the floating
            assistant (or use the dedicated voice input control) and stops immediately when you
            release. Whenever the microphone is active, Android displays a persistent{" "}
            <strong className="text-electric-light">microphone foreground service notification</strong>{" "}
            and the floating character renders a clear visible <strong className="text-white">MIC</strong>{" "}
            listening indicator.
          </p>
        </section>

        <section className="glass-card p-6 sm:p-8">
          <h2 className="text-xl font-bold text-white">
            2. Accessibility Service, Password Fields &amp; App Blocklist
          </h2>
          <p className="mt-2 text-sm leading-relaxed text-slate-300">
            WhisperFlow AI uses Android&apos;s Accessibility Service to locate the currently focused
            text field and insert your dictated text after an explicit voice gesture (with
            clipboard fallback when an app blocks direct insertion). We do not log keystrokes or
            passively monitor your browsing activity.
          </p>
          <ul className="mt-3 list-disc space-y-2 pl-5 text-sm leading-relaxed text-slate-300">
            <li>
              <strong className="text-electric-light">Password &amp; sensitive fields are always skipped:</strong>{" "}
              if the focused field is marked as a password or sensitive input, WhisperFlow refuses
              to read from or type into it locally and notifies you with a toast message.
            </li>
            <li>
              <strong className="text-electric-light">Blocklisted banking &amp; password-manager apps:</strong>{" "}
              WhisperFlow ships with a local default blocklist covering major banking, UPI, and
              password-manager apps (plus user-configurable packages in Settings). In any
              blocklisted app, WhisperFlow skips reading field metadata and disables text insertion
              locally on-device.
            </li>
          </ul>
        </section>

        <section className="glass-card p-6 sm:p-8">
          <h2 className="text-xl font-bold text-white">
            3. On-Device Dictation History (Cloud Sync Opt-In Only)
          </h2>
          <p className="mt-2 text-sm leading-relaxed text-slate-300">
            By default, your dictation history is stored exclusively on your device in local Room
            database storage, with Android cloud backup disabled (<code className="text-slate-200">android:allowBackup=&quot;false&quot;</code>).
            WhisperFlow never uploads dictation history to cloud servers unless you explicitly sign
            in and enable <strong className="text-white">Cloud sync (opt-in)</strong> in Settings.
            You can disable sync or clear local history at any time.
          </p>
        </section>

        <section className="glass-card p-6 sm:p-8">
          <h2 className="text-xl font-bold text-white">
            4. Optional Cloud AI Proxy &amp; Zero Content Server Logs
          </h2>
          <p className="mt-2 text-sm leading-relaxed text-slate-300">
            When you sign in and invoke optional Cloud AI features (Chat, Rewrite, Summarize, or
            Cloud Translate), your authenticated request is sent over HTTPS through our Vercel
            backend proxy to the configured AI model provider. The Android app never embeds AI
            provider API keys or database admin keys.
          </p>
          <p className="mt-3 text-sm leading-relaxed text-slate-300">
            <strong className="text-electric-light">No message-content server logs:</strong> our
            backend never logs prompts, message content, screen context, or dictated transcripts.
            Server operational logs retain only non-content metadata (<code className="text-slate-200">requestId</code>,{" "}
            <code className="text-slate-200">userId</code>, <code className="text-slate-200">route</code>,{" "}
            <code className="text-slate-200">status</code>, <code className="text-slate-200">latencyMs</code>,
            and token counts) to enforce per-user rate limits and daily quotas.
          </p>
        </section>

        <section className="glass-card p-6 sm:p-8">
          <h2 className="text-xl font-bold text-white">
            5. Optional Opt-In Screen Intelligence
          </h2>
          <p className="mt-2 text-sm leading-relaxed text-slate-300">
            Screen Intelligence is <strong className="text-white">disabled by default</strong> and
            activates only after you give explicit opt-in consent and trigger a screen-aware
            request. While Screen Intelligence is reading or analyzing visible context:
          </p>
          <ul className="mt-3 list-disc space-y-2 pl-5 text-sm leading-relaxed text-slate-300">
            <li>
              A persistent visible indicator is shown so you always know when screen context is
              being inspected.
            </li>
            <li>
              Password fields, masked inputs, and blocklisted banking or password-manager apps are
              redacted or skipped locally on your device before any context is processed.
            </li>
            <li>
              WhisperFlow never performs silent or continuous background screen capture.
            </li>
          </ul>
        </section>

        <section className="glass-card p-6 sm:p-8">
          <h2 className="text-xl font-bold text-white">
            6. Optional Phone Operator (Explicit Confirmation &amp; Local Action Log)
          </h2>
          <p className="mt-2 text-sm leading-relaxed text-slate-300">
            When you opt in to Phone Operator assistance to automate UI steps or app actions,
            WhisperFlow requires your <strong className="text-electric-light">explicit confirmation before executing every action</strong>.
            It will never silently tap, type, submit forms, or trigger actions in blocklisted apps
            or password fields. Every approved or cancelled action is recorded in a local-only
            action log on your device so you can audit what ran.
          </p>
        </section>

        <section className="glass-card p-6 sm:p-8">
          <h2 className="text-xl font-bold text-white">
            7. Opt-In Crash Reporting, Data Export &amp; Account Deletion
          </h2>
          <p className="mt-2 text-sm leading-relaxed text-slate-300">
            Optional diagnostic and crash reporting is <strong className="text-white">opt-in only</strong>{" "}
            and is designed to exclude dictated text, chat prompts, and personal credentials.
          </p>
          <ul className="mt-3 list-disc space-y-2 pl-5 text-sm leading-relaxed text-slate-300">
            <li>
              <strong className="text-white">In-App Data Export:</strong> signed-in users can export
              their cloud profile, conversations, messages, synced dictations, and daily usage
              counters as JSON directly from the app (<code className="text-slate-200">export_my_data</code>).
            </li>
            <li>
              <strong className="text-white">Clear Data &amp; Permanent Account Deletion:</strong>{" "}
              you can clear local on-device history at any time, wipe synced cloud data, or
              permanently delete your account in-app via{" "}
              <code className="text-slate-200">DELETE /api/v1/account</code>. Account deletion
              permanently removes your authentication record and cascades across your profile,
              conversations, messages, synced dictations, and daily usage records.
            </li>
          </ul>
        </section>

        <section className="glass-card p-6 sm:p-8">
          <h2 className="text-xl font-bold text-white">8. Support Messages &amp; Contact</h2>
          <p className="mt-2 text-sm leading-relaxed text-slate-300">
            If you submit a support request via our{" "}
            <Link href="/support" className="text-electric-light underline hover:text-white">
              Support page
            </Link>
            , we store your name, email address, subject, message, and optional app/device metadata
            solely to investigate and respond to your inquiry. We never sell personal data or
            share it with advertisers.
          </p>
        </section>
      </div>
    </div>
  );
}
