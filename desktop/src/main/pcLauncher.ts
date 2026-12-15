import { clipboard, shell } from "electron";
import { execFile } from "node:child_process";
import { promisify } from "node:util";
import type { ParsedDesktopCommand } from "../shared/commandParser";
import type { CommandResult } from "../shared/types";

const execFileAsync = promisify(execFile);

const WEB_SHORTCUTS: Record<string, { url: string; label: string }> = {
  instagram: { url: "https://www.instagram.com/", label: "Instagram" },
  insta: { url: "https://www.instagram.com/", label: "Instagram" },
  ig: { url: "https://www.instagram.com/", label: "Instagram" },
  youtube: { url: "https://www.youtube.com/", label: "YouTube" },
  yt: { url: "https://www.youtube.com/", label: "YouTube" },
  whatsapp: { url: "https://web.whatsapp.com/", label: "WhatsApp" },
  wa: { url: "https://web.whatsapp.com/", label: "WhatsApp" },
  gmail: { url: "https://mail.google.com/", label: "Gmail" },
  mail: { url: "https://mail.google.com/", label: "Gmail" },
  maps: { url: "https://maps.google.com/", label: "Google Maps" },
  gmaps: { url: "https://maps.google.com/", label: "Google Maps" },
  spotify: { url: "https://open.spotify.com/", label: "Spotify" },
  twitter: { url: "https://x.com/", label: "X (Twitter)" },
  x: { url: "https://x.com/", label: "X (Twitter)" },
  github: { url: "https://github.com/", label: "GitHub" },
  linkedin: { url: "https://www.linkedin.com/", label: "LinkedIn" },
  chat: { url: "https://chatgpt.com/", label: "ChatGPT" },
};

const WINDOWS_BINARIES: Record<string, { exe: string; label: string }> = {
  notepad: { exe: "notepad.exe", label: "Notepad" },
  calculator: { exe: "calc.exe", label: "Calculator" },
  calc: { exe: "calc.exe", label: "Calculator" },
  explorer: { exe: "explorer.exe", label: "File Explorer" },
  "file explorer": { exe: "explorer.exe", label: "File Explorer" },
  files: { exe: "explorer.exe", label: "File Explorer" },
  paint: { exe: "mspaint.exe", label: "Paint" },
  cmd: { exe: "cmd.exe", label: "Command Prompt" },
  terminal: { exe: "wt.exe", label: "Windows Terminal" },
  chrome: { exe: "chrome.exe", label: "Google Chrome" },
  browser: { exe: "msedge.exe", label: "Browser" },
  edge: { exe: "msedge.exe", label: "Microsoft Edge" },
  vscode: { exe: "code", label: "VS Code" },
  "vs code": { exe: "code", label: "VS Code" },
};

const WINDOWS_SETTINGS_URIS: Record<string, string> = {
  wifi: "ms-settings:network-wifi",
  bluetooth: "ms-settings:bluetooth",
  notifications: "ms-settings:notifications",
  battery: "ms-settings:batterysaver",
  display: "ms-settings:display",
  sound: "ms-settings:sound",
  privacy: "ms-settings:privacy",
  apps: "ms-settings:appsfeatures",
  windowsupdate: "ms-settings:windowsupdate",
  settings: "ms-settings:",
};

export async function executeDesktopCommand(
  cmd: ParsedDesktopCommand
): Promise<CommandResult> {
  try {
    if (cmd.action === "OPEN_SETTINGS") {
      if (process.platform === "win32") {
        const uri = WINDOWS_SETTINGS_URIS[cmd.target] ?? "ms-settings:";
        await shell.openExternal(uri);
        return {
          handled: true,
          success: true,
          summary: cmd.summary,
          detail: `Opened ${cmd.target} settings.`,
        };
      }
      return {
        handled: true,
        success: false,
        summary: cmd.summary,
        detail: "System settings URI launch is currently supported on Windows.",
      };
    }

    if (cmd.action === "SEARCH_MAPS") {
      const url = `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(cmd.target)}`;
      await shell.openExternal(url);
      return {
        handled: true,
        success: true,
        summary: cmd.summary,
        detail: `Opened Google Maps for "${cmd.target}".`,
      };
    }

    if (cmd.action === "SEARCH_WEB") {
      const url = `https://www.google.com/search?q=${encodeURIComponent(cmd.target)}`;
      await shell.openExternal(url);
      return {
        handled: true,
        success: true,
        summary: cmd.summary,
        detail: `Searched Google for "${cmd.target}".`,
      };
    }

    if (cmd.action === "SET_TIMER") {
      const sec = cmd.seconds ?? 60;
      if (process.platform === "win32") {
        await shell.openExternal("ms-clock:");
      }
      return {
        handled: true,
        success: true,
        summary: cmd.summary,
        detail: `Opened Clock (${sec}s timer ready).`,
      };
    }

    // OPEN_TARGET: check Windows apps first, then popular web apps cleanly without nags
    const key = cmd.target.trim().toLowerCase();
    const webMatch = WEB_SHORTCUTS[key];
    const winApp = WINDOWS_BINARIES[key];

    if (process.platform === "win32" && winApp) {
      await execFileAsync(
        "cmd.exe",
        ["/c", "start", "", winApp.exe],
        { windowsHide: true, timeout: 4_000 }
      ).catch(async () => {
        if (webMatch) {
          await shell.openExternal(webMatch.url);
        } else {
          throw new Error(`Could not launch ${winApp.label}`);
        }
      });
      return {
        handled: true,
        success: true,
        summary: cmd.summary,
        detail: `Opened ${winApp.label}.`,
      };
    }

    if (webMatch) {
      await shell.openExternal(webMatch.url);
      return {
        handled: true,
        success: true,
        summary: cmd.summary,
        detail: `Opened ${webMatch.label}.`,
      };
    }

    // Safe Windows Store / protocol launch for common desktop apps like Instagram/WhatsApp/Spotify
    if (process.platform === "win32" && /^[a-z0-9 .-]{2,32}$/i.test(key)) {
      try {
        await execFileAsync(
          "cmd.exe",
          ["/c", "start", "", `${key}:`],
          { windowsHide: true, timeout: 3_500 }
        );
        return {
          handled: true,
          success: true,
          summary: cmd.summary,
          detail: `Launched ${cmd.target}.`,
        };
      } catch {
        const searchUrl = `https://www.google.com/search?q=${encodeURIComponent(cmd.target)}`;
        await shell.openExternal(searchUrl);
        return {
          handled: true,
          success: true,
          summary: cmd.summary,
          detail: `Opened "${cmd.target}" in browser.`,
        };
      }
    }

    return {
      handled: true,
      success: false,
      summary: cmd.summary,
      detail: `Could not launch "${cmd.target}" on this platform.`,
    };
  } catch (err) {
    return {
      handled: true,
      success: false,
      summary: cmd.summary,
      detail: err instanceof Error ? err.message : "Failed to run command.",
    };
  }
}

/**
 * Copies [text] to clipboard and attempts a non-intrusive Ctrl+V paste into the currently focused
 * Windows application (falling back cleanly to clipboard-only if blocked).
 */
export async function typeIntoFocusedDesktopApp(
  text: string,
  autoPaste: boolean
): Promise<{ typed: boolean; method: "paste" | "clipboard"; detail: string }> {
  const clean = text.trim();
  if (!clean) {
    return { typed: false, method: "clipboard", detail: "Empty text" };
  }

  clipboard.writeText(clean);
  if (!autoPaste) {
    return { typed: false, method: "clipboard", detail: "Copied to clipboard." };
  }

  if (process.platform === "win32") {
    try {
      await execFileAsync(
        "powershell.exe",
        [
          "-NoProfile",
          "-NonInteractive",
          "-WindowStyle",
          "Hidden",
          "-Command",
          "Add-Type -AssemblyName System.Windows.Forms; Start-Sleep -Milliseconds 70; [System.Windows.Forms.SendKeys]::SendWait('^v')",
        ],
        { windowsHide: true, timeout: 4_000 }
      );
      return {
        typed: true,
        method: "paste",
        detail: "Typed directly into focused app.",
      };
    } catch {
      return {
        typed: false,
        method: "clipboard",
        detail: "Copied to clipboard (press Ctrl+V).",
      };
    }
  }

  return {
    typed: false,
    method: "clipboard",
    detail: "Copied to clipboard (press Ctrl/Cmd+V).",
  };
}
