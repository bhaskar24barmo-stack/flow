import { app } from "electron";
import { randomUUID } from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import {
  DEFAULT_BACKEND_URL,
  type ChatTurn,
  type DesktopSettings,
  type DictationHistoryItem,
} from "../shared/types";

interface PersistedData {
  settings: DesktopSettings;
  history: DictationHistoryItem[];
  chat: ChatTurn[];
}

export class DesktopStore {
  private readonly filePath: string;
  private data: PersistedData;

  constructor(customDir?: string) {
    const dir = customDir ?? app.getPath("userData");
    fs.mkdirSync(dir, { recursive: true });
    this.filePath = path.join(dir, "flowba-desktop-state.json");
    this.data = this.load();
  }

  private defaultSettings(): DesktopSettings {
    return {
      backendUrl: DEFAULT_BACKEND_URL,
      guestClientId: `flowba-desktop-${randomUUID().replace(/-/g, "").slice(0, 16)}`,
      selectedCharacterId: "kai_boy",
      skin: 0,
      characterSizePx: 112,
      avatarOpacity: 0.96,
      roamingEnabled: true,
      speechLanguage: "en-IN",
      aiPolishEnabled: true,
      useCloudStt: true,
      autoTypeIntoFocusedApp: true,
      voiceRepliesEnabled: true,
      ttsSpeed: 1.0,
      globalShortcut: "CommandOrControl+Shift+Space",
      paused: false,
    };
  }

  private load(): PersistedData {
    const defaults = this.defaultSettings();
    try {
      if (!fs.existsSync(this.filePath)) {
        return { settings: defaults, history: [], chat: [] };
      }
      const raw = fs.readFileSync(this.filePath, "utf8");
      const parsed = JSON.parse(raw) as Partial<PersistedData>;
      return {
        settings: {
          ...defaults,
          ...(parsed.settings ?? {}),
          guestClientId:
            parsed.settings?.guestClientId && parsed.settings.guestClientId.length >= 6
              ? parsed.settings.guestClientId
              : defaults.guestClientId,
        },
        history: Array.isArray(parsed.history) ? parsed.history.slice(0, 150) : [],
        chat: Array.isArray(parsed.chat) ? parsed.chat.slice(0, 60) : [],
      };
    } catch {
      return { settings: defaults, history: [], chat: [] };
    }
  }

  private flush(): void {
    try {
      fs.writeFileSync(this.filePath, JSON.stringify(this.data, null, 2), "utf8");
    } catch {
      // Ignore write failures silently
    }
  }

  getSettings(): DesktopSettings {
    return { ...this.data.settings };
  }

  saveSettings(patch: Partial<DesktopSettings>): DesktopSettings {
    this.data.settings = { ...this.data.settings, ...patch };
    this.flush();
    return this.getSettings();
  }

  getHistory(): DictationHistoryItem[] {
    return [...this.data.history];
  }

  addHistory(item: Omit<DictationHistoryItem, "id" | "createdAt">): DictationHistoryItem {
    const entry: DictationHistoryItem = {
      ...item,
      id: randomUUID(),
      createdAt: Date.now(),
    };
    this.data.history = [entry, ...this.data.history].slice(0, 150);
    this.flush();
    return entry;
  }

  clearHistory(): void {
    this.data.history = [];
    this.flush();
  }

  getChat(): ChatTurn[] {
    return [...this.data.chat];
  }

  appendChat(role: "user" | "assistant", content: string): ChatTurn {
    const turn: ChatTurn = {
      id: randomUUID(),
      role,
      content,
      createdAt: Date.now(),
    };
    this.data.chat = [...this.data.chat, turn].slice(-60);
    this.flush();
    return turn;
  }

  clearChat(): void {
    this.data.chat = [];
    this.flush();
  }
}
