import Link from "next/link";
import { HeroCharacter } from "@/components/HeroCharacter";

const FEATURES = [
  {
    title: "3D & 2D Floating Orb Above Every App",
    description:
      "Summon a Google Filament 3D companion (with automatic 2D Canvas fallback) that glides along screen edges. Hold it to talk in WhatsApp, Telegram, Gmail, or Slack—with a pulsing MIC badge whenever listening.",
    badge: "Filament 3D + 2D",
  },
  {
    title: "Edit-Before-Insert Bubble & IME Keyboard",
    description:
      "Preview, edit, clean, translate, or AI-rewrite your speech in a floating bubble before typing, or switch to the built-in WhisperFlow Voice Keyboard when an app blocks accessibility input.",
    badge: "Bubble + Fallback IME",
  },
  {
    title: "On-Device Multilingual Translation",
    description:
      "Speak in English, Hindi, Telugu, Tamil, or Kannada and translate on-device via ML Kit before inserting—private, fast, and works offline after one-time model download.",
    badge: "On-Device ML Kit",
  },
  {
    title: "Cloud AI Chat, Rewrite & TTS Voice Replies",
    description:
      "Sign in with Email OTP or Google to stream Cloud AI chat, polish grammar/tone, summarize text, and hear optional TTS replies while the character animates Speaking.",
    badge: "Vercel + OpenRouter",
  },
  {
    title: "Opt-In Screen Intelligence",
    description:
      "Explicitly opt in to summarize, explain, or suggest replies for the active screen via Accessibility text or single-frame MediaProjection OCR—with local OTP, card, and password redaction.",
    badge: "Consent + Redaction",
  },
  {
    title: "Confirmation-Gated Phone Operator",
    description:
      "Run whitelisted voice commands—set alarms/timers, open apps or settings, search maps, dial, or compose messages—with mandatory preview confirmation and an auditable local action log.",
    badge: "Official Intents",
  },
];

const STEPS = [
  {
    step: "01",
    title: "Summon the Orb",
    detail:
      "Open WhisperFlow AI and tap Summon Assistant. Drag the character to any edge—it idles at low frame rate and sleeps automatically to save battery.",
  },
  {
    step: "02",
    title: "Hold & Speak",
    detail:
      "Tap any text field and press-and-hold the character. A pulsing MIC indicator and ongoing notification confirm recording only while held.",
  },
  {
    step: "03",
    title: "Preview, Polish & Insert",
    detail:
      "Release to inspect your text in the floating bubble (or auto-insert immediately), optionally translate or rewrite tone, and type straight into the focused app.",
  },
];

const PRIVACY_PILLARS = [
  {
    title: "No Silent Recording or Capture",
    detail:
      "Microphone capture and on-demand Screen Intelligence only run after explicit user gestures, always displaying a visible MIC or Screen Shared indicator.",
  },
  {
    title: "Password Fields & App Blocklist",
    detail:
      "Password inputs and blocklisted banking, UPI, and password-manager apps are skipped locally before any text is read, typed, or sent.",
  },
  {
    title: "On-Device History & In-App Export/Delete",
    detail:
      "Dictations, chats, and operator logs live locally on your phone by default. Cloud sync and crash logs are opt-in only, with one-tap JSON export and full account deletion.",
  },
  {
    title: "Zero Content Server Logs",
    detail:
      "Our Vercel AI proxy never stores API keys in the APK and logs only non-content operational metadata (request ID, latency, token counts) for quota enforcement.",
  },
];

export default function HomePage() {
  return (
    <div>
      {/* Hero Section */}
      <section className="relative overflow-hidden border-b border-white/10 py-16 sm:py-24">
        <div className="mx-auto grid max-w-6xl items-center gap-12 px-4 sm:px-6 lg:grid-cols-12">
          <div className="lg:col-span-7">
            <div className="inline-flex items-center gap-2 rounded-full border border-electric/35 bg-electric/10 px-3.5 py-1 text-xs font-medium text-electric-light">
              <span className="h-2 w-2 rounded-full bg-electric-light" />
              Native Android Voice &amp; Screen Companion • Privacy-First
            </div>

            <h1 className="mt-6 text-4xl font-extrabold tracking-tight text-white sm:text-5xl lg:text-6xl">
              Hold to talk.{" "}
              <span className="bg-gradient-to-r from-electric-light via-electric to-purple-400 bg-clip-text text-transparent">
                Release to type
              </span>{" "}
              into any app.
            </h1>

            <p className="mt-5 max-w-2xl text-base leading-relaxed text-slate-300 sm:text-lg">
              WhisperFlow AI brings a 3D floating companion to Android for instant hold-to-talk
              dictation, on-device translation, Cloud AI chat &amp; rewrite, opt-in screen
              understanding, and confirmation-gated phone commands—all with strict privacy guards.
            </p>

            <div className="mt-8 flex flex-wrap items-center gap-4">
              <Link href="/download" className="btn-primary">
                Download Android APK
              </Link>
              <a href="#how-it-works" className="btn-secondary">
                How hold-to-talk works
              </a>
            </div>

            <dl className="mt-10 grid grid-cols-2 gap-4 border-t border-white/10 pt-6 sm:max-w-xl sm:grid-cols-4">
              <div>
                <dt className="text-xs text-slate-400">Recording Trigger</dt>
                <dd className="mt-1 text-sm font-semibold text-white">Hold-Only</dd>
              </div>
              <div>
                <dt className="text-xs text-slate-400">Character Engine</dt>
                <dd className="mt-1 text-sm font-semibold text-white">Filament 3D + 2D</dd>
              </div>
              <div>
                <dt className="text-xs text-slate-400">History Storage</dt>
                <dd className="mt-1 text-sm font-semibold text-white">On-Device</dd>
              </div>
              <div>
                <dt className="text-xs text-slate-400">Banking &amp; Passwords</dt>
                <dd className="mt-1 text-sm font-semibold text-electric-light">Auto-Skipped</dd>
              </div>
            </dl>
          </div>

          <div className="lg:col-span-5">
            <div className="glass-card relative p-6 sm:p-8">
              <HeroCharacter />
              <div className="mt-4 rounded-xl border border-white/10 bg-obsidian/80 p-3.5 text-center">
                <p className="text-xs font-medium text-electric-light">
                  Visible MIC Badge • Tap for Quick Actions • Hold to Dictate
                </p>
                <p className="mt-1 text-xs text-slate-400">
                  “Hey team, let&apos;s ship the release notes right after standup.”
                </p>
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* Features Section */}
      <section className="py-16 sm:py-20" aria-labelledby="features-heading">
        <div className="mx-auto max-w-6xl px-4 sm:px-6">
          <div className="max-w-2xl">
            <h2 id="features-heading" className="text-3xl font-bold tracking-tight text-white">
              One floating assistant, end-to-end Android workflow
            </h2>
            <p className="mt-3 text-slate-300">
              Engineered natively in Kotlin, Jetpack Compose, and Google Filament for smooth
              overlay responsiveness, offline resilience, and transparent permissions.
            </p>
          </div>

          <div className="mt-10 grid gap-6 md:grid-cols-2 lg:grid-cols-3">
            {FEATURES.map((feature) => (
              <article key={feature.title} className="glass-card-hover p-6">
                <span className="inline-block rounded-md border border-electric/30 bg-electric/10 px-2.5 py-1 text-xs font-semibold text-electric-light">
                  {feature.badge}
                </span>
                <h3 className="mt-4 text-lg font-semibold text-white">{feature.title}</h3>
                <p className="mt-2 text-sm leading-relaxed text-slate-300">
                  {feature.description}
                </p>
              </article>
            ))}
          </div>
        </div>
      </section>

      {/* How Hold-to-Talk Works */}
      <section
        id="how-it-works"
        className="border-y border-white/10 bg-white/[0.015] py-16 sm:py-20"
        aria-labelledby="how-heading"
      >
        <div className="mx-auto max-w-6xl px-4 sm:px-6">
          <div className="text-center">
            <h2 id="how-heading" className="text-3xl font-bold tracking-tight text-white">
              How hold-to-talk works
            </h2>
            <p className="mx-auto mt-3 max-w-xl text-slate-300">
              Three effortless gestures from voice to text—plus quick actions for Chat, Rewrite,
              Screen AI, and Phone Commands.
            </p>
          </div>

          <div className="mt-12 grid gap-6 md:grid-cols-3">
            {STEPS.map((item) => (
              <article key={item.step} className="glass-card p-6">
                <span className="font-mono text-sm font-bold text-electric-light">
                  STEP {item.step}
                </span>
                <h3 className="mt-3 text-xl font-semibold text-white">{item.title}</h3>
                <p className="mt-2 text-sm leading-relaxed text-slate-300">{item.detail}</p>
              </article>
            ))}
          </div>
        </div>
      </section>

      {/* Privacy Commitments */}
      <section className="py-16 sm:py-20" aria-labelledby="privacy-heading">
        <div className="mx-auto max-w-6xl px-4 sm:px-6">
          <div className="glass-card p-8 sm:p-10">
            <div className="flex flex-col justify-between gap-6 md:flex-row md:items-end">
              <div className="max-w-2xl">
                <h2 id="privacy-heading" className="text-3xl font-bold tracking-tight text-white">
                  Privacy commitments you can verify
                </h2>
                <p className="mt-3 text-slate-300">
                  Voice and screen tools earn trust through strict technical boundaries, not fine
                  print.
                </p>
              </div>
              <Link href="/privacy" className="btn-secondary shrink-0">
                Read Privacy Policy
              </Link>
            </div>

            <div className="mt-8 grid gap-5 sm:grid-cols-2">
              {PRIVACY_PILLARS.map((pillar) => (
                <div
                  key={pillar.title}
                  className="rounded-xl border border-white/10 bg-obsidian/70 p-5"
                >
                  <h3 className="text-base font-semibold text-electric-light">{pillar.title}</h3>
                  <p className="mt-1.5 text-sm leading-relaxed text-slate-300">{pillar.detail}</p>
                </div>
              ))}
            </div>
          </div>
        </div>
      </section>
    </div>
  );
}
