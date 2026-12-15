export type DesktopActionType =
  | "OPEN_TARGET"
  | "OPEN_SETTINGS"
  | "SEARCH_WEB"
  | "SEARCH_MAPS"
  | "SET_TIMER";

export interface ParsedDesktopCommand {
  action: DesktopActionType;
  target: string;
  seconds?: number;
  summary: string;
}

const POLITE_PREFIX =
  /^(?:hey\s+flowba|ok\s+flowba|okay\s+flowba|flowba|please|can\s+you|could\s+you|would\s+you|will\s+you|go\s+ahead\s+and|help\s+me|i\s+want\s+to)[,\s]+/i;

const UNSAFE_TARGET = /(?:[;&|`$><]|\.\.|file:|javascript:|cmd|powershell)/i;

const TIMER_REGEX =
  /\b(?:set\s+(?:a\s+)?)?timer\s+(?:for\s+)?(\d+)\s*(seconds?|secs?|s|minutes?|mins?|m|hours?|hrs?|h)\b/i;

const MAPS_REGEX =
  /^(?:search\s+maps?(?:\s+for)?|directions?\s+to|navigate\s+to|find\s+on\s+maps?)\s+(.+)$/i;

const WEB_SEARCH_REGEX =
  /^(?:search(?:\s+google|\s+the\s+web)?\s+(?:for\s+)?|google\s+)(.+)$/i;

const SETTINGS_REGEX =
  /^(?:(?:open|show|turn\s+on|turn\s+off|enable|disable|toggle)\s+)?(?:the\s+)?(wifi|wi-fi|bluetooth|notifications?|battery|display|sound|privacy|apps?|windows\s+update)(?:\s+settings)?$|^open\s+(?:the\s+)?settings$/i;

const OPEN_APP_REGEX = /^(?:open|launch|start|run)\s+(?:up\s+)?(?:the\s+)?(.+?)(?:\s+app)?$/i;

export function parseDesktopCommand(rawUtterance: string): ParsedDesktopCommand | null {
  let text = rawUtterance.trim().replace(/[.!?]+$/, "").trim();
  while (true) {
    const next = text.replace(POLITE_PREFIX, "").trim();
    if (next === text) break;
    text = next;
  }
  if (!text || UNSAFE_TARGET.test(text)) return null;

  const timerMatch = text.match(TIMER_REGEX);
  if (timerMatch) {
    const amount = Number.parseInt(timerMatch[1] ?? "", 10);
    const unit = (timerMatch[2] ?? "").toLowerCase();
    if (Number.isFinite(amount) && amount > 0 && amount <= 86_400) {
      const mult = unit.startsWith("h") ? 3600 : unit.startsWith("m") ? 60 : 1;
      const seconds = amount * mult;
      return {
        action: "SET_TIMER",
        target: String(seconds),
        seconds,
        summary: `Set timer for ${amount} ${unit}`,
      };
    }
  }

  const mapsMatch = text.match(MAPS_REGEX);
  if (mapsMatch?.[1]) {
    const q = mapsMatch[1].trim();
    return {
      action: "SEARCH_MAPS",
      target: q,
      summary: `Search maps for ${q}`,
    };
  }

  const searchMatch = text.match(WEB_SEARCH_REGEX);
  if (searchMatch?.[1]) {
    const q = searchMatch[1].trim();
    return {
      action: "SEARCH_WEB",
      target: q,
      summary: `Search web for "${q}"`,
    };
  }

  const settingsMatch = text.match(SETTINGS_REGEX);
  if (settingsMatch) {
    const rawKey = (settingsMatch[1] ?? "settings").toLowerCase().replace(/[\s-]+/g, "");
    return {
      action: "OPEN_SETTINGS",
      target: rawKey || "settings",
      summary: `Open ${rawKey || "Windows"} settings`,
    };
  }

  const openMatch = text.match(OPEN_APP_REGEX);
  if (openMatch?.[1]) {
    const app = openMatch[1].trim().replace(/^["']|["']$/g, "");
    if (app && app.length <= 64) {
      return {
        action: "OPEN_TARGET",
        target: app,
        summary: `Open ${app}`,
      };
    }
  }

  return null;
}
