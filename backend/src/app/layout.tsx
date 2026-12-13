import type { Metadata } from "next";
import type { ReactNode } from "react";
import { Footer } from "@/components/Footer";
import { Navbar } from "@/components/Navbar";
import "./globals.css";

const appUrl = process.env.NEXT_PUBLIC_APP_URL?.trim() || "https://whisperflow-ai.vercel.app";

export const metadata: Metadata = {
  metadataBase: new URL(appUrl),
  title: {
    default: "Flowba AI — Floating Jelly & Creature Voice Companion for Android",
    template: "%s | Flowba AI",
  },
  description:
    "Summon customizable jelly, cat, fox, or orb companions that roam lightly across your Android screen. Enjoy 1-to-1 voice conversation, Groq Whisper speech-to-text, OpenRouter AI polish, and crystal-clear TTS replies.",
  keywords: [
    "Flowba AI",
    "WhisperFlow AI",
    "Android floating companion",
    "hold to talk",
    "Groq Whisper Android",
    "voice conversation assistant",
    "on-device translation",
  ],
  openGraph: {
    title: "Flowba AI — Always-On Creature Companion & Voice Assistant",
    description:
      "Customizable floating jelly & cat companions for Android with 1-to-1 voice conversation, clear TTS voice replies, and hold-to-talk dictation into any app.",
    type: "website",
    url: appUrl,
    siteName: "Flowba AI",
  },
  twitter: {
    card: "summary_large_image",
    title: "Flowba AI — Floating Creature Voice Companion for Android",
    description:
      "Speak one-to-one or hold to dictate into any app with customizable roaming creatures and privacy-first controls.",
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
