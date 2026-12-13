import Link from "next/link";
import { HeroCharacter } from "@/components/HeroCharacter";

const CREATURE_SHOWCASE = [
  {
    name: "Mochi Jelly",
    accent: "from-sky-400/25 to-violet-500/20 border-sky-400/35",
    badge: "Squish & Bounce",
    detail: "Soft translucent gel body with glossy highlights, bouncy antennae, and fluid squish when dragged or roaming.",
  },
  {
    name: "Neko Cat",
    accent: "from-pink-400/25 to-purple-500/20 border-pink-400/35",
    badge: "Twitching Ears",
    detail: "Playful companion cat with swishing tail, pink inner ears, whiskers, and animated paw steps along screen edges.",
  },
  {
    name: "Kitsune Fox",
    accent: "from-amber-400/25 to-orange-500/20 border-amber-400/35",
    badge: "Fluffy Tail",
    detail: "Alert fox spirit with perky ears and cream tufts that peeks gently above your keyboard while typing.",
  },
  {
    name: "Night Owl & Orb",
    accent: "from-emerald-400/25 to-indigo-500/20 border-emerald-400/35",
    badge: "3D + 2D Engine",
    detail: "Switch between adorable 2D creatures and Google Filament 3D GLB models anytime with zero friction.",
  },
];

const FEATURES = [
  {
    title: "Non-Clingy Floating Control Dock",
    description:
      "Only the floating creature rests softly along the edge—no bulky bar covering your screen. Tap once to open a clean control dock with Talk, Dictate, Rewrite, Translate, Roam, TTS, and Edge Minimize.",
    badge: "Zero Clutter UX",
  },
  {
    title: "1-to-1 Voice Conversation (Talk Mode)",
    description:
      "Talk naturally with your creature: 16 kHz Groq Whisper transcription streams into our upgraded AI model with voice-clarity tuning and crisp Android TTS playback—tap anywhere on the avatar to barge in.",
    badge: "Groq + Clear TTS",
  },
  {
    title: "Hold-to-Talk Into Any App",
    description:
      "Hold the creature in WhatsApp, Telegram, Gmail, or Chrome and release to insert polished text—with automatic OpenRouter cleanup for fillers and self-corrections, plus edit-before-insert bubble.",
    badge: "Accessibility + IME",
  },
  {
    title: "Playful Roaming & Smart Ducking",
    description:
      "Your creature roams organically around screen corners, naps when idle, nudges out of the way of keyboards, and disappears automatically over lock screens, password inputs, and banking apps.",
    badge: "Keyboard & Lock Safe",
  },
  {
    title: "Multilingual Speech & On-Device ML Kit",
    description:
      "Speak in English, Hindi, Bengali, or Auto-detect via Groq Whisper, fall back automatically to on-device recognition offline, and translate locally with ML Kit.",
    badge: "Offline Fallback",
  },
  {
    title: "Custom Skins, Size & Opacity Studio",
    description:
      "Pick Violet, Electric Cyan, Neon Sakura, Mint Slime, Peach Mochi, or Starlight Gold accents, tune avatar size and opacity, and toggle hands-free continuous conversation only when you want it.",
    badge: "Full Customization",
  },
];

const STEPS = [
  {
    step: "01",
    title: "Pick Your Creature",
    detail:
      "Choose Mochi Jelly, Neko Cat, Kitsune Fox, Night Owl, or Flowba Orb—then tune colors, size, opacity, and roaming behavior inside the Control Studio.",
  },
  {
    step: "02",
    title: "Tap for Control Dock or Hold to Speak",
    detail:
      "Press and hold to dictate straight into any field, or tap once for the frosted control dock (Talk Mode, Rewrite, Translate, Summarize, TTS & Roam toggles).",
  },
  {
    step: "03",
    title: "Hear Crystal-Clear Replies & Stay Private",
    detail:
      "Talk replies avoid awkward Markdown symbols and duck background audio cleanly—while password fields and banking apps stay strictly off-limits.",
  },
];

const PRIVACY_PILLARS = [
  {
    title: "No Silent Recording or Background Listening",
    detail:
      "Audio captures only during your explicit hold gesture or opt-in Talk Mode with a persistent MIC ON badge, ongoing foreground notification, and instant tap-to-stop.",
  },
  {
    title: "Auto-Hide Over Passwords, Lock Screen & Banks",
    detail:
      "Flowba AI automatically hides itself over password inputs, system lock screens, and UPI/banking apps listed in your editable blocklist.",
  },
  {
    title: "Zero AI Keys in the APK",
    detail:
      "Your Groq and OpenRouter credentials live strictly on our Vercel proxy behind authenticated Supabase sessions, never embedded inside Android.",
  },
  {
    title: "On-Device History & Instant Wipe",
    detail:
      "Voice chats and dictations stay in local Room storage by default with a one-tap Clear History control, JSON export, and full account deletion.",
  },
];

export default function HomePage() {
  return (
    <div>
      {/* Hero Section */}
      <section className="relative overflow-hidden border-b border-white/10 py-14 sm:py-22">
        <div className="mx-auto grid max-w-6xl items-center gap-10 px-4 sm:px-6 lg:grid-cols-12">
          <div className="lg:col-span-7">
            <div className="inline-flex items-center gap-2 rounded-full border border-electric/35 bg-electric/10 px-3.5 py-1 text-xs font-semibold text-electric-light">
              <span className="h-2 w-2 rounded-full bg-emerald-400" />
              Flowba AI v1.1 • Customizable Jelly &amp; Cat Companion
            </div>

            <h1 className="mt-6 text-4xl font-extrabold tracking-tight text-white sm:text-5xl lg:text-6xl">
              A{" "}
              <span className="bg-gradient-to-r from-sky-300 via-electric-light to-fuchsia-400 bg-clip-text text-transparent">
                living creature
              </span>{" "}
              that listens, talks clearly &amp; types anywhere.
            </h1>

            <p className="mt-5 max-w-2xl text-base leading-relaxed text-slate-300 sm:text-lg">
              Meet <strong className="text-white">Flowba AI</strong> — customize squishy{" "}
              <strong className="text-sky-300">Mochi Jelly</strong>, playful{" "}
              <strong className="text-pink-300">Neko Cat</strong>, or futuristic orb companions
              that roam gently around your screen without getting in the way. Enjoy crisp 1-to-1
              voice chat and hold-to-talk dictation powered by Groq Whisper + OpenRouter.
            </p>

            <div className="mt-8 flex flex-wrap items-center gap-4">
              <Link href="/download" className="btn-primary">
                Download Flowba AI APK
              </Link>
              <a href="#creatures" className="btn-secondary">
                Explore Creatures &amp; Controls
              </a>
            </div>

            <dl className="mt-10 grid grid-cols-2 gap-4 border-t border-white/10 pt-6 sm:max-w-xl sm:grid-cols-4">
              <div>
                <dt className="text-xs text-slate-400">Companions</dt>
                <dd className="mt-1 text-sm font-semibold text-white">Jelly, Cat &amp; More</dd>
              </div>
              <div>
                <dt className="text-xs text-slate-400">Voice Clarity</dt>
                <dd className="mt-1 text-sm font-semibold text-white">Groq + Clear TTS</dd>
              </div>
              <div>
                <dt className="text-xs text-slate-400">Overlay UX</dt>
                <dd className="mt-1 text-sm font-semibold text-white">Non-Clingy Dock</dd>
              </div>
              <div>
                <dt className="text-xs text-slate-400">Passwords &amp; Banks</dt>
                <dd className="mt-1 text-sm font-semibold text-electric-light">Auto-Hidden</dd>
              </div>
            </dl>
          </div>

          <div className="lg:col-span-5">
            <div className="glass-card relative p-5 sm:p-6">
              <HeroCharacter />
            </div>
          </div>
        </div>
      </section>

      {/* Creature Lineup */}
      <section id="creatures" className="mx-auto max-w-6xl px-4 py-14 sm:px-6 sm:py-20">
        <div className="flex flex-col justify-between gap-4 md:flex-row md:items-end">
          <div className="max-w-2xl">
            <span className="text-xs font-semibold uppercase tracking-widest text-electric-light">
              Expressive Companions
            </span>
            <h2 className="mt-2 text-3xl font-bold tracking-tight text-white sm:text-4xl">
              Jelly blobs, tiny cats, and roaming spirits
            </h2>
          </div>
          <p className="max-w-md text-sm text-slate-300">
            Every avatar adapts its silhouette, colors, opacity, and roaming motion—and automatically
            tucks into a discreet edge tab when you want full screen space.
          </p>
        </div>

        <div className="mt-10 grid gap-5 sm:grid-cols-2 lg:grid-cols-4">
          {CREATURE_SHOWCASE.map((item) => (
            <article
              key={item.name}
              className={`rounded-2xl border bg-gradient-to-br p-5 backdrop-blur-xl transition hover:-translate-y-0.5 ${item.accent}`}
            >
              <span className="inline-block rounded-full border border-white/15 bg-obsidian/60 px-2.5 py-0.5 text-[11px] font-medium text-white">
                {item.badge}
              </span>
              <h3 className="mt-3 text-lg font-bold text-white">{item.name}</h3>
              <p className="mt-2 text-xs leading-relaxed text-slate-200/90">{item.detail}</p>
            </article>
          ))}
        </div>
      </section>

      {/* Capabilities Grid */}
      <section className="border-y border-white/10 bg-white/[0.02] py-16 sm:py-20">
        <div className="mx-auto max-w-6xl px-4 sm:px-6">
          <div className="max-w-2xl">
            <span className="text-xs font-semibold uppercase tracking-widest text-electric-light">
              Designed for Effortless Control
            </span>
            <h2 className="mt-2 text-3xl font-bold tracking-tight text-white sm:text-4xl">
              Smart controls without screen clutter
            </h2>
            <p className="mt-3 text-base text-slate-300">
              Built so anyone can summon, customize, talk 1-to-1, and dictate smoothly—even across
              WhatsApp, Chrome, and strict OEM phones.
            </p>
          </div>

          <div className="mt-12 grid gap-6 md:grid-cols-2 lg:grid-cols-3">
            {FEATURES.map((feature) => (
              <article key={feature.title} className="glass-card-hover flex flex-col p-6">
                <span className="w-fit rounded-full border border-electric/30 bg-electric/10 px-2.5 py-0.5 text-xs font-medium text-electric-light">
                  {feature.badge}
                </span>
                <h3 className="mt-4 text-lg font-semibold text-white">{feature.title}</h3>
                <p className="mt-2 text-sm leading-relaxed text-slate-300">{feature.description}</p>
              </article>
            ))}
          </div>
        </div>
      </section>

      {/* How It Works */}
      <section id="how-it-works" className="mx-auto max-w-6xl px-4 py-16 sm:px-6 sm:py-20">
        <div className="max-w-2xl">
          <span className="text-xs font-semibold uppercase tracking-widest text-electric-light">
            Simple Everyday Flow
          </span>
          <h2 className="mt-2 text-3xl font-bold tracking-tight text-white sm:text-4xl">
            Three effortless steps on Android
          </h2>
        </div>

        <div className="mt-10 grid gap-6 md:grid-cols-3">
          {STEPS.map((item) => (
            <div key={item.step} className="glass-card p-6">
              <span className="font-mono text-2xl font-bold text-electric-light">
                {item.step}
              </span>
              <h3 className="mt-3 text-lg font-semibold text-white">{item.title}</h3>
              <p className="mt-2 text-sm leading-relaxed text-slate-300">{item.detail}</p>
            </div>
          ))}
        </div>
      </section>

      {/* Privacy Architecture */}
      <section className="border-t border-white/10 bg-white/[0.02] py-16 sm:py-20">
        <div className="mx-auto max-w-6xl px-4 sm:px-6">
          <div className="flex flex-col justify-between gap-6 md:flex-row md:items-end">
            <div className="max-w-2xl">
              <span className="text-xs font-semibold uppercase tracking-widest text-electric-light">
                Privacy Architecture
              </span>
              <h2 className="mt-2 text-3xl font-bold tracking-tight text-white sm:text-4xl">
                Strict guardrails baked into every gesture
              </h2>
            </div>
            <Link href="/privacy" className="btn-secondary w-fit text-xs sm:text-sm">
              Read full Privacy Policy
            </Link>
          </div>

          <div className="mt-10 grid gap-6 md:grid-cols-2">
            {PRIVACY_PILLARS.map((pillar) => (
              <div key={pillar.title} className="glass-card p-6">
                <h3 className="text-base font-semibold text-white">{pillar.title}</h3>
                <p className="mt-2 text-sm leading-relaxed text-slate-300">{pillar.detail}</p>
              </div>
            ))}
          </div>
        </div>
      </section>

      {/* CTA Banner */}
      <section className="mx-auto max-w-6xl px-4 py-16 sm:px-6">
        <div className="glass-card flex flex-col items-start justify-between gap-6 bg-gradient-to-r from-violetglow/20 via-electric/10 to-transparent p-8 sm:flex-row sm:items-center sm:p-10">
          <div>
            <h2 className="text-2xl font-bold text-white sm:text-3xl">
              Ready to meet your Flowba AI companion?
            </h2>
            <p className="mt-2 max-w-xl text-sm text-slate-300">
              Grab the latest Play-Protect-safe Sideload APK or Full ADB Edition from GitHub
              Releases and set up your creature in under two minutes.
            </p>
          </div>
          <Link href="/download" className="btn-primary shrink-0">
            Go to Download Page
          </Link>
        </div>
      </section>
    </div>
  );
}
