import type { Config } from "tailwindcss";

const config: Config = {
  content: [
    "./src/pages/**/*.{js,ts,jsx,tsx,mdx}",
    "./src/components/**/*.{js,ts,jsx,tsx,mdx}",
    "./src/app/**/*.{js,ts,jsx,tsx,mdx}",
  ],
  theme: {
    extend: {
      colors: {
        obsidian: "#07050D",
        "obsidian-light": "#110C1D",
        electric: {
          DEFAULT: "#3B82F6",
          light: "#60A5FA",
        },
        violetglow: "#7C3AED",
      },
      animation: {
        float: "float 5s ease-in-out infinite",
        "pulse-ring": "pulseRing 2.8s cubic-bezier(0.24, 0, 0.38, 1) infinite",
        "pulse-slow": "pulse 6s cubic-bezier(0.4, 0, 0.6, 1) infinite",
      },
      keyframes: {
        float: {
          "0%, 100%": { transform: "translateY(0px)" },
          "50%": { transform: "translateY(-12px)" },
        },
        pulseRing: {
          "0%": { transform: "scale(0.9)", opacity: "0.75" },
          "70%": { transform: "scale(1.35)", opacity: "0" },
          "100%": { transform: "scale(1.35)", opacity: "0" },
        },
      },
    },
  },
  plugins: [],
};

export default config;
