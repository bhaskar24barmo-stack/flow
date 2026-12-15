export type CharacterArchetype = "boy" | "girl" | "jelly" | "cat" | "fox" | "owl" | "orb";

export type CharacterState = "idle" | "listening" | "thinking" | "speaking" | "sleeping";

export type CharacterActivity = "auto" | "stand" | "sit" | "run" | "wave" | "hop";

export interface Skin {
  id: number;
  name: string;
  primary: string;
  secondary: string;
  glow: string;
  eye: string;
  accent: string;
}

export const SKINS: Skin[] = [
  { id: 0, name: "Aurora Violet", primary: "#8B5CF6", secondary: "#3B82F6", glow: "#A855F7", eye: "#60A5FA", accent: "#F472B6" },
  { id: 1, name: "Mochi Peach", primary: "#FB7185", secondary: "#F59E0B", glow: "#F43F5E", eye: "#FDE68A", accent: "#FBCFE8" },
  { id: 2, name: "Cyber Mint", primary: "#10B981", secondary: "#06B6D4", glow: "#34D399", eye: "#A7F3D0", accent: "#67E8F9" },
  { id: 3, name: "Midnight Gold", primary: "#6366F1", secondary: "#1E1B4B", glow: "#818CF8", eye: "#FBBF24", accent: "#FDE047" },
  { id: 4, name: "Sakura Bloom", primary: "#EC4899", secondary: "#A855F7", glow: "#F472B6", eye: "#FBCFE8", accent: "#C4B5FD" },
  { id: 5, name: "Solar Fox", primary: "#F97316", secondary: "#DC2626", glow: "#FB923C", eye: "#FEF08A", accent: "#FCA5A5" },
];

export interface CharacterEntry {
  id: string;
  name: string;
  archetype: CharacterArchetype;
  description: string;
  defaultSkinIndex: number;
}

export const CHARACTERS: CharacterEntry[] = [
  {
    id: "kai_boy",
    name: "Kai (Boy)",
    archetype: "boy",
    description: "Playful companion boy who sits, runs across your desktop, waves, and talks with lip-sync.",
    defaultSkinIndex: 0,
  },
  {
    id: "hana_girl",
    name: "Hana (Girl)",
    archetype: "girl",
    description: "Energetic companion girl with twin ribbons who sits, jogs, waves, and chats.",
    defaultSkinIndex: 4,
  },
  {
    id: "mochi_jelly",
    name: "Mochi Jelly",
    archetype: "jelly",
    description: "Squishy translucent jelly blob that bounces and roams smoothly.",
    defaultSkinIndex: 1,
  },
  {
    id: "neko_cat",
    name: "Neko Cat",
    archetype: "cat",
    description: "Playful pocket cat with twitching ears, whiskers, and swishing tail.",
    defaultSkinIndex: 2,
  },
  {
    id: "kitsune_fox",
    name: "Kitsune Fox",
    archetype: "fox",
    description: "Curious fox spirit with fluffy tail and tufted ears.",
    defaultSkinIndex: 5,
  },
  {
    id: "night_owl",
    name: "Night Owl",
    archetype: "owl",
    description: "Cozy night owl with flapping wing tips and glowing eyes.",
    defaultSkinIndex: 0,
  },
  {
    id: "whisper_orb",
    name: "Flowba Orb",
    archetype: "orb",
    description: "Sleek futuristic visor orb companion.",
    defaultSkinIndex: 3,
  },
];

export interface DesktopSettings {
  backendUrl: string;
  guestClientId: string;
  selectedCharacterId: string;
  skin: number;
  characterSizePx: number;
  avatarOpacity: number;
  roamingEnabled: boolean;
  speechLanguage: string;
  aiPolishEnabled: boolean;
  useCloudStt: boolean;
  autoTypeIntoFocusedApp: boolean;
  voiceRepliesEnabled: boolean;
  ttsSpeed: number;
  globalShortcut: string;
  paused: boolean;
}

export interface DictationHistoryItem {
  id: string;
  createdAt: number;
  rawText: string;
  finalText: string;
  language: string;
  mode: "dictate" | "polish" | "command" | "talk";
  typedIntoApp: boolean;
}

export interface ChatTurn {
  id: string;
  role: "user" | "assistant";
  content: string;
  createdAt: number;
}

export interface CommandResult {
  handled: boolean;
  success: boolean;
  summary: string;
  detail: string;
}

export interface DesktopStateSnapshot {
  settings: DesktopSettings;
  history: DictationHistoryItem[];
  chat: ChatTurn[];
  overlayVisible: boolean;
  dockAnchoredRight: boolean;
}

export const SPEECH_LANGUAGES = [
  { tag: "en-IN", label: "English (India)", apiCode: "en" },
  { tag: "en-US", label: "English (US)", apiCode: "en" },
  { tag: "hi-IN", label: "Hindi", apiCode: "hi" },
  { tag: "bn-IN", label: "Bengali", apiCode: "bn" },
  { tag: "te-IN", label: "Telugu", apiCode: "te" },
  { tag: "auto", label: "Auto-detect", apiCode: "" },
] as const;

export const DEFAULT_BACKEND_URL = "https://whisperflow-ai.vercel.app";
