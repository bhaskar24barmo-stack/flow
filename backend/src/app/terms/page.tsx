import type { Metadata } from "next";

export const metadata: Metadata = {
  title: "Terms of Use",
  description: "Terms of Use for the WhisperFlow AI Android application and cloud AI proxy.",
};

export default function TermsPage() {
  return (
    <div className="mx-auto max-w-4xl px-4 py-14 sm:px-6 sm:py-20">
      <header>
        <span className="inline-block rounded-full border border-electric/35 bg-electric/10 px-3 py-1 text-xs font-semibold text-electric-light">
          Effective Date: December 2026
        </span>
        <h1 className="mt-4 text-3xl font-extrabold tracking-tight text-white sm:text-4xl">
          Terms of Use
        </h1>
        <p className="mt-3 text-base leading-relaxed text-slate-300">
          By downloading or using WhisperFlow AI or accessing our backend services, you agree to
          these Terms of Use.
        </p>
      </header>

      <div className="mt-10 space-y-6">
        <section className="glass-card p-6 sm:p-8">
          <h2 className="text-xl font-bold text-white">1. Service Scope &amp; Beta Software</h2>
          <p className="mt-2 text-sm leading-relaxed text-slate-300">
            WhisperFlow AI is provided as beta software. On-device speech recognition and
            translation depend on your Android OS and installed ML Kit language packs, while
            optional cloud AI endpoints depend on third-party model providers and are subject to
            daily request and token quotas.
          </p>
        </section>

        <section className="glass-card p-6 sm:p-8">
          <h2 className="text-xl font-bold text-white">2. Acceptable Use</h2>
          <p className="mt-2 text-sm leading-relaxed text-slate-300">
            You agree not to abuse, reverse-engineer, bypass rate limits, automate spam against
            the AI or support APIs, or use WhisperFlow AI to generate unlawful, abusive, or
            harmful content. Accounts violating fair-use quotas or security boundaries may be
            throttled or suspended.
          </p>
        </section>

        <section className="glass-card p-6 sm:p-8">
          <h2 className="text-xl font-bold text-white">3. AI Output Accuracy</h2>
          <p className="mt-2 text-sm leading-relaxed text-slate-300">
            Speech transcriptions, translations, summaries, and AI rewrites may occasionally
            contain inaccuracies. You are responsible for reviewing inserted or generated text
            before sending messages or making decisions based on AI output.
          </p>
        </section>

        <section className="glass-card p-6 sm:p-8">
          <h2 className="text-xl font-bold text-white">4. Disclaimer of Warranties</h2>
          <p className="mt-2 text-sm leading-relaxed text-slate-300">
            To the maximum extent permitted by law, WhisperFlow AI is provided &ldquo;as is&rdquo;
            without warranties of uninterrupted availability, fitness for a particular purpose, or
            compatibility with every OEM Android customization.
          </p>
        </section>
      </div>
    </div>
  );
}
