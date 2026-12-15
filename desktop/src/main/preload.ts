import { contextBridge, ipcRenderer } from "electron";
import type {
  CharacterState,
  CommandResult,
  DesktopSettings,
  DesktopStateSnapshot,
  DictationHistoryItem,
} from "../shared/types";

export interface FlowbaDesktopBridge {
  getState: () => Promise<DesktopStateSnapshot>;
  updateSettings: (patch: Partial<DesktopSettings>) => Promise<DesktopSettings>;
  transcribeWav: (wavBytes: number[], language?: string) => Promise<{ ok: boolean; text?: string; error?: string }>;
  polishText: (text: string, mode?: "polish" | "grammar" | "formal" | "casual" | "shorter") => Promise<{ ok: boolean; text?: string; error?: string }>;
  typeText: (text: string, pasteNow?: boolean) => Promise<{ typed: boolean; method: string; detail: string }>;
  runCommand: (utterance: string) => Promise<CommandResult>;
  sendTalkTurn: (userText: string) => Promise<{ ok: boolean; reply?: string; error?: string; commandResult?: CommandResult }>;
  recordHistory: (entry: Omit<DictationHistoryItem, "id" | "createdAt">) => Promise<DictationHistoryItem[]>;
  clearHistory: () => Promise<void>;
  clearChat: () => Promise<void>;
  checkHealth: () => Promise<{ ok: boolean; provider?: string; sttReady?: boolean }>;
  setOverlayExpanded: (mode: "pill" | "dock" | "bubble" | "pill-talk") => Promise<{ anchoredRight: boolean }>;
  moveOverlayBy: (dx: number, dy: number) => void;
  snapOverlayEdge: () => void;
  toggleOverlayVisibility: (visible?: boolean) => Promise<boolean>;
  openStudio: () => Promise<void>;
  notifyCharacterState: (state: CharacterState) => void;
  onStateUpdated: (cb: (snapshot: DesktopStateSnapshot) => void) => () => void;
  onTalkDelta: (cb: (deltaText: string) => void) => () => void;
  onHotkeyTriggered: (cb: () => void) => () => void;
  onOverlayMenuCommand: (cb: (action: string) => void) => () => void;
}

const bridge: FlowbaDesktopBridge = {
  getState: () => ipcRenderer.invoke("flowba:getState"),
  updateSettings: (patch) => ipcRenderer.invoke("flowba:updateSettings", patch),
  transcribeWav: (wavBytes, language) => ipcRenderer.invoke("flowba:transcribeWav", wavBytes, language),
  polishText: (text, mode) => ipcRenderer.invoke("flowba:polishText", text, mode),
  typeText: (text, pasteNow) => ipcRenderer.invoke("flowba:typeText", text, pasteNow),
  runCommand: (utterance) => ipcRenderer.invoke("flowba:runCommand", utterance),
  sendTalkTurn: (userText) => ipcRenderer.invoke("flowba:sendTalkTurn", userText),
  recordHistory: (entry) => ipcRenderer.invoke("flowba:recordHistory", entry),
  clearHistory: () => ipcRenderer.invoke("flowba:clearHistory"),
  clearChat: () => ipcRenderer.invoke("flowba:clearChat"),
  checkHealth: () => ipcRenderer.invoke("flowba:checkHealth"),
  setOverlayExpanded: (mode) => ipcRenderer.invoke("flowba:setOverlayExpanded", mode),
  moveOverlayBy: (dx, dy) => ipcRenderer.send("flowba:moveOverlayBy", dx, dy),
  snapOverlayEdge: () => ipcRenderer.send("flowba:snapOverlayEdge"),
  toggleOverlayVisibility: (visible) => ipcRenderer.invoke("flowba:toggleOverlayVisibility", visible),
  openStudio: () => ipcRenderer.invoke("flowba:openStudio"),
  notifyCharacterState: (state) => ipcRenderer.send("flowba:notifyCharacterState", state),
  onStateUpdated: (cb) => {
    const handler = (_e: Electron.IpcRendererEvent, snapshot: DesktopStateSnapshot) => cb(snapshot);
    ipcRenderer.on("flowba:stateUpdated", handler);
    return () => ipcRenderer.removeListener("flowba:stateUpdated", handler);
  },
  onTalkDelta: (cb) => {
    const handler = (_e: Electron.IpcRendererEvent, text: string) => cb(text);
    ipcRenderer.on("flowba:talkDelta", handler);
    return () => ipcRenderer.removeListener("flowba:talkDelta", handler);
  },
  onHotkeyTriggered: (cb) => {
    const handler = () => cb();
    ipcRenderer.on("flowba:hotkeyTriggered", handler);
    return () => ipcRenderer.removeListener("flowba:hotkeyTriggered", handler);
  },
  onOverlayMenuCommand: (cb) => {
    const handler = (_e: Electron.IpcRendererEvent, action: string) => cb(action);
    ipcRenderer.on("flowba:overlayCommand", handler);
    return () => ipcRenderer.removeListener("flowba:overlayCommand", handler);
  },
};

contextBridge.exposeInMainWorld("flowbaDesktop", bridge);
