import type { Metadata } from "next";
import { SupportForm } from "@/components/SupportForm";

export const metadata: Metadata = {
  title: "Support & Contact",
  description:
    "Get help with WhisperFlow AI permissions, Android 13+ restricted settings, OEM battery optimization, or contact the team.",
};

const FAQ_ITEMS = [
  {
    q: "Accessibility toggle is grayed out on Android 13, 14, or 15",
    a: "Open Android Settings > Apps > WhisperFlow AI, tap the ⋮ icon in the top-right corner, and tap 'Allow restricted settings'. Then return to Accessibility settings and enable WhisperFlow AI.",
  },
  {
    q: "The floating orb disappears after locking my phone",
    a: "Some OEMs (Xiaomi, Oppo, Vivo, Realme, Samsung) aggressively kill background services. Set WhisperFlow AI battery usage to Unrestricted and enable Autostart if your phone offers it.",
  },
  {
    q: "Why did WhisperFlow skip a text box?",
    a: "For your privacy, WhisperFlow automatically skips password and sensitive credential fields and shows a toast notification instead.",
  },
];

export default function SupportPage() {
  return (
    <div className="mx-auto max-w-6xl px-4 py-14 sm:px-6 sm:py-20">
      <div className="max-w-2xl">
        <span className="inline-block rounded-full border border-electric/35 bg-electric/10 px-3 py-1 text-xs font-semibold text-electric-light">
          Help &amp; Feedback
        </span>
        <h1 className="mt-4 text-3xl font-extrabold tracking-tight text-white sm:text-4xl">
          WhisperFlow AI Support
        </h1>
        <p className="mt-3 text-base leading-relaxed text-slate-300">
          Check the quick fixes below or send us a message directly. Including your phone model and
          Android version helps us diagnose OEM-specific issues faster.
        </p>
      </div>

      <div className="mt-10 grid gap-8 lg:grid-cols-12">
        <section aria-labelledby="contact-form-heading" className="glass-card p-6 sm:p-8 lg:col-span-7">
          <h2 id="contact-form-heading" className="text-xl font-bold text-white">
            Send a Support Message
          </h2>
          <p className="mt-1 mb-6 text-sm text-slate-400">
            Protected by server-side rate limiting. Fields marked with * are required.
          </p>
          <SupportForm />
        </section>

        <aside aria-labelledby="faq-heading" className="space-y-4 lg:col-span-5">
          <h2 id="faq-heading" className="text-xl font-bold text-white">
            Common Fixes
          </h2>
          {FAQ_ITEMS.map((item) => (
            <article key={item.q} className="glass-card p-5">
              <h3 className="text-sm font-semibold text-electric-light">{item.q}</h3>
              <p className="mt-2 text-sm leading-relaxed text-slate-300">{item.a}</p>
            </article>
          ))}
        </aside>
      </div>
    </div>
  );
}
