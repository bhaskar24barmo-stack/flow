"use client";

import { useState } from "react";

type CreatureId = "jelly" | "cat" | "fox" | "orb";
type PreviewState = "idle" | "listening" | "thinking" | "speaking";

interface CreatureMeta {
  id: CreatureId;
  name: string;
  tagline: string;
  primary: string;
  secondary: string;
  glow: string;
  eye: string;
}

const CREATURES: CreatureMeta[] = [
  {
    id: "jelly",
    name: "Mochi Jelly",
    tagline: "Squishy translucent blob that bounces along screen edges",
    primary: "#38BDF8",
    secondary: "#6366F1",
    glow: "#A78BFA",
    eye: "#F0F9FF",
  },
  {
    id: "cat",
    name: "Neko Cat",
    tagline: "Playful pocket cat with twitching ears & swishing tail",
    primary: "#F472B6",
    secondary: "#7C3AED",
    glow: "#FB7185",
    eye: "#FFF1F2",
  },
  {
    id: "fox",
    name: "Kitsune Fox",
    tagline: "Curious sunlit fox spirit that peeks around your keyboard",
    primary: "#FB923C",
    secondary: "#7C2D12",
    glow: "#FDBA74",
    eye: "#FFF7ED",
  },
  {
    id: "orb",
    name: "Flowba Orb",
    tagline: "Minimal futuristic orb with audio-reactive glow rings",
    primary: "#8B5CF6",
    secondary: "#1E1B4B",
    glow: "#60A5FA",
    eye: "#E0F2FE",
  },
];

const STATE_LABELS: Record<PreviewState, { label: string; hint: string }> = {
  idle: { label: "Idle Roam", hint: "Floating gently along screen edges — never blocking your keyboard." },
  listening: { label: "Listening", hint: "MIC badge active • capturing 16 kHz audio for Groq Whisper." },
  thinking: { label: "AI Polish", hint: "Thinking cleanly • refining dictation or preparing clear speech." },
  speaking: { label: "Speaking", hint: "Crystal-clear TTS reply • tap creature anytime to barge in." },
};

export function HeroCharacter() {
  const [creatureId, setCreatureId] = useState<CreatureId>("jelly");
  const [state, setState] = useState<PreviewState>("idle");

  const creature = CREATURES.find((c) => c.id === creatureId) ?? CREATURES[0]!;
  const stateInfo = STATE_LABELS[state];

  return (
    <div className="flex flex-col items-center">
      {/* Live stage */}
      <div
        className="relative flex h-72 w-full items-center justify-center sm:h-80"
        aria-label={`Interactive Flowba AI ${creature.name} character preview in ${state} state`}
        role="img"
      >
        <div
          className="absolute inset-8 rounded-full blur-3xl transition-colors duration-500 animate-pulse-slow"
          style={{
            background: `radial-gradient(circle, ${creature.glow}55 0%, ${creature.primary}33 50%, transparent 75%)`,
          }}
        />

        {state === "listening" && (
          <>
            <span className="absolute h-48 w-48 rounded-full border border-sky-400/45 animate-pulse-ring" />
            <span
              className="absolute h-60 w-60 rounded-full border border-violet-400/35 animate-pulse-ring"
              style={{ animationDelay: "0.9s" }}
            />
          </>
        )}

        {/* Visible privacy mic chip when listening */}
        {state === "listening" && (
          <div className="absolute right-4 top-3 flex items-center gap-1.5 rounded-full border border-rose-400/70 bg-obsidian/90 px-2.5 py-1 text-[11px] font-bold tracking-wide text-white shadow-lg">
            <span className="h-2 w-2 animate-pulse rounded-full bg-rose-500" />
            MIC ON
          </div>
        )}

        {state === "speaking" && (
          <div className="absolute right-4 top-3 rounded-full border border-emerald-400/60 bg-obsidian/90 px-2.5 py-1 text-[11px] font-semibold text-emerald-300 shadow-lg">
            Voice Reply • Tap to Barge In
          </div>
        )}

        <div className="relative animate-float">
          <svg
            width="220"
            height="210"
            viewBox="0 0 220 210"
            fill="none"
            xmlns="http://www.w3.org/2000/svg"
            className="drop-shadow-[0_22px_45px_rgba(59,130,246,0.34)] transition-transform duration-300"
            style={{
              transform:
                state === "listening"
                  ? "scale(1.06)"
                  : state === "speaking"
                    ? "scale(1.03)"
                    : "scale(1)",
            }}
          >
            <defs>
              <radialGradient id="flowbaBody" cx="34%" cy="28%" r="74%">
                <stop offset="0%" stopColor={creature.eye} stopOpacity="0.95" />
                <stop offset="28%" stopColor={creature.primary} stopOpacity="0.92" />
                <stop offset="100%" stopColor={creature.secondary} stopOpacity="0.96" />
              </radialGradient>
              <linearGradient id="flowbaShine" x1="0%" y1="0%" x2="100%" y2="100%">
                <stop offset="0%" stopColor="#FFFFFF" stopOpacity="0.58" />
                <stop offset="100%" stopColor="#FFFFFF" stopOpacity="0" />
              </linearGradient>
            </defs>

            {/* Ground shadow */}
            <ellipse
              cx="110"
              cy="184"
              rx="48"
              ry="8"
              fill={creature.glow}
              fillOpacity="0.22"
            />

            {/* Tail for Cat / Fox */}
            {(creatureId === "cat" || creatureId === "fox") && (
              <path
                d={
                  creatureId === "fox"
                    ? "M154 136 C192 128, 198 86, 174 78 C162 74, 154 96, 156 116"
                    : "M155 138 C186 134, 192 98, 176 84"
                }
                stroke={creature.primary}
                strokeWidth={creatureId === "fox" ? 16 : 11}
                strokeLinecap="round"
                fill="none"
              />
            )}

            {/* Ears / Jelly sprouts */}
            {creatureId === "jelly" && (
              <>
                <circle cx="84" cy="44" r="9" fill={creature.primary} fillOpacity="0.85" />
                <circle cx="136" cy="46" r="7" fill={creature.glow} fillOpacity="0.85" />
              </>
            )}

            {(creatureId === "cat" || creatureId === "fox") && (
              <>
                <path
                  d="M66 78 L58 34 L94 58 Z"
                  fill={creature.primary}
                  stroke="rgba(255,255,255,0.28)"
                  strokeWidth="2"
                  strokeLinejoin="round"
                />
                <path d="M70 70 L65 44 L86 58 Z" fill="#FBCFE8" fillOpacity="0.7" />
                <path
                  d="M154 78 L162 34 L126 58 Z"
                  fill={creature.primary}
                  stroke="rgba(255,255,255,0.28)"
                  strokeWidth="2"
                  strokeLinejoin="round"
                />
                <path d="M150 70 L155 44 L134 58 Z" fill="#FBCFE8" fillOpacity="0.7" />
              </>
            )}

            {/* Organic creature silhouette */}
            {creatureId === "jelly" ? (
              <path
                d="M52 114 C48 64, 76 46, 110 46 C144 46, 172 64, 168 114 C166 150, 148 164, 130 162 C119 161, 116 167, 110 167 C104 167, 101 161, 90 162 C72 164, 54 150, 52 114 Z"
                fill="url(#flowbaBody)"
                stroke="rgba(255,255,255,0.36)"
                strokeWidth="2.5"
              />
            ) : (
              <rect
                x="52"
                y="50"
                width="116"
                height="112"
                rx="56"
                fill="url(#flowbaBody)"
                stroke="rgba(255,255,255,0.32)"
                strokeWidth="2.5"
              />
            )}

            {/* Glossy jelly specular highlight */}
            <ellipse
              cx="88"
              cy="76"
              rx="22"
              ry="10"
              transform="rotate(-18 88 76)"
              fill="url(#flowbaShine)"
            />

            {/* Orbiting dots while thinking */}
            {state === "thinking" && (
              <>
                <circle cx="54" cy="48" r="5" fill="#A78BFA" />
                <circle cx="110" cy="28" r="6" fill="#38BDF8" />
                <circle cx="166" cy="48" r="5" fill="#F472B6" />
              </>
            )}

            {/* Face expressions */}
            <ellipse cx="90" cy="102" rx="7.5" ry={state === "speaking" ? 8.5 : 9.5} fill="#090714" />
            <ellipse cx="130" cy="102" rx="7.5" ry={state === "speaking" ? 8.5 : 9.5} fill="#090714" />
            <circle cx="87.5" cy="99" r="2.6" fill="#FFFFFF" />
            <circle cx="127.5" cy="99" r="2.6" fill="#FFFFFF" />

            {/* Soft blush cheeks */}
            <ellipse cx="75" cy="115" rx="7" ry="4" fill="#FB7185" fillOpacity="0.45" />
            <ellipse cx="145" cy="115" rx="7" ry="4" fill="#FB7185" fillOpacity="0.45" />

            {/* Whiskers for cat / fox */}
            {(creatureId === "cat" || creatureId === "fox") && (
              <g stroke="#FFFFFF" strokeOpacity="0.55" strokeWidth="1.8" strokeLinecap="round">
                <line x1="42" y1="106" x2="62" y2="110" />
                <line x1="40" y1="116" x2="62" y2="116" />
                <line x1="158" y1="110" x2="178" y2="106" />
                <line x1="158" y1="116" x2="180" y2="116" />
              </g>
            )}

            {/* Animated mouth */}
            {state === "listening" || state === "speaking" ? (
              <ellipse
                cx="110"
                cy="121"
                rx="9"
                ry={state === "speaking" ? 8 : 6}
                fill="#090714"
              />
            ) : creatureId === "cat" || creatureId === "fox" ? (
              <path
                d="M101 118 Q105.5 124 110 118 Q114.5 124 119 118"
                stroke="#090714"
                strokeWidth="2.6"
                strokeLinecap="round"
                fill="none"
              />
            ) : (
              <path
                d="M101 118 Q110 126 119 118"
                stroke="#090714"
                strokeWidth="2.8"
                strokeLinecap="round"
                fill="none"
              />
            )}
          </svg>
        </div>
      </div>

      {/* Creature & State Interactive Switcher */}
      <div className="w-full space-y-3 rounded-2xl border border-white/10 bg-obsidian/80 p-3.5">
        <div className="flex flex-wrap justify-center gap-1.5" role="group" aria-label="Select creature avatar">
          {CREATURES.map((item) => (
            <button
              key={item.id}
              type="button"
              onClick={() => setCreatureId(item.id)}
              className={`rounded-full px-3 py-1 text-xs font-semibold transition ${
                creatureId === item.id
                  ? "bg-gradient-to-r from-electric to-violetglow text-white shadow-[0_0_16px_rgba(59,130,246,0.45)]"
                  : "border border-white/10 bg-white/[0.04] text-slate-300 hover:bg-white/[0.08]"
              }`}
            >
              {item.name}
            </button>
          ))}
        </div>

        <div className="flex flex-wrap justify-center gap-1.5" role="group" aria-label="Select avatar state">
          {(Object.keys(STATE_LABELS) as PreviewState[]).map((key) => (
            <button
              key={key}
              type="button"
              onClick={() => setState(key)}
              className={`rounded-lg px-2.5 py-1 text-[11px] font-medium transition ${
                state === key
                  ? "border border-electric-light/60 bg-electric/20 text-electric-light"
                  : "text-slate-400 hover:bg-white/[0.05] hover:text-slate-200"
              }`}
            >
              {STATE_LABELS[key].label}
            </button>
          ))}
        </div>

        <p className="text-center text-xs text-slate-300">
          <span className="font-semibold text-white">{creature.name}:</span> {stateInfo.hint}
        </p>
      </div>
    </div>
  );
}
