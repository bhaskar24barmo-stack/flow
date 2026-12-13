export function HeroCharacter() {
  return (
    <div
      className="relative mx-auto flex h-72 w-72 items-center justify-center sm:h-80 sm:w-80"
      aria-label="Animated WhisperFlow AI floating voice character"
      role="img"
    >
      {/* Ambient violet-blue aura */}
      <div className="absolute inset-4 rounded-full bg-gradient-to-tr from-violetglow/35 via-electric/25 to-electric-light/20 blur-3xl animate-pulse-slow" />

      {/* Expanding acoustic pulse rings */}
      <span className="absolute h-52 w-52 rounded-full border border-electric/35 animate-pulse-ring" />
      <span
        className="absolute h-64 w-64 rounded-full border border-violetglow/30 animate-pulse-ring"
        style={{ animationDelay: "1.1s" }}
      />

      {/* Floating orb mascot */}
      <div className="relative animate-float">
        <svg
          width="210"
          height="210"
          viewBox="0 0 210 210"
          fill="none"
          xmlns="http://www.w3.org/2000/svg"
          className="drop-shadow-[0_18px_40px_rgba(59,130,246,0.38)]"
        >
          <defs>
            <radialGradient id="wfBody" cx="35%" cy="30%" r="70%">
              <stop offset="0%" stopColor="#60A5FA" />
              <stop offset="48%" stopColor="#3B82F6" />
              <stop offset="100%" stopColor="#4C1D95" />
            </radialGradient>
            <linearGradient id="wfVisor" x1="0%" y1="0%" x2="100%" y2="100%">
              <stop offset="0%" stopColor="#090714" />
              <stop offset="100%" stopColor="#16102B" />
            </linearGradient>
            <linearGradient id="wfRing" x1="0%" y1="0%" x2="100%" y2="0%">
              <stop offset="0%" stopColor="#60A5FA" stopOpacity="0.9" />
              <stop offset="100%" stopColor="#A78BFA" stopOpacity="0.9" />
            </linearGradient>
          </defs>

          {/* Outer floating halo */}
          <ellipse
            cx="105"
            cy="105"
            rx="86"
            ry="86"
            stroke="url(#wfRing)"
            strokeWidth="1.5"
            strokeDasharray="6 6"
            opacity="0.7"
          />

          {/* Core character sphere */}
          <circle cx="105" cy="102" r="66" fill="url(#wfBody)" />
          <circle
            cx="105"
            cy="102"
            r="65"
            stroke="rgba(255,255,255,0.28)"
            strokeWidth="2"
          />

          {/* Face visor */}
          <rect
            x="61"
            y="76"
            width="88"
            height="46"
            rx="23"
            fill="url(#wfVisor)"
            stroke="rgba(96,165,250,0.45)"
            strokeWidth="1.5"
          />

          {/* Glowing eyes */}
          <circle cx="88" cy="99" r="6.5" fill="#60A5FA" />
          <circle cx="122" cy="99" r="6.5" fill="#60A5FA" />
          <circle cx="86" cy="97" r="2" fill="#EFF6FF" />
          <circle cx="120" cy="97" r="2" fill="#EFF6FF" />

          {/* Voice waveform indicator inside visor */}
          <rect x="97" y="96" width="3" height="8" rx="1.5" fill="#A78BFA" />
          <rect x="103" y="92" width="3" height="16" rx="1.5" fill="#60A5FA" />
          <rect x="109" y="96" width="3" height="8" rx="1.5" fill="#A78BFA" />

          {/* Floating shadow */}
          <ellipse
            cx="105"
            cy="185"
            rx="42"
            ry="7"
            fill="rgba(59, 130, 246, 0.22)"
          />
        </svg>
      </div>
    </div>
  );
}
