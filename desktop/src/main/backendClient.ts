import type { ChatTurn } from "../shared/types";

export class BackendApiClient {
  private readonly baseUrl: string;
  private readonly guestClientId: string;

  constructor(baseUrl: string, guestClientId: string) {
    this.baseUrl = baseUrl.replace(/\/+$/, "");
    this.guestClientId = guestClientId;
  }

  async checkHealth(): Promise<{ ok: boolean; provider?: string; sttReady?: boolean }> {
    try {
      const res = await fetch(`${this.baseUrl}/api/v1/health`, {
        signal: AbortSignal.timeout(8_000),
      });
      if (!res.ok) return { ok: false };
      return (await res.json()) as { ok: boolean; provider?: string; sttReady?: boolean };
    } catch {
      return { ok: false };
    }
  }

  async transcribeWav(wavBytes: Uint8Array, language?: string): Promise<string> {
    if (wavBytes.byteLength <= 44) {
      throw new Error("Audio clip is empty.");
    }
    const form = new FormData();
    const copy = new Uint8Array(wavBytes.byteLength);
    copy.set(wavBytes);
    form.append("file", new Blob([copy.buffer], { type: "audio/wav" }), "recording.wav");
    if (language && language !== "auto") {
      const code = language.split(/[-_]/)[0]?.trim();
      if (code) form.append("language", code);
    }

    const res = await fetch(`${this.baseUrl}/api/v1/stt`, {
      method: "POST",
      headers: {
        "X-Flowba-Client": this.guestClientId,
      },
      body: form,
      signal: AbortSignal.timeout(30_000),
    });

    const data = (await res.json().catch(() => ({}))) as {
      text?: string;
      error?: { message?: string };
    };

    if (!res.ok) {
      throw new Error(data.error?.message || `Speech transcription failed (${res.status}).`);
    }

    const text = (data.text ?? "").trim();
    if (!text) {
      throw new Error("Didn't catch any clear speech.");
    }
    return text;
  }

  async polishText(
    text: string,
    mode: "polish" | "grammar" | "formal" | "casual" | "shorter" = "polish"
  ): Promise<string> {
    const res = await fetch(`${this.baseUrl}/api/v1/ai/rewrite`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-Flowba-Client": this.guestClientId,
      },
      body: JSON.stringify({ text, mode }),
      signal: AbortSignal.timeout(25_000),
    });

    const data = (await res.json().catch(() => ({}))) as {
      text?: string;
      error?: { message?: string };
    };
    if (!res.ok) {
      throw new Error(data.error?.message || `AI polish failed (${res.status}).`);
    }
    return (data.text ?? text).trim();
  }

  async streamChat(
    history: ChatTurn[],
    voiceMode: boolean,
    onDelta: (partial: string) => void
  ): Promise<string> {
    const messages = history.slice(-16).map((m) => ({
      role: m.role,
      content: m.content,
    }));

    const res = await fetch(`${this.baseUrl}/api/v1/ai/chat`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Accept: "text/event-stream",
        "X-Flowba-Client": this.guestClientId,
      },
      body: JSON.stringify({ messages, voiceMode }),
      signal: AbortSignal.timeout(35_000),
    });

    if (!res.ok || !res.body) {
      const errBody = (await res.json().catch(() => ({}))) as { error?: { message?: string } };
      throw new Error(errBody.error?.message || `Chat failed (${res.status}).`);
    }

    const reader = res.body.getReader();
    const decoder = new TextDecoder("utf-8");
    let buffer = "";
    let fullReply = "";
    let currentEvent = "message";

    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      buffer += decoder.decode(value, { stream: true });

      const lines = buffer.split(/\r?\n/);
      buffer = lines.pop() ?? "";

      for (const line of lines) {
        if (!line.trim()) {
          currentEvent = "message";
          continue;
        }
        if (line.startsWith("event:")) {
          currentEvent = line.slice(6).trim();
        } else if (line.startsWith("data:")) {
          const rawJson = line.slice(5).trim();
          try {
            const payload = JSON.parse(rawJson) as { text?: string; message?: string };
            if (currentEvent === "error") {
              throw new Error(payload.message || "AI stream error.");
            }
            if (typeof payload.text === "string" && payload.text.length > 0) {
              fullReply += payload.text;
              onDelta(fullReply);
            }
          } catch (e) {
            if (e instanceof Error && currentEvent === "error") throw e;
          }
        }
      }
    }

    const trimmed = fullReply.trim();
    if (!trimmed) {
      throw new Error("AI returned an empty reply.");
    }
    return trimmed;
  }
}
