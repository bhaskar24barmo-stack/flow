import type { Metadata } from "next";
import type { ReactNode } from "react";
import { Footer } from "@/components/Footer";
import { Navbar } from "@/components/Navbar";
import "./globals.css";

const appUrl = process.env.NEXT_PUBLIC_APP_URL?.trim() || "https://whisperflow.ai";

export const metadata: Metadata = {
  metadataBase: new URL(appUrl),
  title: {
    default: "WhisperFlow AI — Floating Hold-to-Talk Voice Assistant for Android",
    template: "%s | WhisperFlow AI",
  },
  description:
    "Hold the floating animated assistant, speak naturally, and release to type directly into any Android app. Privacy-first, no silent recording, password-field safe.",
  keywords: [
    "WhisperFlow AI",
    "Android voice assistant",
    "hold to talk",
    "speech to text Android",
    "floating voice typing",
    "on-device translation",
  ],
  openGraph: {
    title: "WhisperFlow AI — Hold to Talk. Release to Type Anywhere.",
    description:
      "A floating animated assistant for Android that types your speech into WhatsApp, Telegram, Slack, or any text field with strict privacy protections.",
    type: "website",
    url: appUrl,
    siteName: "WhisperFlow AI",
  },
  twitter: {
    card: "summary_large_image",
    title: "WhisperFlow AI — Floating Voice Assistant for Android",
    description:
      "Hold to talk, release to type into any app. Privacy-first Android voice assistant.",
  },
};

export default function RootLayout({ children }: { children: ReactNode }) {
  return (
    <html lang="en" className="dark">
      <body className="flex min-h-screen flex-col text-slate-100 antialiased selection:bg-electric/40 selection:text-white">
        <a
          href="#main-content"
          className="sr-only focus:not-sr-only focus:fixed focus:left-4 focus:top-4 focus:z-50 focus:rounded-lg focus:bg-electric focus:px-4 focus:py-2 focus:text-sm focus:font-semibold focus:text-white"
        >
          Skip to main content
        </a>
        <Navbar />
        <main id="main-content" className="flex-1">
          {children}
        </main>
        <Footer />
      </body>
    </html>
  );
}
