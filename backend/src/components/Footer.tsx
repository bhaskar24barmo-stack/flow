import Link from "next/link";

export function Footer() {
  return (
    <footer className="border-t border-white/10 bg-obsidian/90 py-10">
      <div className="mx-auto flex max-w-6xl flex-col gap-6 px-4 sm:flex-row sm:items-center sm:justify-between sm:px-6">
        <div>
          <p className="text-sm font-semibold text-white">WhisperFlow AI</p>
          <p className="mt-1 text-xs text-slate-400">
            Privacy-first floating voice assistant for Android. Hold to talk, release to type.
          </p>
        </div>

        <nav aria-label="Footer Navigation" className="flex flex-wrap gap-5 text-xs text-slate-400">
          <Link href="/download" className="hover:text-electric-light">
            Download APK
          </Link>
          <Link href="/privacy" className="hover:text-electric-light">
            Privacy Policy
          </Link>
          <Link href="/terms" className="hover:text-electric-light">
            Terms of Use
          </Link>
          <Link href="/support" className="hover:text-electric-light">
            Support
          </Link>
        </nav>
      </div>
    </footer>
  );
}
