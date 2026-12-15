import type {
  CharacterActivity,
  CharacterArchetype,
  CharacterState,
  Skin,
} from "../shared/types";

export interface RenderCompanionOpts {
  archetype: CharacterArchetype;
  skin: Skin;
  state: CharacterState;
  activity: CharacterActivity;
  level: number;
  walking: boolean;
  timeMs: number;
}

const TAU = Math.PI * 2;

function resolveActivity(
  activity: CharacterActivity,
  state: CharacterState,
  walking: boolean,
  timeMs: number
): Exclude<CharacterActivity, "auto"> {
  if (walking) return "run";
  if (activity !== "auto") return activity;
  if (state !== "idle") return "stand";
  const cycle = (timeMs % 14_000) / 14_000;
  if (cycle < 0.34) return "stand";
  if (cycle < 0.7) return "sit";
  if (cycle < 0.86) return "wave";
  return "hop";
}

function roundRectPath(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  w: number,
  h: number,
  r: number
) {
  const rad = Math.min(r, w / 2, h / 2);
  ctx.beginPath();
  ctx.moveTo(x + rad, y);
  ctx.lineTo(x + w - rad, y);
  ctx.quadraticCurveTo(x + w, y, x + w, y + rad);
  ctx.lineTo(x + w, y + h - rad);
  ctx.quadraticCurveTo(x + w, y + h, x + w - rad, y + h);
  ctx.lineTo(x + rad, y + h);
  ctx.quadraticCurveTo(x, y + h, x, y + h - rad);
  ctx.lineTo(x, y + rad);
  ctx.quadraticCurveTo(x, y, x + rad, y);
  ctx.closePath();
}

export function drawCompanion(
  ctx: CanvasRenderingContext2D,
  width: number,
  height: number,
  opts: RenderCompanionOpts
): void {
  ctx.clearRect(0, 0, width, height);
  const s = Math.min(width, height);
  const cx = width / 2;
  const cy = height / 2;

  const slow = (opts.timeMs % 3400) / 3400;
  const fast = (opts.timeMs % 680) / 680;
  const blinkCycle = (opts.timeMs % 4200) / 4200;
  const breathe = Math.sin(slow * TAU);

  const act = resolveActivity(opts.activity, opts.state, opts.walking, opts.timeMs);
  const sleeping = opts.state === "sleeping";
  const isSit = act === "sit";
  const isRun = act === "run";
  const isHop = act === "hop";

  const hop = isRun
    ? Math.abs(Math.sin(fast * Math.PI)) * s * 0.07
    : isHop
      ? Math.abs(Math.sin(fast * TAU)) * s * 0.085
      : 0;
  const sitDrop = isSit ? s * 0.08 : 0;
  const bob = breathe * s * (sleeping ? 0.008 : 0.018) - hop + sitDrop;

  ctx.save();
  if (sleeping) {
    ctx.globalAlpha = 0.78;
    ctx.translate(cx, s * 0.86);
    ctx.scale(0.8, 0.8);
    ctx.translate(-cx, -s * 0.86);
  }

  // Ambient aura halo
  const haloR = s * 0.46 * (1 + (opts.state === "listening" ? opts.level * 0.24 : 0.04 * breathe));
  const halo = ctx.createRadialGradient(cx, cy, 0, cx, cy, haloR);
  halo.addColorStop(0, `${opts.skin.glow}75`);
  halo.addColorStop(1, "rgba(0,0,0,0)");
  ctx.fillStyle = halo;
  ctx.beginPath();
  ctx.arc(cx, cy, haloR, 0, TAU);
  ctx.fill();

  // Listening pulse rings
  if (opts.state === "listening") {
    for (let i = 0; i < 2; i++) {
      const p = (fast + i * 0.5) % 1;
      ctx.strokeStyle = opts.skin.eye;
      ctx.globalAlpha = (1 - p) * 0.65;
      ctx.lineWidth = s * 0.015;
      ctx.beginPath();
      ctx.arc(cx, cy + bob * 0.4, s * 0.34 + p * s * 0.15 * (0.55 + opts.level), 0, TAU);
      ctx.stroke();
    }
    ctx.globalAlpha = sleeping ? 0.78 : 1;
  }

  // Ground shadow
  ctx.fillStyle = "rgba(0,0,0,0.32)";
  ctx.beginPath();
  ctx.ellipse(cx, s * 0.88, s * 0.24, s * 0.04, 0, 0, TAU);
  ctx.fill();

  ctx.save();
  ctx.translate(0, bob);

  switch (opts.archetype) {
    case "boy":
    case "girl":
      drawBoyOrGirl(ctx, s, cx, slow, fast, blinkCycle, opts, act, opts.archetype === "girl");
      break;
    case "jelly":
      drawJelly(ctx, s, cx, slow, fast, blinkCycle, opts);
      break;
    case "cat":
    case "fox":
      drawCatOrFox(ctx, s, cx, slow, fast, blinkCycle, opts, opts.archetype === "fox");
      break;
    case "owl":
      drawOwl(ctx, s, cx, slow, fast, blinkCycle, opts);
      break;
    default:
      drawOrb(ctx, s, cx, slow, fast, blinkCycle, opts);
      break;
  }
  ctx.restore();

  // Thinking droplets
  if (opts.state === "thinking") {
    ctx.fillStyle = opts.skin.eye;
    for (let i = 0; i < 3; i++) {
      const a = slow * TAU * 2 + (i * TAU) / 3;
      ctx.beginPath();
      ctx.arc(cx + Math.cos(a) * s * 0.36, s * 0.16 + Math.sin(a) * s * 0.07, s * 0.025, 0, TAU);
      ctx.fill();
    }
  }

  // Visible MIC active indicator pill
  if (opts.state === "listening") {
    const pw = s * 0.34;
    const ph = s * 0.14;
    const px = width - pw - 4;
    const py = 4;
    ctx.fillStyle = "rgba(18, 9, 32, 0.92)";
    roundRectPath(ctx, px, py, pw, ph, ph / 2);
    ctx.fill();
    ctx.strokeStyle = "#FF4D6D";
    ctx.lineWidth = 1.4;
    ctx.stroke();

    const dotAlpha = 0.45 + 0.55 * Math.abs(Math.sin(fast * Math.PI));
    ctx.fillStyle = `rgba(255, 59, 92, ${dotAlpha})`;
    ctx.beginPath();
    ctx.arc(px + ph * 0.45, py + ph / 2, ph * 0.22, 0, TAU);
    ctx.fill();

    ctx.fillStyle = "#FFFFFF";
    ctx.font = `700 ${Math.max(9, Math.round(ph * 0.56))}px system-ui, sans-serif`;
    ctx.textBaseline = "middle";
    ctx.fillText("MIC", px + ph * 0.85, py + ph / 2 + 0.5);
  }

  ctx.restore();
}

function drawBoyOrGirl(
  ctx: CanvasRenderingContext2D,
  s: number,
  cx: number,
  slow: number,
  fast: number,
  blinkCycle: number,
  opts: RenderCompanionOpts,
  act: Exclude<CharacterActivity, "auto">,
  isGirl: boolean
) {
  const isSit = act === "sit";
  const isRun = act === "run";
  const isWave = act === "wave" && opts.state === "idle";
  const breathe = Math.sin(slow * TAU);
  const runWave = Math.sin(fast * TAU);
  const skinTone = isGirl ? "#FFDFC8" : "#F9D3B8";
  const hairColor = isGirl ? "#2D193C" : "#1A162D";
  const pantsColor = isGirl ? "#2A1D47" : "#1E293B";

  ctx.save();
  if (isRun) {
    ctx.translate(cx, s * 0.78);
    ctx.rotate(0.14);
    ctx.translate(-cx, -s * 0.78);
  }

  // Girl long hair back layer
  if (isGirl) {
    ctx.fillStyle = hairColor;
    roundRectPath(ctx, cx - s * 0.24, s * 0.22, s * 0.48, s * 0.39, s * 0.2);
    ctx.fill();
    const swing = Math.sin(fast * TAU) * s * (isRun ? 0.045 : 0.015);
    ctx.beginPath();
    ctx.ellipse(cx - s * 0.24 + swing * 0.4, s * 0.41, s * 0.06, s * 0.12, 0, 0, TAU);
    ctx.ellipse(cx + s * 0.24 + swing * 0.4, s * 0.41, s * 0.06, s * 0.12, 0, 0, TAU);
    ctx.fill();
  }

  // Legs + Sneakers
  const hipY = s * 0.7;
  ctx.lineCap = "round";
  if (isSit) {
    const footTap = Math.sin(fast * TAU) * s * 0.012;
    for (const side of [-1, 1]) {
      const lx = cx + side * s * 0.075;
      ctx.strokeStyle = pantsColor;
      ctx.lineWidth = s * 0.074;
      ctx.beginPath();
      ctx.moveTo(lx, hipY);
      ctx.lineTo(lx + side * s * 0.03, hipY + s * 0.07);
      ctx.lineTo(lx + side * s * 0.085, hipY + s * 0.11 + footTap * side);
      ctx.stroke();

      ctx.fillStyle = "#F1F5F9";
      ctx.beginPath();
      ctx.ellipse(
        lx + side * s * 0.085,
        hipY + s * 0.118 + footTap * side,
        s * 0.052,
        s * 0.028,
        0,
        0,
        TAU
      );
      ctx.fill();
    }
  } else {
    const strideL = isRun ? runWave * s * 0.095 : 0;
    const strideR = isRun ? -runWave * s * 0.095 : 0;
    const liftL = isRun ? Math.max(0, -runWave) * s * 0.055 : 0;
    const liftR = isRun ? Math.max(0, runWave) * s * 0.055 : 0;

    ctx.strokeStyle = pantsColor;
    ctx.lineWidth = s * 0.074;
    ctx.beginPath();
    ctx.moveTo(cx - s * 0.065, hipY);
    ctx.lineTo(cx - s * 0.075 + strideL, s * 0.84 - liftL);
    ctx.stroke();

    ctx.beginPath();
    ctx.moveTo(cx + s * 0.065, hipY);
    ctx.lineTo(cx + s * 0.075 + strideR, s * 0.84 - liftR);
    ctx.stroke();

    ctx.fillStyle = "#F1F5F9";
    ctx.beginPath();
    ctx.ellipse(cx - s * 0.072 + strideL, s * 0.842 - liftL, s * 0.052, s * 0.028, 0, 0, TAU);
    ctx.ellipse(cx + s * 0.072 + strideR, s * 0.842 - liftR, s * 0.052, s * 0.028, 0, 0, TAU);
    ctx.fill();

    if (isRun) {
      ctx.fillStyle = `${opts.skin.eye}55`;
      ctx.beginPath();
      ctx.arc(cx - s * 0.25, s * 0.84, s * 0.028, 0, TAU);
      ctx.arc(cx - s * 0.32, s * 0.8, s * 0.018, 0, TAU);
      ctx.fill();
    }
  }

  // Arms
  const lx = isRun ? cx - s * 0.24 - runWave * s * 0.07 : isSit ? cx - s * 0.18 : cx - s * 0.21;
  const ly = isRun
    ? s * 0.64 + runWave * s * 0.05
    : isSit
      ? s * 0.69
      : opts.state === "speaking"
        ? s * 0.56 + breathe * s * 0.03
        : s * 0.67 + breathe * s * 0.015;

  const rx = isWave
    ? cx + s * 0.27 + Math.sin(fast * TAU) * s * 0.05
    : isRun
      ? cx + s * 0.24 + runWave * s * 0.07
      : isSit
        ? cx + s * 0.18
        : cx + s * 0.21;
  const ry = isWave
    ? s * 0.43 + Math.cos(fast * TAU) * s * 0.03
    : isRun
      ? s * 0.64 - runWave * s * 0.05
      : isSit
        ? s * 0.69
        : opts.state === "listening"
          ? s * 0.5
          : opts.state === "speaking"
            ? s * 0.54 - breathe * s * 0.03
            : s * 0.67 + breathe * s * 0.015;

  ctx.lineWidth = s * 0.068;
  ctx.strokeStyle = opts.skin.secondary;
  ctx.beginPath();
  ctx.moveTo(cx - s * 0.13, s * 0.54);
  ctx.lineTo(lx, ly);
  ctx.stroke();
  ctx.fillStyle = skinTone;
  ctx.beginPath();
  ctx.arc(lx, ly, s * 0.032, 0, TAU);
  ctx.fill();

  ctx.strokeStyle = opts.skin.primary;
  ctx.beginPath();
  ctx.moveTo(cx + s * 0.13, s * 0.54);
  ctx.lineTo(rx, ry);
  ctx.stroke();
  ctx.fillStyle = skinTone;
  ctx.beginPath();
  ctx.arc(rx, ry, s * 0.032, 0, TAU);
  ctx.fill();

  // Hoodie body
  const bodyGrad = ctx.createLinearGradient(0, s * 0.5, 0, s * 0.74);
  bodyGrad.addColorStop(0, opts.skin.primary);
  bodyGrad.addColorStop(1, opts.skin.secondary);
  ctx.fillStyle = bodyGrad;
  const bw = s * (isGirl ? 0.33 : 0.31);
  roundRectPath(ctx, cx - bw / 2, s * 0.5, bw, s * 0.23, s * 0.1);
  ctx.fill();

  ctx.fillStyle = "rgba(255,255,255,0.24)";
  roundRectPath(ctx, cx - s * 0.08, s * 0.515, s * 0.16, s * 0.04, s * 0.02);
  ctx.fill();

  ctx.fillStyle = opts.skin.eye;
  ctx.beginPath();
  ctx.arc(cx, s * 0.615, s * 0.022, 0, TAU);
  ctx.fill();

  // Head + ears
  const hx = cx;
  const hy = s * 0.345;
  const hr = s * 0.205;
  ctx.fillStyle = skinTone;
  ctx.beginPath();
  ctx.arc(hx, hy, hr, 0, TAU);
  ctx.arc(hx - hr * 0.96, hy + s * 0.02, s * 0.042, 0, TAU);
  ctx.arc(hx + hr * 0.96, hy + s * 0.02, s * 0.042, 0, TAU);
  ctx.fill();

  // Hair crown + ribbons/spikes
  ctx.fillStyle = hairColor;
  ctx.beginPath();
  ctx.ellipse(hx, hy - hr * 0.35, hr * 1.07, hr * 0.78, 0, Math.PI, TAU);
  ctx.fill();

  if (isGirl) {
    ctx.beginPath();
    ctx.ellipse(hx - hr * 0.5, hy - hr * 0.53, hr * 0.48, hr * 0.29, 0, 0, TAU);
    ctx.ellipse(hx + hr * 0.46, hy - hr * 0.53, hr * 0.5, hr * 0.29, 0, 0, TAU);
    ctx.fill();
    ctx.fillStyle = opts.skin.accent;
    ctx.beginPath();
    ctx.arc(hx - hr * 0.92, hy - hr * 0.45, s * 0.042, 0, TAU);
    ctx.arc(hx + hr * 0.92, hy - hr * 0.45, s * 0.042, 0, TAU);
    ctx.fill();
  } else {
    ctx.beginPath();
    ctx.moveTo(hx - hr * 0.95, hy - hr * 0.35);
    ctx.lineTo(hx - hr * 0.55, hy - hr * 1.24);
    ctx.lineTo(hx - hr * 0.1, hy - hr * 0.85);
    ctx.lineTo(hx + hr * 0.25, hy - hr * 1.28);
    ctx.lineTo(hx + hr * 0.65, hy - hr * 0.8);
    ctx.lineTo(hx + hr * 0.96, hy - hr * 0.35);
    ctx.closePath();
    ctx.fill();
    ctx.strokeStyle = opts.skin.eye;
    ctx.lineWidth = s * 0.022;
    ctx.beginPath();
    ctx.arc(hx, hy - hr * 0.34, hr * 0.95, Math.PI * 1.15, Math.PI * 1.85);
    ctx.stroke();
  }

  drawFace(ctx, s * 0.92, hx, hy + s * 0.035, slow, fast, blinkCycle, opts, false);
  ctx.restore();
}

function drawJelly(
  ctx: CanvasRenderingContext2D,
  s: number,
  cx: number,
  slow: number,
  fast: number,
  blinkCycle: number,
  opts: RenderCompanionOpts
) {
  const wobble = Math.sin(fast * TAU) * s * (opts.walking || opts.state === "speaking" ? 0.022 : 0.008);
  const grad = ctx.createRadialGradient(cx - s * 0.09, s * 0.36, 0, cx, s * 0.55, s * 0.42);
  grad.addColorStop(0, opts.skin.eye);
  grad.addColorStop(0.55, opts.skin.primary);
  grad.addColorStop(1, opts.skin.secondary);
  ctx.fillStyle = grad;
  ctx.beginPath();
  ctx.ellipse(cx, s * 0.53, s * 0.31 + wobble * 0.4, s * 0.28, 0, 0, TAU);
  ctx.fill();
  drawFace(ctx, s, cx, s * 0.55, slow, fast, blinkCycle, opts, false);
}

function drawCatOrFox(
  ctx: CanvasRenderingContext2D,
  s: number,
  cx: number,
  slow: number,
  fast: number,
  blinkCycle: number,
  opts: RenderCompanionOpts,
  isFox: boolean
) {
  const grad = ctx.createLinearGradient(0, s * 0.25, 0, s * 0.84);
  grad.addColorStop(0, opts.skin.primary);
  grad.addColorStop(1, opts.skin.secondary);
  ctx.fillStyle = grad;

  // Ears
  for (const side of [-1, 1]) {
    ctx.beginPath();
    ctx.moveTo(cx + side * s * 0.28, s * 0.44);
    ctx.lineTo(cx + side * s * 0.23, s * (isFox ? 0.13 : 0.16));
    ctx.lineTo(cx + side * s * 0.06, s * 0.34);
    ctx.closePath();
    ctx.fill();
  }
  ctx.beginPath();
  ctx.arc(cx, s * 0.56, s * 0.3, 0, TAU);
  ctx.fill();
  drawFace(ctx, s, cx, s * 0.56, slow, fast, blinkCycle, opts, true);
}

function drawOwl(
  ctx: CanvasRenderingContext2D,
  s: number,
  cx: number,
  slow: number,
  fast: number,
  blinkCycle: number,
  opts: RenderCompanionOpts
) {
  const grad = ctx.createLinearGradient(0, s * 0.22, 0, s * 0.84);
  grad.addColorStop(0, opts.skin.primary);
  grad.addColorStop(1, opts.skin.secondary);
  ctx.fillStyle = grad;
  ctx.beginPath();
  ctx.ellipse(cx, s * 0.54, s * 0.29, s * 0.31, 0, 0, TAU);
  ctx.fill();

  ctx.fillStyle = "rgba(255,255,255,0.28)";
  ctx.beginPath();
  ctx.ellipse(cx, s * 0.65, s * 0.17, s * 0.15, 0, 0, TAU);
  ctx.fill();

  drawFace(ctx, s * 0.94, cx, s * 0.48, slow, fast, blinkCycle, opts, false);
}

function drawOrb(
  ctx: CanvasRenderingContext2D,
  s: number,
  cx: number,
  slow: number,
  fast: number,
  blinkCycle: number,
  opts: RenderCompanionOpts
) {
  const grad = ctx.createRadialGradient(cx - s * 0.1, s * 0.32, 0, cx, s * 0.5, s * 0.34);
  grad.addColorStop(0, opts.skin.primary);
  grad.addColorStop(1, opts.skin.secondary);
  ctx.fillStyle = grad;
  ctx.beginPath();
  ctx.arc(cx, s * 0.5, s * 0.29, 0, TAU);
  ctx.fill();

  ctx.fillStyle = "rgba(11, 6, 20, 0.9)";
  roundRectPath(ctx, cx - s * 0.21, s * 0.36, s * 0.42, s * 0.22, s * 0.11);
  ctx.fill();

  drawFace(ctx, s * 0.86, cx, s * 0.49, slow, fast, blinkCycle, opts, false);
}

function drawFace(
  ctx: CanvasRenderingContext2D,
  s: number,
  cx: number,
  faceY: number,
  slow: number,
  fast: number,
  blinkCycle: number,
  opts: RenderCompanionOpts,
  catMouth: boolean
) {
  const sleeping = opts.state === "sleeping";
  const eyeOpen = sleeping ? 0.1 : blinkCycle > 0.96 ? 0.12 : 1;
  const lookX = opts.state === "thinking" ? Math.sin(slow * TAU * 2) * s * 0.022 : 0;
  const eyeY = faceY - s * 0.04;

  // Blush cheeks
  ctx.fillStyle = `${opts.skin.accent}70`;
  ctx.beginPath();
  ctx.ellipse(cx - s * 0.15, faceY + s * 0.036, s * 0.038, s * 0.02, 0, 0, TAU);
  ctx.ellipse(cx + s * 0.15, faceY + s * 0.036, s * 0.038, s * 0.02, 0, 0, TAU);
  ctx.fill();

  // Eyes
  const eyeR = s * 0.035;
  for (const side of [-1, 1]) {
    const ex = cx + side * s * 0.095 + lookX;
    ctx.fillStyle = "#0A0614";
    ctx.beginPath();
    ctx.ellipse(ex, eyeY, eyeR, Math.max(eyeR * 1.28 * eyeOpen, s * 0.005), 0, 0, TAU);
    ctx.fill();
    if (eyeOpen > 0.5) {
      ctx.fillStyle = "#FFFFFF";
      ctx.beginPath();
      ctx.arc(ex - eyeR * 0.25, eyeY - eyeR * 0.3, s * 0.015, 0, TAU);
      ctx.fill();
    }
  }

  // Mouth
  const mouthY = faceY + s * 0.045;
  const open =
    opts.state === "speaking"
      ? s * (0.018 + 0.042 * Math.abs(Math.sin(fast * TAU)))
      : opts.state === "listening"
        ? s * (0.018 + 0.044 * opts.level)
        : 0;

  if (open > s * 0.018) {
    ctx.fillStyle = "#0A0614";
    ctx.beginPath();
    ctx.ellipse(cx, mouthY + open * 0.3, s * 0.038, open * 0.55, 0, 0, TAU);
    ctx.fill();
    ctx.fillStyle = opts.skin.accent;
    ctx.beginPath();
    ctx.ellipse(cx, mouthY + open * 0.48, s * 0.024, open * 0.24, 0, 0, TAU);
    ctx.fill();
  } else if (sleeping) {
    ctx.strokeStyle = "#0A0614";
    ctx.lineWidth = s * 0.012;
    ctx.lineCap = "round";
    ctx.beginPath();
    ctx.moveTo(cx - s * 0.025, mouthY);
    ctx.lineTo(cx + s * 0.025, mouthY);
    ctx.stroke();
  } else {
    ctx.strokeStyle = "#0A0614";
    ctx.lineWidth = s * 0.014;
    ctx.lineCap = "round";
    ctx.beginPath();
    if (catMouth) {
      ctx.moveTo(cx - s * 0.048, mouthY - s * 0.004);
      ctx.quadraticCurveTo(cx - s * 0.024, mouthY + s * 0.026, cx, mouthY);
      ctx.quadraticCurveTo(cx + s * 0.024, mouthY + s * 0.026, cx + s * 0.048, mouthY - s * 0.004);
    } else {
      ctx.arc(cx, mouthY - s * 0.012, s * 0.042, 0.15 * Math.PI, 0.85 * Math.PI);
    }
    ctx.stroke();
  }
}
