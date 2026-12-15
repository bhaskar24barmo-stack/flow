import type { Metadata } from "next";
import Link from "next/link";
import { formatBytes, getLatestAndroidRelease } from "@/lib/github-releases";

export const dynamic = "force-dynamic";

export const metadata: Metadata = {
  title: "Download Flowba AI Android APK",
  description:
    "Download the latest Flowba AI Android APK and follow step-by-step setup including Android 13+ restricted settings and OEM autostart.",
};

const INSTALL_STEPS = [
  {
    title: "1. Download & Install the Sideload Edition APK (Play Protect Safe)",
    detail:
      "Tap Download Sideload APK below. This build omits Accessibility Service and MediaProjection so Google Play Protect allows direct browser installs cleanly without blocking.",
    highlight: true,
  },
  {
    title: "2. Grant Overlay, Microphone & Notification Permissions",
    detail:
      "Open Flowba AI and follow the 5-step onboarding checklist: Display over other apps (floating Jelly / Cat companion), Microphone (hold-to-talk & Talk mode), and Notifications (Pause/Resume/Stop controls).",
  },
  {
    title: "3. Enable Flowba AI Voice Keyboard (IME) for Direct Typing",
    detail:
      "In Flowba AI Home under Voice Keyboard (IME), tap Enable keyboard and turn on Flowba AI Keyboard for direct typing in WhatsApp or Chrome, or use automatic clipboard copy anywhere.",
  },
  {
    title: "4. Optional: Full Edition via USB / ADB (Accessibility + Screen AI)",
    detail:
      "Want hands-free direct Accessibility insertion into any third-party app before Google Play launch? Install the Full APK via 'adb install -r', or enable Settings > Apps > Flowba AI > ⋮ > Allow restricted settings on Android 13+.",
  },
  {
    title: "5. Keep Companion Alive: Battery Optimization & Autostart",
    detail:
      "Use the built-in onboarding buttons to exempt Flowba AI from battery optimization and open OEM Autostart (Xiaomi, Oppo, Vivo, Realme, OnePlus, Samsung) so your creature survives standby and reboots.",
  },
];

export default async function DownloadPage() {
  const release = await getLatestAndroidRelease();

  return (
    <div className="mx-auto max-w-5xl px-4 py-14 sm:px-6 sm:py-20">
      <div className="max-w-3xl">
        <span className="inline-flex items-center rounded-full border border-electric/35 bg-electric/10 px-3 py-1 text-xs font-semibold text-electric-light">
          Android 8.0+ &amp; Windows Desktop • Beta Releases
        </span>
        <h1 className="mt-4 text-3xl font-extrabold tracking-tight text-white sm:text-5xl">
          Download Flowba AI
        </h1>
        <p className="mt-4 text-base leading-relaxed text-slate-300">
          Get the latest Android APK and Windows Desktop companion app directly from GitHub
          Releases, with Boy/Girl &amp; Creature avatars, rotatable half-circle dock, and instant voice typing.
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
              download={release.apkName ?? "whisperflow-ai-sideload.apk"}
              target="_blank"
              rel="noopener noreferrer"
              className="btn-primary"
            >
              Download Sideload APK
            </a>
            <a
              href={release.fullDownloadUrl}
              download={release.fullApkName ?? "whisperflow-ai-full.apk"}
              target="_blank"
              rel="noopener noreferrer"
              className="btn-secondary"
            >
              Full APK (ADB)
            </a>
            {release.desktopDownloadUrl && (
              <a
                href={release.desktopDownloadUrl}
                download={release.desktopExeName ?? "Flowba-AI-Desktop-x64.exe"}
                target="_blank"
                rel="noopener noreferrer"
                className="btn-primary"
              >
                Windows Desktop (.exe)
              </a>
            )}
            <a
              href={release.releasePageUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="btn-secondary"
            >
              View Releases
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
