import type { Metadata } from "next";
import Link from "next/link";
import { formatBytes, getLatestAndroidRelease } from "@/lib/github-releases";

export const dynamic = "force-dynamic";

export const metadata: Metadata = {
  title: "Download Android APK",
  description:
    "Download the latest WhisperFlow AI Android APK and follow step-by-step sideload setup including Android 13+ restricted settings.",
};

const INSTALL_STEPS = [
  {
    title: "1. Download & Install the APK",
    detail:
      "Tap Download APK below (or grab the latest CI artifact from GitHub Actions). When Android prompts, allow your browser or file manager to install unknown apps, then tap Install.",
  },
  {
    title: "2. Android 13+ Users: Allow Restricted Settings",
    detail:
      "Because WhisperFlow is installed outside Google Play during beta, Android 13, 14, and 15 block Accessibility toggles by default. Open Settings > Apps > WhisperFlow AI, tap the ⋮ menu in the top-right corner, and choose Allow restricted settings.",
    highlight: true,
  },
  {
    title: "3. Grant Core Permissions & Optional Fallback Keyboard",
    detail:
      "Open WhisperFlow AI and grant Microphone (hold-to-talk), Display over other apps (floating orb), and Notifications (visible mic indicator & Stop & Turn Off kill switch). Optionally enable WhisperFlow Voice Keyboard in Input Method settings as a fallback.",
  },
  {
    title: "4. Enable WhisperFlow Accessibility Service",
    detail:
      "Tap Enable under Accessibility inside WhisperFlow, read the disclosure, and toggle WhisperFlow AI ON. It acts only on explicit hold-to-talk or opt-in Screen AI gestures and always skips password fields and blocklisted banking apps.",
  },
  {
    title: "5. Optional: Battery Optimization & Autostart",
    detail:
      "On Samsung, Xiaomi (MIUI/HyperOS), Oppo, Vivo, or Realme devices, set WhisperFlow AI battery usage to Unrestricted (and enable Autostart / background pop-up windows where available) so the floating orb is not killed in standby.",
  },
];

export default async function DownloadPage() {
  const release = await getLatestAndroidRelease();

  return (
    <div className="mx-auto max-w-5xl px-4 py-14 sm:px-6 sm:py-20">
      <div className="max-w-3xl">
        <span className="inline-flex items-center rounded-full border border-electric/35 bg-electric/10 px-3 py-1 text-xs font-semibold text-electric-light">
          Android 8.0+ (API 26+) • Beta APK
        </span>
        <h1 className="mt-4 text-3xl font-extrabold tracking-tight text-white sm:text-5xl">
          Download WhisperFlow AI
        </h1>
        <p className="mt-4 text-base leading-relaxed text-slate-300">
          Get the latest Android APK directly from GitHub Releases and follow the quick physical
          device setup guide below.
        </p>
      </div>

      {/* Release card */}
      <section
        aria-labelledby="release-card-heading"
        className="glass-card mt-10 p-6 sm:p-8"
      >
        <div className="flex flex-col justify-between gap-6 md:flex-row md:items-center">
          <div>
            <div className="flex flex-wrap items-center gap-3">
              <h2 id="release-card-heading" className="text-2xl font-bold text-white">
                {release.version}
              </h2>
              <span className="rounded-md border border-white/15 bg-white/[0.06] px-2.5 py-0.5 font-mono text-xs text-slate-200">
                {release.tagName}
              </span>
              {release.isFallback && (
                <span className="rounded-md border border-amber-400/30 bg-amber-500/10 px-2.5 py-0.5 text-xs text-amber-200">
                  Release build publishing — check Releases or CI Artifacts
                </span>
              )}
            </div>

            <div className="mt-2 flex flex-wrap gap-4 text-xs text-slate-400">
              <span>Package: {release.apkName ?? "APK on GitHub Releases"}</span>
              <span>Size: {formatBytes(release.apkSizeBytes)}</span>
              {release.publishedAt && (
                <span>
                  Published:{" "}
                  {new Date(release.publishedAt).toLocaleDateString("en-US", {
                    year: "numeric",
                    month: "short",
                    day: "numeric",
                  })}
                </span>
              )}
            </div>
          </div>

          <div className="flex flex-wrap gap-3">
            <a
              href={release.downloadUrl}
              download={release.apkName ?? "whisperflow-ai.apk"}
              target="_blank"
              rel="noopener noreferrer"
              className="btn-primary"
            >
              Download APK
            </a>
            <a
              href={release.releasePageUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="btn-secondary"
            >
              View Releases
            </a>
            <a
              href={release.actionsUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="btn-secondary"
            >
              CI Artifacts
            </a>
          </div>
        </div>

        <div className="mt-6 rounded-xl border border-white/10 bg-obsidian/70 p-4">
          <h3 className="text-xs font-semibold uppercase tracking-wider text-slate-400">
            What&apos;s in this release
          </h3>
          <p className="mt-2 whitespace-pre-line text-sm leading-relaxed text-slate-300">
            {release.releaseNotes}
          </p>
        </div>
      </section>

      {/* Install steps including Android 13+ Restricted Settings */}
      <section aria-labelledby="install-heading" className="mt-14">
        <h2 id="install-heading" className="text-2xl font-bold text-white">
          Installation &amp; Android 13+ Restricted Settings Guide
        </h2>
        <p className="mt-2 text-sm text-slate-300">
          Follow these steps in order on a physical Android phone.
        </p>

        <div className="mt-6 space-y-4">
          {INSTALL_STEPS.map((step) => (
            <article
              key={step.title}
              className={
                step.highlight
                  ? "glass-card border-electric/50 bg-electric/[0.08] p-6"
                  : "glass-card p-6"
              }
            >
              <h3 className="text-base font-semibold text-white">{step.title}</h3>
              <p className="mt-2 text-sm leading-relaxed text-slate-200">{step.detail}</p>
            </article>
          ))}
        </div>

        <div className="mt-8 flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-white/10 bg-white/[0.03] p-6">
          <div>
            <h3 className="text-base font-semibold text-white">Need help setting up?</h3>
            <p className="mt-1 text-sm text-slate-300">
              Tell us your phone model and Android version and we&apos;ll help troubleshoot.
            </p>
          </div>
          <Link href="/support" className="btn-secondary">
            Contact Support
          </Link>
        </div>
      </section>
    </div>
  );
}
