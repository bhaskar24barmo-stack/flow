import { describe, expect, it } from "vitest";
import { parseDesktopCommand } from "../shared/commandParser";
import { cleanText, formatForSpeech, whisperFlowFormat } from "../shared/textPolish";
import { CHARACTERS, SKINS } from "../shared/types";
import {
  computeNormalizedRms,
  downsampleMonoPcm,
  encodeWav16kMono,
  isWavClipLongEnough,
} from "../shared/wavEncoder";

describe("Flowba AI Desktop shared core", () => {
  it("formats WhisperFlow fillers, self-corrections, and bullet points", () => {
    expect(cleanText("  hello   world .  ")).toBe("Hello world.");
    expect(
      whisperFlowFormat("um first open Instagram second send notes third call Sam")
    ).toBe("• Open Instagram\n• Send notes\n• Call Sam");
    expect(
      whisperFlowFormat("meet at 3 wait no let's meet at 4 pm")
    ).toBe("Let's meet at 4 pm");
    expect(formatForSpeech("## Title\n- **Bullet** [link](https://example.com)")).toBe(
      "Title. Bullet link"
    );
  });

  it("encodes 16 kHz mono PCM WAV headers and downsamples cleanly", () => {
    const sine48k = new Float32Array(48_000);
    for (let i = 0; i < sine48k.length; i++) {
      sine48k[i] = Math.sin((i / 48_000) * Math.PI * 2 * 440) * 0.5;
    }
    const pcm16 = downsampleMonoPcm(sine48k, 48_000, 16_000);
    expect(pcm16.length).toBe(16_000);
    expect(isWavClipLongEnough(pcm16.length, 16_000)).toBe(true);
    expect(isWavClipLongEnough(4_000, 16_000)).toBe(false);
    expect(computeNormalizedRms(sine48k)).toBeGreaterThan(0.5);

    const wav = encodeWav16kMono(pcm16, 16_000);
    expect(String.fromCharCode(...wav.slice(0, 4))).toBe("RIFF");
    expect(String.fromCharCode(...wav.slice(8, 12))).toBe("WAVE");
    expect(wav.byteLength).toBe(44 + pcm16.length * 2);
  });

  it("parses desktop app, web, settings, and search commands safely", () => {
    const insta = parseDesktopCommand("Hey Flowba please open Instagram app.");
    expect(insta).toMatchObject({ action: "OPEN_TARGET", target: "Instagram" });

    const wifi = parseDesktopCommand("Turn on wifi");
    expect(wifi).toMatchObject({ action: "OPEN_SETTINGS", target: "wifi" });

    const timer = parseDesktopCommand("Set timer for 5 minutes");
    expect(timer).toMatchObject({ action: "SET_TIMER", seconds: 300 });

    const blocked = parseDesktopCommand("open powershell && rm -rf /");
    expect(blocked).toBeNull();
  });

  it("includes Boy (Kai), Girl (Hana), and all companion creatures", () => {
    expect(CHARACTERS.some((c) => c.id === "kai_boy" && c.archetype === "boy")).toBe(true);
    expect(CHARACTERS.some((c) => c.id === "hana_girl" && c.archetype === "girl")).toBe(true);
    expect(CHARACTERS.length).toBe(7);
    expect(SKINS.length).toBeGreaterThanOrEqual(6);
  });
});
