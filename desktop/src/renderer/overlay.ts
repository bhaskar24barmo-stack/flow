import { drawCompanion } from "./characterCanvas";
import { cleanText, formatForSpeech, whisperFlowFormat } from "../shared/textPolish";
import {
  CHARACTERS,
  SKINS,
  type CharacterActivity,
  type CharacterState,
  type DesktopStateSnapshot,
} from "../shared/types";
import {
  computeNormalizedRms,
  downsampleMonoPcm,
  encodeWav16kMono,
  isWavClipLongEnough,
  TARGET_SAMPLE_RATE,
} from "../shared/wavEncoder";

const bridge = window.flowbaDesktop;

const pillWrap = document.getElementById("pill-wrap") as HTMLDivElement;
const charCanvas = document.getElementById("char-canvas") as HTMLCanvasElement;
const dockWrap = document.getElementById("dock-wrap") as HTMLDivElement;
const dockSvg = document.getElementById("dock-svg") as unknown as SVGSVGElement;
const dockNodes = document.getElementById("dock-nodes") as HTMLDivElement;
const dockHub = document.getElementById("dock-hub") as HTMLDivElement;
const hubCanvas = document.getElementById("hub-canvas") as HTMLCanvasElement;

const bubbleWrap = document.getElementById("bubble-wrap") as HTMLDivElement;
const bTitle = document.getElementById("b-title") as HTMLSpanElement;
const bPrompt = document.getElementById("b-prompt") as HTMLDivElement;
const bBody = document.getElementById("b-body") as HTMLDivElement;
const bStatus = document.getElementById("b-status") as HTMLDivElement;
const bCloseBtn = document.getElementById("b-close-btn") as HTMLButtonElement;
const bSpeakBtn = document.getElementById("b-speak-btn") as HTMLButtonElement;
const bStopTtsBtn = document.getElementById("b-stop-tts-btn") as HTMLButtonElement;
const bTypeBtn = document.getElementById("b-type-btn") as HTMLButtonElement;

let stateSnap: DesktopStateSnapshot | null = null;
let charState: CharacterState = "idle";
let currentActivity: CharacterActivity = "auto";
let audioLevel = 0;
let walking = false;
let mode: "pill" | "dock" | "bubble" = "pill";
let spinOffsetDeg = 0;
let currentActionMode: "dictate" | "talk" | "control" | "polish" = "dictate";

// Recording internals
let mediaStream: MediaStream | null = null;
let audioCtx: AudioContext | null = null;
let scriptProc: ScriptProcessorNode | null = null;
let micActive = false;
let pcmChunks: Float32Array[] = [];
let speechHeardInTurn = false;
let lastVoiceMs = 0;
let startedAtMs = 0;
let silenceTimer: number | null = null;

function setCharacterState(next: CharacterState) {
  charState = next;
  bridge.notifyCharacterState(next);
}

function getSelectedCharacter() {
  const id = stateSnap?.settings.selectedCharacterId ?? "kai_boy";
  return CHARACTERS.find((c) => c.id === id) ?? CHARACTERS[0]!;
}

function getSelectedSkin() {
  const idx = stateSnap?.settings.skin ?? 0;
  return SKINS[idx] ?? SKINS[0]!;
}

function stopVoicePlayback() {
  if ("speechSynthesis" in window) {
    window.speechSynthesis.cancel();
  }
  bStopTtsBtn.style.display = "none";
  if (charState === "speaking") setCharacterState("idle");
}

function speakTextAloud(text: string) {
  if (!("speechSynthesis" in window) || !stateSnap?.settings.voiceRepliesEnabled) return;
  const clean = formatForSpeech(text);
  if (!clean) return;
  window.speechSynthesis.cancel();
  const utter = new SpeechSynthesisUtterance(clean);
  utter.rate = stateSnap.settings.ttsSpeed || 1.0;
  utter.lang = stateSnap.settings.speechLanguage === "auto" ? "en-IN" : stateSnap.settings.speechLanguage;
  utter.onstart = () => {
    setCharacterState("speaking");
    bStopTtsBtn.style.display = "inline-block";
  };
  utter.onend = () => {
    bStopTtsBtn.style.display = "none";
    if (charState === "speaking") setCharacterState("idle");
  };
  utter.onerror = () => {
    bStopTtsBtn.style.display = "none";
    if (charState === "speaking") setCharacterState("idle");
  };
  window.speechSynthesis.speak(utter);
}

async function setUiMode(nextMode: "pill" | "dock" | "bubble") {
  mode = nextMode;
  pillWrap.style.display = nextMode === "pill" ? "flex" : "none";
  dockWrap.style.display = nextMode === "dock" ? "block" : "none";
  bubbleWrap.style.display = nextMode === "bubble" ? "flex" : "none";
  const res = await bridge.setOverlayExpanded(nextMode);
  if (stateSnap) stateSnap.dockAnchoredRight = res.anchoredRight;
  if (nextMode === "dock") renderHalfCircleDock();
}

function renderHalfCircleDock() {
  const s = stateSnap?.settings;
  const anchoredRight = stateSnap?.dockAnchoredRight ?? true;
  const skin = getSelectedSkin();

  const width = 256;
  const height = 310;
  const hubSize = 74;
  const hubX = anchoredRight ? width - hubSize / 2 - 8 : hubSize / 2 + 8;
  const hubY = height / 2;
  const arcRadius = 112;
  const backdropRadius = 154;

  dockHub.style.left = `${Math.round(hubX - hubSize / 2)}px`;
  dockHub.style.top = `${Math.round(hubY - hubSize / 2)}px`;

  // Draw glowing semi-circle SVG track
  const sweepStart = anchoredRight ? 90 : -90;
  const startRad = (sweepStart * Math.PI) / 180;
  const endRad = ((sweepStart + 180) * Math.PI) / 180;
  const x1 = hubX + backdropRadius * Math.cos(startRad);
  const y1 = hubY + backdropRadius * Math.sin(startRad);
  const x2 = hubX + backdropRadius * Math.cos(endRad);
  const y2 = hubY + backdropRadius * Math.sin(endRad);

  const innerX1 = hubX + arcRadius * Math.cos(((sweepStart + 10) * Math.PI) / 180);
  const innerY1 = hubY + arcRadius * Math.sin(((sweepStart + 10) * Math.PI) / 180);
  const innerX2 = hubX + arcRadius * Math.cos(((sweepStart + 170) * Math.PI) / 180);
  const innerY2 = hubY + arcRadius * Math.sin(((sweepStart + 170) * Math.PI) / 180);

  dockSvg.innerHTML = `
    <defs>
      <radialGradient id="halfBg" cx="${hubX / width}" cy="0.5" r="0.85">
        <stop offset="0%" stop-color="rgba(26,16,48,0.94)"/>
        <stop offset="100%" stop-color="rgba(10,6,22,0.84)"/>
      </radialGradient>
    </defs>
    <path d="M ${hubX} ${hubY} L ${x1} ${y1} A ${backdropRadius} ${backdropRadius} 0 0 1 ${x2} ${y2} Z"
      fill="url(#halfBg)" stroke="${skin.primary}" stroke-width="2" stroke-opacity="0.85"/>
    <path d="M ${innerX1} ${innerY1} A ${arcRadius} ${arcRadius} 0 0 1 ${innerX2} ${innerY2}"
      fill="none" stroke="rgba(255,255,255,0.22)" stroke-width="1"/>
  `;

  const tools = [
    { id: "talk", label: "Talk", emoji: "💬", highlight: true, onClick: () => startFlow("talk", true) },
    { id: "dictate", label: "Dictate", emoji: "🎙️", highlight: true, onClick: () => startFlow("dictate", true) },
    { id: "control", label: "Control", emoji: "⚡", highlight: false, onClick: () => startFlow("control", true) },
    { id: "polish", label: s?.aiPolishEnabled ? "AI On" : "AI Off", emoji: "✨", highlight: false, onClick: async () => {
      if (s) await bridge.updateSettings({ aiPolishEnabled: !s.aiPolishEnabled });
      renderHalfCircleDock();
    }},
    { id: "voice", label: s?.voiceRepliesEnabled ? "Voice" : "Muted", emoji: "🔊", highlight: false, onClick: async () => {
      if (s) await bridge.updateSettings({ voiceRepliesEnabled: !s.voiceRepliesEnabled });
      renderHalfCircleDock();
    }},
    { id: "studio", label: "Studio", emoji: "⚙️", highlight: false, onClick: () => { void setUiMode("pill"); void bridge.openStudio(); } },
    { id: "hide", label: "Hide", emoji: "🙈", highlight: false, onClick: () => { void setUiMode("pill"); void bridge.toggleOverlayVisibility(false); } },
  ];

  const stepDeg = 40;
  const totalSpan = tools.length * stepDeg;
  const midArcDeg = anchoredRight ? 180 : 0;

  dockNodes.innerHTML = "";
  tools.forEach((tool, idx) => {
    const centeredIdx = idx - 2;
    let rel = (centeredIdx * stepDeg + spinOffsetDeg) % totalSpan;
    if (rel > totalSpan / 2) rel -= totalSpan;
    if (rel < -totalSpan / 2) rel += totalSpan;

    if (Math.abs(rel) > 84) return;
    const vis = Math.max(0, Math.min(1, 1 - Math.max(0, Math.abs(rel) - 66) / 18));
    const worldRad = ((midArcDeg + rel) * Math.PI) / 180;
    const nx = hubX + arcRadius * Math.cos(worldRad) - 25;
    const ny = hubY + arcRadius * Math.sin(worldRad) - 25;

    const btn = document.createElement("button");
    btn.className = `dock-node${tool.highlight ? " highlight" : ""}`;
    btn.style.left = `${Math.round(nx)}px`;
    btn.style.top = `${Math.round(ny)}px`;
    btn.style.opacity = vis.toFixed(2);
    btn.innerHTML = `<span class="emoji">${tool.emoji}</span><span>${tool.label}</span>`;
    btn.addEventListener("click", (e) => {
      e.stopPropagation();
      tool.onClick();
    });
    dockNodes.appendChild(btn);
  });
}

// Mouse wheel / drag spinning on the half-circle dock
dockWrap.addEventListener("wheel", (e) => {
  e.preventDefault();
  spinOffsetDeg += e.deltaY > 0 ? 22 : -22;
  renderHalfCircleDock();
}, { passive: false });

let dockDragActive = false;
let dockDragStartY = 0;
dockWrap.addEventListener("pointerdown", (e) => {
  if ((e.target as HTMLElement).closest(".dock-node, #dock-hub")) return;
  dockDragActive = true;
  dockDragStartY = e.clientY;
});
window.addEventListener("pointermove", (e) => {
  if (!dockDragActive) return;
  const dy = e.clientY - dockDragStartY;
  dockDragStartY = e.clientY;
  spinOffsetDeg += (stateSnap?.dockAnchoredRight ? -dy : dy) * 0.7;
  renderHalfCircleDock();
});
window.addEventListener("pointerup", () => {
  dockDragActive = false;
});
dockHub.addEventListener("click", () => {
  void setUiMode("pill");
});

// Character Pill Drag & Hold-to-Talk gestures
let pointerDown = false;
let dragging = false;
let holdTimer: number | null = null;
let downClientX = 0;
let downClientY = 0;
let prevScreenX = 0;
let prevScreenY = 0;
let holdingToTalk = false;

pillWrap.addEventListener("pointerdown", (e) => {
  if (e.button !== 0) return;
  pointerDown = true;
  dragging = false;
  holdingToTalk = false;
  downClientX = e.clientX;
  downClientY = e.clientY;
  prevScreenX = e.screenX;
  prevScreenY = e.screenY;

  if (charState === "speaking") {
    stopVoicePlayback();
    pointerDown = false;
    return;
  }

  holdTimer = window.setTimeout(() => {
    if (pointerDown && !dragging) {
      holdingToTalk = true;
      void startFlow("dictate", false);
    }
  }, 220);
});

window.addEventListener("pointermove", (e) => {
  if (!pointerDown || holdingToTalk) return;
  const moveDist = Math.hypot(e.clientX - downClientX, e.clientY - downClientY);
  if (!dragging && moveDist > 8) {
    dragging = true;
    if (holdTimer !== null) {
      clearTimeout(holdTimer);
      holdTimer = null;
    }
  }
  if (dragging) {
    const dx = e.screenX - prevScreenX;
    const dy = e.screenY - prevScreenY;
    prevScreenX = e.screenX;
    prevScreenY = e.screenY;
    bridge.moveOverlayBy(dx, dy);
  }
});

window.addEventListener("pointerup", () => {
  if (!pointerDown) return;
  pointerDown = false;
  if (holdTimer !== null) {
    clearTimeout(holdTimer);
    holdTimer = null;
  }
  if (holdingToTalk) {
    holdingToTalk = false;
    void stopAndTranscribe(false);
    return;
  }
  if (dragging) {
    dragging = false;
    bridge.snapOverlayEdge();
    return;
  }
  // Short tap: toggle half-circle dock
  void setUiMode(mode === "dock" ? "pill" : "dock");
});

async function startFlow(
  nextAction: "dictate" | "talk" | "control" | "polish",
  autoStopOnSilence: boolean
) {
  if (micActive) {
    await stopAndTranscribe(false);
    return;
  }
  currentActionMode = nextAction;
  stopVoicePlayback();

  if (nextAction === "talk" || nextAction === "control") {
    bTitle.textContent = nextAction === "control" ? "PC Voice Control" : "Flowba Talk";
    bPrompt.textContent = "";
    bBody.textContent = "Listening… speak naturally";
    bStatus.textContent = "Auto-sends when you pause speaking";
    bSpeakBtn.textContent = "Send Now";
    bTypeBtn.style.display = "none";
    await setUiMode("bubble");
  } else {
    bTitle.textContent = "Listening (Groq Whisper)";
    bPrompt.textContent = "";
    bBody.textContent = "Speak clearly — types directly into your active app…";
    bStatus.textContent = stateSnap?.settings.aiPolishEnabled ? "AI Polish ON ✨" : "Direct Speech";
    bSpeakBtn.textContent = "Finish";
    bTypeBtn.style.display = "none";
    await setUiMode("bubble");
  }

  try {
    mediaStream = await navigator.mediaDevices.getUserMedia({
      audio: {
        channelCount: 1,
        echoCancellation: true,
        noiseSuppression: true,
      },
    });
    audioCtx = new AudioContext();
    const source = audioCtx.createMediaStreamSource(mediaStream);
    scriptProc = audioCtx.createScriptProcessor(4096, 1, 1);
    pcmChunks = [];
    speechHeardInTurn = false;
    const now = performance.now();
    startedAtMs = now;
    lastVoiceMs = now;
    micActive = true;
    setCharacterState("listening");

    scriptProc.onaudioprocess = (ev) => {
      if (!micActive) return;
      const input = ev.inputBuffer.getChannelData(0);
      const copy = new Float32Array(input.length);
      copy.set(input);
      pcmChunks.push(copy);

      const rms = computeNormalizedRms(copy);
      audioLevel = rms;
      if (rms > 0.055) {
        speechHeardInTurn = true;
        lastVoiceMs = performance.now();
      }
    };

    source.connect(scriptProc);
    scriptProc.connect(audioCtx.destination);

    if (autoStopOnSilence) {
      silenceTimer = window.setInterval(() => {
        if (!micActive) return;
        const elapsed = performance.now() - startedAtMs;
        const sinceVoice = performance.now() - lastVoiceMs;
        if (speechHeardInTurn && sinceVoice >= 2100) {
          void stopAndTranscribe(false);
        } else if (!speechHeardInTurn && elapsed >= 8500) {
          void stopAndTranscribe(true);
        } else if (elapsed >= 45000) {
          void stopAndTranscribe(false);
        }
      }, 180);
    }
  } catch (err) {
    micActive = false;
    setCharacterState("idle");
    bStatus.textContent = err instanceof Error ? err.message : "Microphone access denied.";
  }
}

async function stopAndTranscribe(cancelled: boolean) {
  if (!micActive) return;
  micActive = false;
  audioLevel = 0;
  if (silenceTimer !== null) {
    clearInterval(silenceTimer);
    silenceTimer = null;
  }

  const sampleRate = audioCtx?.sampleRate ?? 48000;
  try { scriptProc?.disconnect(); } catch { /* ignore */ }
  try { await audioCtx?.close(); } catch { /* ignore */ }
  mediaStream?.getTracks().forEach((t) => t.stop());
  scriptProc = null;
  audioCtx = null;
  mediaStream = null;

  if (cancelled) {
    setCharacterState("idle");
    bStatus.textContent = "Didn't catch speech — click Speak to try again.";
    bSpeakBtn.textContent = "Speak";
    return;
  }

  const totalLen = pcmChunks.reduce((acc, c) => acc + c.length, 0);
  const merged = new Float32Array(totalLen);
  let off = 0;
  for (const c of pcmChunks) {
    merged.set(c, off);
    off += c.length;
  }
  pcmChunks = [];

  const pcm16 = downsampleMonoPcm(merged, sampleRate, TARGET_SAMPLE_RATE);
  if (!isWavClipLongEnough(pcm16.length, TARGET_SAMPLE_RATE)) {
    setCharacterState("idle");
    bStatus.textContent = "Clip too short — hold longer than 0.5 seconds.";
    bSpeakBtn.textContent = "Speak";
    return;
  }

  setCharacterState("thinking");
  bStatus.textContent = "Transcribing with Groq Whisper…";
  bSpeakBtn.textContent = "Speak";

  const wavBytes = encodeWav16kMono(pcm16, TARGET_SAMPLE_RATE);
  const lang = stateSnap?.settings.speechLanguage ?? "en-IN";
  const stt = await bridge.transcribeWav(Array.from(wavBytes), lang);

  if (!stt.ok || !stt.text) {
    setCharacterState("idle");
    bStatus.textContent = stt.error ?? "Transcription failed.";
    return;
  }

  const rawText = cleanText(stt.text);
  bPrompt.textContent = `You: ${rawText}`;

  if (currentActionMode === "control") {
    const cmdRes = await bridge.runCommand(rawText);
    bBody.textContent = cmdRes.detail;
    bStatus.textContent = cmdRes.success ? "Executed cleanly" : "Command unavailable";
    setCharacterState("idle");
    await bridge.recordHistory({
      rawText,
      finalText: cmdRes.detail,
      language: lang,
      mode: "command",
      typedIntoApp: false,
    });
    if (stateSnap?.settings.voiceRepliesEnabled) speakTextAloud(cmdRes.detail);
    return;
  }

  if (currentActionMode === "talk") {
    bBody.textContent = "Thinking…";
    bStatus.textContent = "Flowba is replying…";
    const talkRes = await bridge.sendTalkTurn(rawText);
    if (!talkRes.ok || !talkRes.reply) {
      setCharacterState("idle");
      bStatus.textContent = talkRes.error ?? "Talk failed.";
      return;
    }
    bBody.textContent = talkRes.reply;
    bStatus.textContent = talkRes.commandResult ? "PC Action Executed" : "";
    bTypeBtn.style.display = "inline-block";
    bTypeBtn.onclick = () => void bridge.typeText(talkRes.reply!, true);
    setCharacterState("idle");
    speakTextAloud(talkRes.reply);
    return;
  }

  // Dictate mode -> WhisperFlow polish + direct cross-app typing
  let finalOut = whisperFlowFormat(rawText);
  if (stateSnap?.settings.aiPolishEnabled) {
    bStatus.textContent = "Polishing with Flowba AI ✨";
    const polished = await bridge.polishText(rawText, "polish");
    if (polished.ok && polished.text) {
      finalOut = polished.text;
    }
  }

  bBody.textContent = finalOut;
  bTypeBtn.style.display = "inline-block";
  bTypeBtn.onclick = () => void bridge.typeText(finalOut, true);

  // Minimize briefly before typing so target app receives Ctrl+V cleanly
  await setUiMode("pill");
  const typeOutcome = await bridge.typeText(finalOut, stateSnap?.settings.autoTypeIntoFocusedApp);
  setCharacterState("idle");

  await bridge.recordHistory({
    rawText,
    finalText: finalOut,
    language: lang,
    mode: stateSnap?.settings.aiPolishEnabled ? "polish" : "dictate",
    typedIntoApp: typeOutcome.typed,
  });
}

bCloseBtn.addEventListener("click", () => {
  stopVoicePlayback();
  if (micActive) void stopAndTranscribe(true);
  void setUiMode("pill");
});
bSpeakBtn.addEventListener("click", () => {
  if (micActive) void stopAndTranscribe(false);
  else void startFlow(currentActionMode, true);
});
bStopTtsBtn.addEventListener("click", stopVoicePlayback);

// Animation & Roaming Loop
let roamTicks = 0;
function animationLoop(nowMs: number) {
  const s = stateSnap?.settings;
  const charSize = s?.characterSizePx ?? 112;
  if (charCanvas.width !== charSize || charCanvas.height !== charSize) {
    charCanvas.width = charSize;
    charCanvas.height = charSize;
  }

  const entry = getSelectedCharacter();
  const skin = getSelectedSkin();

  if (mode === "pill" && s?.roamingEnabled && charState === "idle" && !pointerDown) {
    roamTicks++;
    if (roamTicks % 240 > 180) {
      walking = true;
      bridge.moveOverlayBy(stateSnap?.dockAnchoredRight ? -0.6 : 0.6, Math.sin(nowMs / 400) * 0.25);
    } else if (walking) {
      walking = false;
      bridge.snapOverlayEdge();
    }
  } else {
    walking = false;
  }

  const ctx = charCanvas.getContext("2d");
  if (ctx) {
    drawCompanion(ctx, charCanvas.width, charCanvas.height, {
      archetype: entry.archetype,
      skin,
      state: charState,
      activity: currentActivity,
      level: audioLevel,
      walking,
      timeMs: nowMs,
    });
  }

  if (mode === "dock") {
    const hCtx = hubCanvas.getContext("2d");
    if (hCtx) {
      drawCompanion(hCtx, hubCanvas.width, hubCanvas.height, {
        archetype: entry.archetype,
        skin,
        state: "idle",
        activity: "wave",
        level: 0,
        walking: false,
        timeMs: nowMs,
      });
    }
  }

  requestAnimationFrame(animationLoop);
}

// IPC listeners
bridge.onStateUpdated((snap) => {
  stateSnap = snap;
  pillWrap.style.opacity = String(snap.settings.avatarOpacity ?? 0.96);
  if (mode === "dock") renderHalfCircleDock();
});
bridge.onTalkDelta((partial) => {
  if (mode === "bubble") bBody.textContent = partial;
});
bridge.onHotkeyTriggered(() => {
  if (micActive) void stopAndTranscribe(false);
  else void startFlow("dictate", true);
});
bridge.onOverlayMenuCommand((action) => {
  if (action === "talk") void startFlow("talk", true);
  else if (action === "control") void startFlow("control", true);
});

void bridge.getState().then((snap) => {
  stateSnap = snap;
  pillWrap.style.opacity = String(snap.settings.avatarOpacity ?? 0.96);
  requestAnimationFrame(animationLoop);
});
