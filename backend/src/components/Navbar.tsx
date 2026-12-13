import Link from "next/link";

const NAV_LINKS = [
  { href: "/", label: "Home" },
  { href: "/download", label: "Download" },
  { href: "/privacy", label: "Privacy" },
  { href: "/terms", label: "Terms" },
  { href: "/support", label: "Support" },
];

export function Navbar() {
  return (
    <header className="sticky top-0 z-40 border-b border-white/10 bg-obsidian/75 backdrop-blur-xl">
      <div className="mx-auto flex max-w-6xl items-center justify-between px-4 py-3.5 sm:px-6">
        <Link
          href="/"
          className="flex items-center gap-2.5 rounded-lg focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-electric-light"
        >
          <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-gradient-to-br from-sky-400 via-electric to-violetglow shadow-[0_0_22px_rgba(59,130,246,0.48)]">
            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" aria-hidden="true">
              <path
                d="M5 13C5 7.8 8.1 5 12 5C15.9 5 19 7.8 19 13C19 17.2 16.5 19 14 18.8C12.8 18.7 12.4 19.5 12 19.5C11.6 19.5 11.2 18.7 10 18.8C7.5 19 5 17.2 5 13Z"
                fill="white"
                fillOpacity="0.92"
              />
              <circle cx="9.6" cy="12" r="1.2" fill="#0F172A" />
              <circle cx="14.4" cy="12" r="1.2" fill="#0F172A" />
              <path d="M10.2 14.8Q12 16.2 13.8 14.8" stroke="#0F172A" strokeWidth="1.4" strokeLinecap="round" />
            </svg>
          </span>
          <span className="flex items-center gap-2 text-base font-bold tracking-tight text-white">
            Flowba <span className="text-electric-light">AI</span>
            <span className="hidden rounded-full border border-electric/35 bg-electric/15 px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-electric-light sm:inline-block">
              v1.1
            </span>
          </span>
        </Link>

        <nav aria-label="Primary Navigation" className="hidden items-center gap-1 md:flex">
          {NAV_LINKS.map((link) => (
            <Link
              key={link.href}
              href={link.href}
              className="rounded-lg px-3.5 py-2 text-sm font-medium text-slate-300 transition hover:bg-white/[0.06] hover:text-white focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-electric-light"
            >
              {link.label}
            </Link>
          ))}
        </nav>

        <div className="flex items-center gap-3">
          <Link href="/download" className="btn-primary px-4 py-2 text-xs sm:text-sm">
            Get Flowba APK
          </Link>
        </div>
      </div>

      {/* Mobile navigation bar */}
      <nav
        aria-label="Mobile Navigation"
        className="flex items-center justify-center gap-2 border-t border-white/5 px-4 py-2 md:hidden"
      >
        {NAV_LINKS.map((link) => (
          <Link
            key={link.href}
            href={link.href}
            className="rounded-md px-2.5 py-1 text-xs font-medium text-slate-300 hover:bg-white/[0.06] hover:text-white focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-electric-light"
          >
            {link.label}
          </Link>
        ))}
      </nav>
    </header>
  );
}
