import { drawCompanion } from "./characterCanvas";
import { cleanText, formatForSpeech } from "../shared/textPolish";
import {
  CHARACTERS,
  SKINS,
  SPEECH_LANGUAGES,
  type CharacterActivity,
  type CharacterState,
  type DesktopStateSnapshot,
} from "../shared/types";
import {
  downsampleMonoPcm,
  encodeWav16kMono,
  isWavClipLongEnough,
  TARGET_SAMPLE_RATE,
} from "../shared/wavEncoder";

const bridge = window.flowbaDesktop;

const healthBadge = document.getElementById("health-badge") as HTMLSpanElement;
const navBtns = Array.from(document.querySelectorAll<HTMLButtonElement>(".nav-btn"));
const panels = Array.from(document.querySelectorAll<HTMLElement>(".tab-panel"));

const previewCanvas = document.getElementById("preview-canvas") as HTMLCanvasElement;
const heroTitle = document.getElementById("hero-title") as HTMLHeadingElement;
const heroDesc = document.getElementById("hero-desc") as HTMLDivElement;
const toggleOverlayBtn = document.getElementById("toggle-overlay-btn") as HTMLButtonElement;
const activityChips = Array.from(document.querySelectorAll<HTMLButtonElement>("#activity-chips .chip"));
const charGrid = document.getElementById("char-grid") as HTMLDivElement;
const skinSwatches = document.getElementById("skin-swatches") as HTMLDivElement;

const cmdInput = document.getElementById("cmd-input") as HTMLInputElement;
const runCmdBtn = document.getElementById("run-cmd-btn") as HTMLButtonElement;
const cmdStatus = document.getElementById("cmd-status") as HTMLDivElement;

const chatBox = document.getElementById("chat-box") as HTMLDivElement;
const chatInput = document.getElementById("chat-input") as HTMLInputElement;
const chatSendBtn = document.getElementById("chat-send-btn") as HTMLButtonElement;
const studioMicBtn = document.getElementById("studio-mic-btn") as HTMLButtonElement;
const clearChatBtn = document.getElementById("clear-chat-btn") as HTMLButtonElement;
const studioStopTtsBtn = document.getElementById("studio-stop-tts-btn") as HTMLButtonElement;
const talkStatus = document.getElementById("talk-status") as HTMLDivElement;

const historyList = document.getElementById("history-list") as HTMLDivElement;
const exportHistoryBtn = document.getElementById("export-history-btn") as HTMLButtonElement;
const clearHistoryBtn = document.getElementById("clear-history-btn") as HTMLButtonElement;

const sizeSlider = document.getElementById("size-slider") as HTMLInputElement;
const sizeValLabel = document.getElementById("size-val-label") as HTMLDivElement;
const roamToggle = document.getElementById("roam-toggle") as HTMLInputElement;
const autotypeToggle = document.getElementById("autotype-toggle") as HTMLInputElement;
const polishToggle = document.getElementById("polish-toggle") as HTMLInputElement;
const ttsToggle = document.getElementById("tts-toggle") as HTMLInputElement;
const langSelect = document.getElementById("lang-select") as HTMLSelectElement;
const shortcutInput = document.getElementById("shortcut-input") as HTMLInputElement;
const backendInput = document.getElementById("backend-input") as HTMLInputElement;

let snap: DesktopStateSnapshot | null = null;
let previewActivity: CharacterActivity = "auto";
let previewState: CharacterState = "idle";
let streamingBubble: HTMLDivElement | null = null;

// Nav Tabs
navBtns.forEach((btn) => {
  btn.addEventListener("click", () => {
    const target = btn.dataset.tab;
    navBtns.forEach((b) => b.classList.toggle("active", b === btn));
    panels.forEach((p) => p.classList.toggle("active", p.id === `tab-${target}`));
  });
});

// Preview activity chips
activityChips.forEach((chip) => {
  chip.addEventListener("click", () => {
    activityChips.forEach((c) => c.classList.toggle("active", c === chip));
    previewActivity = (chip.dataset.act as CharacterActivity) ?? "auto";
    previewState = (chip.dataset.st as CharacterState) ?? "idle";
  });
});

function speakStudioReply(text: string) {
  if (!("speechSynthesis" in window) || !snap?.settings.voiceRepliesEnabled) return;
  const clean = formatForSpeech(text);
  if (!clean) return;
  window.speechSynthesis.cancel();
  const utter = new SpeechSynthesisUtterance(clean);
  utter.rate = snap.settings.ttsSpeed || 1.0;
  utter.lang = snap.settings.speechLanguage === "auto" ? "en-IN" : snap.settings.speechLanguage;
  utter.onstart = () => {
    studioStopTtsBtn.style.display = "inline-block";
  };
  utter.onend = () => {
    studioStopTtsBtn.style.display = "none";
  };
  window.speechSynthesis.speak(utter);
}

studioStopTtsBtn.addEventListener("click", () => {
  if ("speechSynthesis" in window) window.speechSynthesis.cancel();
  studioStopTtsBtn.style.display = "none";
});

function renderAll() {
  if (!snap) return;
  const s = snap.settings;
  const char = CHARACTERS.find((c) => c.id === s.selectedCharacterId) ?? CHARACTERS[0]!;
  heroTitle.textContent = char.name;
  heroDesc.textContent = char.description;
  toggleOverlayBtn.textContent = snap.overlayVisible ? "Hide Companion" : "Show Companion";

  // Characters grid
  charGrid.innerHTML = "";
  CHARACTERS.forEach((entry) => {
    const tile = document.createElement("div");
    tile.className = `char-tile${entry.id === s.selectedCharacterId ? " active" : ""}`;
    const c = document.createElement("canvas");
    c.width = 56;
    c.height = 56;
    const ctx = c.getContext("2d");
    if (ctx) {
      drawCompanion(ctx, 56, 56, {
        archetype: entry.archetype,
        skin: SKINS[entry.id === s.selectedCharacterId ? s.skin : entry.defaultSkinIndex] ?? SKINS[0]!,
        state: "idle",
        activity: "stand",
        level: 0,
        walking: false,
        timeMs: 1200,
      });
    }
    const lbl = document.createElement("span");
    lbl.textContent = entry.name;
    tile.appendChild(c);
    tile.appendChild(lbl);
    tile.addEventListener("click", () => {
      void bridge.updateSettings({ selectedCharacterId: entry.id, skin: entry.defaultSkinIndex });
    });
    charGrid.appendChild(tile);
  });

  // Skins
  skinSwatches.innerHTML = "";
  SKINS.forEach((sk, idx) => {
    const dot = document.createElement("button");
    dot.className = `swatch${idx === s.skin ? " active" : ""}`;
    dot.style.background = `linear-gradient(135deg, ${sk.primary}, ${sk.secondary})`;
    dot.title = sk.name;
    dot.addEventListener("click", () => void bridge.updateSettings({ skin: idx }));
    skinSwatches.appendChild(dot);
  });

  // Chat
  chatBox.innerHTML = "";
  streamingBubble = null;
  if (snap.chat.length === 0) {
    const empty = document.createElement("div");
    empty.className = "muted";
    empty.textContent = "Say or type anything below to talk 1-to-1 with Flowba, or type 'Open Instagram'.";
    chatBox.appendChild(empty);
  } else {
    snap.chat.forEach((turn) => {
      const div = document.createElement("div");
      div.className = `msg ${turn.role}`;
      div.textContent = turn.content;
      if (turn.role === "assistant") {
        const actions = document.createElement("div");
        actions.className = "row";
        actions.style.marginTop = "6px";
        const typeBtn = document.createElement("button");
        typeBtn.className = "chip";
        typeBtn.textContent = "Type / Copy";
        typeBtn.onclick = () => void bridge.typeText(turn.content, true);
        actions.appendChild(typeBtn);
        div.appendChild(actions);
      }
      chatBox.appendChild(div);
    });
  }
  chatBox.scrollTop = chatBox.scrollHeight;

  // History
  historyList.innerHTML = "";
  if (snap.history.length === 0) {
    historyList.innerHTML = '<div class="muted">No local dictations yet.</div>';
  } else {
    snap.history.forEach((h) => {
      const card = document.createElement("div");
      card.className = "history-item";
      const meta = document.createElement("div");
      meta.className = "between muted";
      meta.innerHTML = `<span>[${h.mode.toUpperCase()}] ${new Date(h.createdAt).toLocaleTimeString()}</span>`;
      const copyBtn = document.createElement("button");
      copyBtn.className = "chip";
      copyBtn.textContent = "Copy";
      copyBtn.onclick = () => void navigator.clipboard.writeText(h.finalText);
      meta.appendChild(copyBtn);
      const body = document.createElement("div");
      body.textContent = h.finalText;
      card.appendChild(meta);
      card.appendChild(body);
      historyList.appendChild(card);
    });
  }

  // Settings
  sizeSlider.value = String(s.characterSizePx);
  sizeValLabel.textContent = `${s.characterSizePx} px`;
  roamToggle.checked = s.roamingEnabled;
  autotypeToggle.checked = s.autoTypeIntoFocusedApp;
  polishToggle.checked = s.aiPolishEnabled;
  ttsToggle.checked = s.voiceRepliesEnabled;
  shortcutInput.value = s.globalShortcut;
  backendInput.value = s.backendUrl;

  if (langSelect.options.length === 0) {
    SPEECH_LANGUAGES.forEach((l) => {
      const opt = document.createElement("option");
      opt.value = l.tag;
      opt.textContent = l.label;
      langSelect.appendChild(opt);
    });
  }
  langSelect.value = s.speechLanguage;
}

toggleOverlayBtn.addEventListener("click", () => {
  void bridge.toggleOverlayVisibility();
});

async function runCommandInput() {
  const txt = cmdInput.value.trim();
  if (!txt) return;
  const res = await bridge.runCommand(txt);
  cmdStatus.textContent = res.detail;
}
runCmdBtn.addEventListener("click", () => void runCommandInput());
cmdInput.addEventListener("keydown", (e) => {
  if (e.key === "Enter") void runCommandInput();
});

async function sendChatPrompt(promptText?: string) {
  const txt = (promptText ?? chatInput.value).trim();
  if (!txt) return;
  if (!promptText) chatInput.value = "";
  talkStatus.textContent = "Flowba is thinking…";
  const res = await bridge.sendTalkTurn(txt);
  talkStatus.textContent = res.ok ? "" : (res.error ?? "Failed");
  if (res.ok && res.reply) speakStudioReply(res.reply);
}
chatSendBtn.addEventListener("click", () => void sendChatPrompt());
chatInput.addEventListener("keydown", (e) => {
  if (e.key === "Enter") void sendChatPrompt();
});
clearChatBtn.addEventListener("click", () => void bridge.clearChat());

// Studio direct mic recording for 1-to-1 talk
let recStream: MediaStream | null = null;
let recCtx: AudioContext | null = null;
let recProc: ScriptProcessorNode | null = null;
let recChunks: Float32Array[] = [];
let recOn = false;

studioMicBtn.addEventListener("click", async () => {
  if (recOn) {
    recOn = false;
    studioMicBtn.textContent = "🎙️ Speak";
    const sr = recCtx?.sampleRate ?? 48000;
    try { recProc?.disconnect(); } catch { /* ignore */ }
    try { await recCtx?.close(); } catch { /* ignore */ }
    recStream?.getTracks().forEach((t) => t.stop());
    const len = recChunks.reduce((a, b) => a + b.length, 0);
    const merged = new Float32Array(len);
    let o = 0;
    for (const c of recChunks) { merged.set(c, o); o += c.length; }
    recChunks = [];
    const pcm16 = downsampleMonoPcm(merged, sr, TARGET_SAMPLE_RATE);
    if (!isWavClipLongEnough(pcm16.length, TARGET_SAMPLE_RATE)) {
      talkStatus.textContent = "Hold/speak for at least 0.5 seconds.";
      return;
    }
    talkStatus.textContent = "Transcribing with Groq Whisper…";
    const stt = await bridge.transcribeWav(
      Array.from(encodeWav16kMono(pcm16, TARGET_SAMPLE_RATE)),
      snap?.settings.speechLanguage
    );
    if (!stt.ok || !stt.text) {
      talkStatus.textContent = stt.error ?? "Speech not recognized.";
      return;
    }
    await sendChatPrompt(cleanText(stt.text));
    return;
  }

  try {
    recStream = await navigator.mediaDevices.getUserMedia({ audio: { channelCount: 1 } });
    recCtx = new AudioContext();
    const src = recCtx.createMediaStreamSource(recStream);
    recProc = recCtx.createScriptProcessor(4096, 1, 1);
    recChunks = [];
    recOn = true;
    studioMicBtn.textContent = "⏹️ Send";
    talkStatus.textContent = "Listening… click Send when done speaking";
    recProc.onaudioprocess = (ev) => {
      if (!recOn) return;
      const copy = new Float32Array(ev.inputBuffer.getChannelData(0).length);
      copy.set(ev.inputBuffer.getChannelData(0));
      recChunks.push(copy);
    };
    src.connect(recProc);
    recProc.connect(recCtx.destination);
  } catch (err) {
    talkStatus.textContent = err instanceof Error ? err.message : "Microphone permission denied.";
  }
});

exportHistoryBtn.addEventListener("click", () => {
  if (!snap) return;
  void navigator.clipboard.writeText(JSON.stringify(snap.history, null, 2));
});
clearHistoryBtn.addEventListener("click", () => void bridge.clearHistory());

sizeSlider.addEventListener("change", () => {
  void bridge.updateSettings({ characterSizePx: Number(sizeSlider.value) });
});
roamToggle.addEventListener("change", () => {
  void bridge.updateSettings({ roamingEnabled: roamToggle.checked });
});
autotypeToggle.addEventListener("change", () => {
  void bridge.updateSettings({ autoTypeIntoFocusedApp: autotypeToggle.checked });
});
polishToggle.addEventListener("change", () => {
  void bridge.updateSettings({ aiPolishEnabled: polishToggle.checked });
});
ttsToggle.addEventListener("change", () => {
  void bridge.updateSettings({ voiceRepliesEnabled: ttsToggle.checked });
});
langSelect.addEventListener("change", () => {
  void bridge.updateSettings({ speechLanguage: langSelect.value });
});
shortcutInput.addEventListener("change", () => {
  void bridge.updateSettings({ globalShortcut: shortcutInput.value.trim() });
});
backendInput.addEventListener("change", () => {
  void bridge.updateSettings({ backendUrl: backendInput.value.trim() });
});

function animatePreview(now: number) {
  if (snap) {
    const s = snap.settings;
    const entry = CHARACTERS.find((c) => c.id === s.selectedCharacterId) ?? CHARACTERS[0]!;
    const skin = SKINS[s.skin] ?? SKINS[0]!;
    const ctx = previewCanvas.getContext("2d");
    if (ctx) {
      drawCompanion(ctx, previewCanvas.width, previewCanvas.height, {
        archetype: entry.archetype,
        skin,
        state: previewState,
        activity: previewActivity,
        level: previewState === "listening" || previewState === "speaking" ? 0.72 : 0,
        walking: previewActivity === "run",
        timeMs: now,
      });
    }
  }
  requestAnimationFrame(animatePreview);
}

bridge.onStateUpdated((next) => {
  snap = next;
  renderAll();
});

bridge.onTalkDelta((delta) => {
  if (!streamingBubble) {
    streamingBubble = document.createElement("div");
    streamingBubble.className = "msg assistant";
    chatBox.appendChild(streamingBubble);
  }
  streamingBubble.textContent = delta;
  chatBox.scrollTop = chatBox.scrollHeight;
});

async function init() {
  snap = await bridge.getState();
  renderAll();
  requestAnimationFrame(animatePreview);
  const health = await bridge.checkHealth();
  if (health.ok && health.sttReady) {
    healthBadge.textContent = `Cloud Ready (${health.provider ?? "groq"})`;
    healthBadge.classList.remove("warn");
  } else if (health.ok) {
    healthBadge.textContent = "AI Connected (STT limited)";
    healthBadge.classList.add("warn");
  } else {
    healthBadge.textContent = "Offline Mode";
    healthBadge.classList.add("warn");
  }
}
void init();
