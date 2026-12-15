import {
  app,
  BrowserWindow,
  globalShortcut,
  ipcMain,
  Menu,
  nativeImage,
  screen,
  shell,
  Tray,
} from "electron";
import path from "node:path";
import { parseDesktopCommand } from "../shared/commandParser";
import type {
  CharacterState,
  DesktopSettings,
  DesktopStateSnapshot,
  DictationHistoryItem,
} from "../shared/types";
import { BackendApiClient } from "./backendClient";
import { executeDesktopCommand, typeIntoFocusedDesktopApp } from "./pcLauncher";
import { DesktopStore } from "./store";

let store: DesktopStore;
let apiClient: BackendApiClient;
let overlayWindow: BrowserWindow | null = null;
let studioWindow: BrowserWindow | null = null;
let tray: Tray | null = null;
let overlayVisible = true;
let isQuitting = false;
let overlayMode: "pill" | "dock" | "bubble" | "pill-talk" = "pill";
let anchorX = -1;
let anchorY = -1;
let activeCharState: CharacterState = "idle";

function buildTrayIcon(): Electron.NativeImage {
  const size = 16;
  const rgba = Buffer.alloc(size * size * 4);
  const cx = (size - 1) / 2;
  const cy = (size - 1) / 2;
  for (let y = 0; y < size; y++) {
    for (let x = 0; x < size; x++) {
      const dx = x - cx;
      const dy = y - cy;
      const dist = Math.sqrt(dx * dx + dy * dy);
      const idx = (y * size + x) * 4;
      if (dist <= 7.2) {
        const t = x / size;
        rgba[idx] = Math.round(139 * (1 - t) + 59 * t); // R
        rgba[idx + 1] = Math.round(92 * (1 - t) + 130 * t); // G
        rgba[idx + 2] = Math.round(246 * (1 - t) + 246 * t); // B
        rgba[idx + 3] = 255;
      } else {
        rgba[idx + 3] = 0;
      }
    }
  }
  return nativeImage.createFromBuffer(rgba, { width: size, height: size });
}

function getWorkArea() {
  return screen.getPrimaryDisplay().workArea;
}

function computeAnchoredRight(): boolean {
  const wa = getWorkArea();
  const s = store.getSettings();
  const cx = (anchorX >= 0 ? anchorX : wa.x + wa.width - s.characterSizePx - 24) + s.characterSizePx / 2;
  return cx >= wa.x + wa.width / 2;
}

function buildSnapshot(): DesktopStateSnapshot {
  return {
    settings: store.getSettings(),
    history: store.getHistory(),
    chat: store.getChat(),
    overlayVisible,
    dockAnchoredRight: computeAnchoredRight(),
  };
}

function broadcastState(): void {
  const snap = buildSnapshot();
  overlayWindow?.webContents.send("flowba:stateUpdated", snap);
  studioWindow?.webContents.send("flowba:stateUpdated", snap);
  refreshTrayMenu();
}

function getWindowDimensionsForMode(
  mode: "pill" | "dock" | "bubble" | "pill-talk",
  charSize: number
): { width: number; height: number } {
  switch (mode) {
    case "dock":
      return { width: 256, height: 310 };
    case "bubble":
    case "pill-talk":
      return { width: 368, height: 290 };
    default:
      return { width: charSize + 24, height: charSize + 24 };
  }
}

function applyOverlayBounds(): void {
  if (!overlayWindow || overlayWindow.isDestroyed()) return;
  const wa = getWorkArea();
  const s = store.getSettings();
  const charBox = s.characterSizePx + 24;
  if (anchorX < 0 || anchorY < 0) {
    anchorX = wa.x + wa.width - charBox - 20;
    anchorY = wa.y + Math.round(wa.height * 0.55);
  }
  anchorX = Math.max(wa.x, Math.min(wa.x + wa.width - charBox, anchorX));
  anchorY = Math.max(wa.y, Math.min(wa.y + wa.height - charBox, anchorY));

  const { width, height } = getWindowDimensionsForMode(overlayMode, s.characterSizePx);
  const onRight = computeAnchoredRight();

  let targetX = anchorX;
  let targetY = anchorY;

  if (overlayMode === "dock") {
    targetX = onRight ? anchorX + charBox - width : anchorX;
    targetY = anchorY + Math.round(charBox / 2) - Math.round(height / 2);
  } else if (overlayMode === "bubble" || overlayMode === "pill-talk") {
    targetX = onRight ? anchorX + charBox - width : anchorX;
    targetY = anchorY + charBox + 8;
    if (targetY + height > wa.y + wa.height) {
      targetY = anchorY - height - 8;
    }
  }

  targetX = Math.max(wa.x + 4, Math.min(wa.x + wa.width - width - 4, targetX));
  targetY = Math.max(wa.y + 4, Math.min(wa.y + wa.height - height - 4, targetY));

  overlayWindow.setBounds({ x: targetX, y: targetY, width, height }, false);
}

function snapAnchorToNearestEdge(): void {
  const wa = getWorkArea();
  const s = store.getSettings();
  const charBox = s.characterSizePx + 24;
  const centerX = anchorX + charBox / 2;
  anchorX = centerX >= wa.x + wa.width / 2
    ? wa.x + wa.width - charBox - 16
    : wa.x + 16;
  anchorY = Math.max(wa.y + 16, Math.min(wa.y + wa.height - charBox - 16, anchorY));
  applyOverlayBounds();
  broadcastState();
}

function createOverlayWindow(): void {
  if (overlayWindow && !overlayWindow.isDestroyed()) return;
  const s = store.getSettings();
  const dim = getWindowDimensionsForMode("pill", s.characterSizePx);
  overlayWindow = new BrowserWindow({
    width: dim.width,
    height: dim.height,
    transparent: true,
    frame: false,
    alwaysOnTop: true,
    resizable: false,
    skipTaskbar: true,
    hasShadow: false,
    focusable: false,
    webPreferences: {
      preload: path.join(__dirname, "preload.js"),
      contextIsolation: true,
      nodeIntegration: false,
    },
  });
  overlayWindow.setAlwaysOnTop(true, "screen-saver");
  overlayWindow.setVisibleOnAllWorkspaces(true, { visibleOnFullScreen: true });
  applyOverlayBounds();
  void overlayWindow.loadFile(path.join(__dirname, "../renderer/overlay.html"));
  overlayWindow.on("closed", () => {
    overlayWindow = null;
  });
}

function createStudioWindow(): void {
  if (studioWindow && !studioWindow.isDestroyed()) {
    if (studioWindow.isMinimized()) studioWindow.restore();
    studioWindow.show();
    studioWindow.focus();
    return;
  }

  studioWindow = new BrowserWindow({
    width: 980,
    height: 700,
    minWidth: 760,
    minHeight: 540,
    title: "Flowba AI Desktop",
    backgroundColor: "#090612",
    autoHideMenuBar: true,
    webPreferences: {
      preload: path.join(__dirname, "preload.js"),
      contextIsolation: true,
      nodeIntegration: false,
    },
  });

  studioWindow.webContents.setWindowOpenHandler(({ url }) => {
    if (/^https?:\/\//i.test(url)) {
      void shell.openExternal(url);
    }
    return { action: "deny" };
  });

  studioWindow.on("close", (e) => {
    if (!isQuitting && overlayVisible) {
      e.preventDefault();
      studioWindow?.hide();
    }
  });
  studioWindow.on("closed", () => {
    studioWindow = null;
  });

  void studioWindow.loadFile(path.join(__dirname, "../renderer/studio.html"));
}

function refreshTrayMenu(): void {
  if (!tray) return;
  const s = store.getSettings();
  const menu = Menu.buildFromTemplate([
    {
      label: overlayVisible ? "Hide Floating Companion" : "Show Floating Companion",
      click: () => {
        overlayVisible = !overlayVisible;
        if (overlayVisible) {
          createOverlayWindow();
          overlayWindow?.showInactive();
        } else {
          overlayWindow?.hide();
        }
        broadcastState();
      },
    },
    {
      label: s.paused ? "Resume Companion Mic" : "Pause Companion Mic",
      click: () => {
        store.saveSettings({ paused: !s.paused });
        broadcastState();
      },
    },
    {
      label: `Dictate (${s.globalShortcut})`,
      click: () => {
        if (!overlayVisible) {
          overlayVisible = true;
          createOverlayWindow();
          overlayWindow?.showInactive();
        }
        overlayWindow?.webContents.send("flowba:hotkeyTriggered");
      },
    },
    {
      label: "Talk 1-to-1",
      click: () => {
        if (!overlayVisible) {
          overlayVisible = true;
          createOverlayWindow();
          overlayWindow?.showInactive();
        }
        overlayWindow?.webContents.send("flowba:overlayCommand", "talk");
      },
    },
    { type: "separator" },
    {
      label: "Open Flowba Studio",
      click: () => createStudioWindow(),
    },
    {
      label: "Quit Flowba AI",
      click: () => {
        isQuitting = true;
        app.quit();
      },
    },
  ]);
  tray.setContextMenu(menu);
}

function registerHotkey(): void {
  globalShortcut.unregisterAll();
  const shortcut = store.getSettings().globalShortcut;
  if (!shortcut) return;
  try {
    globalShortcut.register(shortcut, () => {
      if (store.getSettings().paused) return;
      if (!overlayVisible) {
        overlayVisible = true;
        createOverlayWindow();
        overlayWindow?.showInactive();
      }
      overlayWindow?.webContents.send("flowba:hotkeyTriggered");
    });
  } catch {
    // Ignore invalid accelerator format cleanly
  }
}

function setupIpc(): void {
  ipcMain.handle("flowba:getState", () => buildSnapshot());

  ipcMain.handle("flowba:updateSettings", (_e, patch: Partial<DesktopSettings>) => {
    const prev = store.getSettings();
    const updated = store.saveSettings(patch);
    if (prev.backendUrl !== updated.backendUrl || prev.guestClientId !== updated.guestClientId) {
      apiClient = new BackendApiClient(updated.backendUrl, updated.guestClientId);
    }
    if (prev.globalShortcut !== updated.globalShortcut) {
      registerHotkey();
    }
    if (prev.characterSizePx !== updated.characterSizePx) {
      applyOverlayBounds();
    }
    broadcastState();
    return updated;
  });

  ipcMain.handle("flowba:checkHealth", () => apiClient.checkHealth());

  ipcMain.handle("flowba:transcribeWav", async (_e, wavBytes: number[], language?: string) => {
    try {
      const text = await apiClient.transcribeWav(Uint8Array.from(wavBytes), language);
      return { ok: true, text };
    } catch (err) {
      return { ok: false, error: err instanceof Error ? err.message : "Transcription failed." };
    }
  });

  ipcMain.handle(
    "flowba:polishText",
    async (_e, text: string, mode?: "polish" | "grammar" | "formal" | "casual" | "shorter") => {
      try {
        const polished = await apiClient.polishText(text, mode ?? "polish");
        return { ok: true, text: polished };
      } catch (err) {
        return { ok: false, error: err instanceof Error ? err.message : "AI polish failed." };
      }
    }
  );

  ipcMain.handle("flowba:typeText", (_e, text: string, pasteNow?: boolean) => {
    const autoPaste = pasteNow ?? store.getSettings().autoTypeIntoFocusedApp;
    return typeIntoFocusedDesktopApp(text, autoPaste);
  });

  ipcMain.handle("flowba:runCommand", async (_e, utterance: string) => {
    const cmd = parseDesktopCommand(utterance);
    if (!cmd) {
      return {
        handled: false,
        success: false,
        summary: utterance,
        detail: "Try 'Open Instagram', 'Open WhatsApp', 'Open Calculator', or 'Open Wi-Fi settings'.",
      };
    }
    return executeDesktopCommand(cmd);
  });

  ipcMain.handle("flowba:sendTalkTurn", async (_e, userText: string) => {
    const cleanPrompt = userText.trim();
    if (!cleanPrompt) {
      return { ok: false, error: "Spoken message is empty." };
    }

    const cmd = parseDesktopCommand(cleanPrompt);
    if (cmd) {
      const cmdRes = await executeDesktopCommand(cmd);
      store.appendChat("user", cleanPrompt);
      store.appendChat("assistant", cmdRes.detail);
      store.addHistory({
        rawText: cleanPrompt,
        finalText: cmdRes.detail,
        language: store.getSettings().speechLanguage,
        mode: "command",
        typedIntoApp: false,
      });
      broadcastState();
      return { ok: cmdRes.success, reply: cmdRes.detail, commandResult: cmdRes };
    }

    store.appendChat("user", cleanPrompt);
    broadcastState();
    try {
      const reply = await apiClient.streamChat(
        store.getChat(),
        true,
        (delta) => {
          overlayWindow?.webContents.send("flowba:talkDelta", delta);
          studioWindow?.webContents.send("flowba:talkDelta", delta);
        }
      );
      store.appendChat("assistant", reply);
      broadcastState();
      return { ok: true, reply };
    } catch (err) {
      const msg = err instanceof Error ? err.message : "AI reply failed.";
      return { ok: false, error: msg };
    }
  });

  ipcMain.handle(
    "flowba:recordHistory",
    (_e, entry: Omit<DictationHistoryItem, "id" | "createdAt">) => {
      store.addHistory(entry);
      broadcastState();
      return store.getHistory();
    }
  );

  ipcMain.handle("flowba:clearHistory", () => {
    store.clearHistory();
    broadcastState();
  });

  ipcMain.handle("flowba:clearChat", () => {
    store.clearChat();
    broadcastState();
  });

  ipcMain.handle(
    "flowba:setOverlayExpanded",
    (_e, mode: "pill" | "dock" | "bubble" | "pill-talk") => {
      overlayMode = mode;
      applyOverlayBounds();
      const anchoredRight = computeAnchoredRight();
      broadcastState();
      return { anchoredRight };
    }
  );

  ipcMain.on("flowba:moveOverlayBy", (_e, dx: number, dy: number) => {
    anchorX += dx;
    anchorY += dy;
    applyOverlayBounds();
  });

  ipcMain.on("flowba:snapOverlayEdge", () => {
    snapAnchorToNearestEdge();
  });

  ipcMain.handle("flowba:toggleOverlayVisibility", (_e, visible?: boolean) => {
    overlayVisible = visible ?? !overlayVisible;
    if (overlayVisible) {
      createOverlayWindow();
      overlayWindow?.showInactive();
    } else {
      overlayWindow?.hide();
    }
    broadcastState();
    return overlayVisible;
  });

  ipcMain.handle("flowba:openStudio", () => {
    createStudioWindow();
  });

  ipcMain.on("flowba:notifyCharacterState", (_e, state: CharacterState) => {
    activeCharState = state;
    if (tray) {
      tray.setToolTip(`Flowba AI (${activeCharState})`);
    }
  });
}

app.whenReady().then(() => {
  store = new DesktopStore();
  const s = store.getSettings();
  apiClient = new BackendApiClient(s.backendUrl, s.guestClientId);

  setupIpc();
  createOverlayWindow();
  createStudioWindow();

  tray = new Tray(buildTrayIcon());
  tray.setToolTip("Flowba AI Desktop");
  tray.on("double-click", () => createStudioWindow());
  refreshTrayMenu();
  registerHotkey();
});

app.on("will-quit", () => {
  globalShortcut.unregisterAll();
});

app.on("window-all-closed", () => {
  if (!overlayVisible || isQuitting) {
    app.quit();
  }
});
