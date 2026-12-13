import { AppError } from "@/lib/errors";

export interface SseFrame {
  event?: string;
  data: string;
}

export function createTimeoutSignal(
  timeoutMs: number,
  callerSignal?: AbortSignal
): AbortSignal {
  const timeoutSignal = AbortSignal.timeout(timeoutMs);
  if (!callerSignal) {
    return timeoutSignal;
  }
  return AbortSignal.any([callerSignal, timeoutSignal]);
}

export async function providerFetch(
  url: string,
  init: RequestInit,
  timeoutMs: number,
  callerSignal?: AbortSignal
): Promise<Response> {
  let response: Response;
  try {
    response = await fetch(url, {
      ...init,
      signal: createTimeoutSignal(timeoutMs, callerSignal),
    });
  } catch (err) {
    if (
      err instanceof Error &&
      (err.name === "TimeoutError" || err.name === "AbortError")
    ) {
      throw new AppError(
        "PROVIDER_TIMEOUT",
        504,
        "AI provider request timed out."
      );
    }
    throw new AppError(
      "PROVIDER_ERROR",
      502,
      "Unable to reach AI provider."
    );
  }

  if (!response.ok) {
    // Consume/discard upstream body without exposing raw details or keys
    try {
      await response.body?.cancel();
    } catch {
      // ignore cancel errors
    }

    if (response.status === 429) {
      throw new AppError(
        "RATE_LIMITED",
        429,
        "AI provider is temporarily rate-limited. Please try again shortly."
      );
    }

    throw new AppError(
      "PROVIDER_ERROR",
      502,
      "AI provider returned an error while processing your request."
    );
  }

  return response;
}

export async function* parseSseStream(
  body: ReadableStream<Uint8Array> | null
): AsyncIterable<SseFrame> {
  if (!body) {
    throw new AppError(
      "PROVIDER_ERROR",
      502,
      "AI provider returned an empty stream."
    );
  }

  const reader = body.getReader();
  const decoder = new TextDecoder();
  let buffer = "";

  try {
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;

      buffer += decoder.decode(value, { stream: true });
      const normalized = buffer.replace(/\r\n/g, "\n");
      const parts = normalized.split("\n\n");
      buffer = parts.pop() ?? "";

      for (const rawBlock of parts) {
        const frame = parseSseBlock(rawBlock);
        if (frame) {
          yield frame;
        }
      }
    }

    buffer += decoder.decode();
    const tail = buffer.replace(/\r\n/g, "\n").trim();
    if (tail) {
      const frame = parseSseBlock(tail);
      if (frame) {
        yield frame;
      }
    }
  } catch (err) {
    if (err instanceof AppError) {
      throw err;
    }
    if (
      err instanceof Error &&
      (err.name === "TimeoutError" || err.name === "AbortError")
    ) {
      throw new AppError(
        "PROVIDER_TIMEOUT",
        504,
        "AI provider stream timed out."
      );
    }
    throw new AppError(
      "PROVIDER_ERROR",
      502,
      "AI provider stream was interrupted."
    );
  } finally {
    reader.releaseLock();
  }
}

function parseSseBlock(block: string): SseFrame | null {
  const lines = block.split("\n");
  let eventName: string | undefined;
  const dataLines: string[] = [];

  for (const line of lines) {
    if (!line || line.startsWith(":")) continue;
    if (line.startsWith("event:")) {
      eventName = line.slice(6).trim();
    } else if (line.startsWith("data:")) {
      dataLines.push(line.slice(5).trimStart());
    }
  }

  if (dataLines.length === 0) {
    return null;
  }

  return {
    event: eventName,
    data: dataLines.join("\n"),
  };
}
