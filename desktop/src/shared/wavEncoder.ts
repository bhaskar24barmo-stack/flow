export const TARGET_SAMPLE_RATE = 16_000;
export const MIN_CLIP_DURATION_MS = 500;
export const WAV_HEADER_BYTES = 44;

export function downsampleMonoPcm(
  samples: Float32Array,
  sourceSampleRate: number,
  targetSampleRate: number = TARGET_SAMPLE_RATE
): Int16Array {
  if (samples.length === 0) return new Int16Array(0);
  if (sourceSampleRate <= targetSampleRate) {
    const out = new Int16Array(samples.length);
    for (let i = 0; i < samples.length; i++) {
      const clamped = Math.max(-1, Math.min(1, samples[i] ?? 0));
      out[i] = clamped < 0 ? Math.round(clamped * 32768) : Math.round(clamped * 32767);
    }
    return out;
  }

  const ratio = sourceSampleRate / targetSampleRate;
  const outLength = Math.max(1, Math.floor(samples.length / ratio));
  const out = new Int16Array(outLength);

  let offsetResult = 0;
  let offsetBuffer = 0;
  while (offsetResult < outLength) {
    const nextOffsetBuffer = Math.min(
      samples.length,
      Math.round((offsetResult + 1) * ratio)
    );
    let accum = 0;
    let count = 0;
    for (let i = offsetBuffer; i < nextOffsetBuffer; i++) {
      accum += samples[i] ?? 0;
      count++;
    }
    const avg = count > 0 ? accum / count : 0;
    const clamped = Math.max(-1, Math.min(1, avg));
    out[offsetResult] = clamped < 0 ? Math.round(clamped * 32768) : Math.round(clamped * 32767);
    offsetResult++;
    offsetBuffer = nextOffsetBuffer;
  }
  return out;
}

export function encodeWav16kMono(pcm16: Int16Array, sampleRate: number = TARGET_SAMPLE_RATE): Uint8Array {
  const dataBytes = pcm16.length * 2;
  const buffer = new ArrayBuffer(WAV_HEADER_BYTES + dataBytes);
  const view = new DataView(buffer);

  const writeAscii = (offset: number, value: string) => {
    for (let i = 0; i < value.length; i++) {
      view.setUint8(offset + i, value.charCodeAt(i));
    }
  };

  writeAscii(0, "RIFF");
  view.setUint32(4, 36 + dataBytes, true);
  writeAscii(8, "WAVE");
  writeAscii(12, "fmt ");
  view.setUint32(16, 16, true); // PCM subchunk size
  view.setUint16(20, 1, true); // AudioFormat = PCM
  view.setUint16(22, 1, true); // Mono
  view.setUint32(24, sampleRate, true);
  view.setUint32(28, sampleRate * 2, true); // ByteRate
  view.setUint16(32, 2, true); // BlockAlign
  view.setUint16(34, 16, true); // BitsPerSample
  writeAscii(36, "data");
  view.setUint32(40, dataBytes, true);

  let byteOffset = WAV_HEADER_BYTES;
  for (let i = 0; i < pcm16.length; i++) {
    view.setInt16(byteOffset, pcm16[i] ?? 0, true);
    byteOffset += 2;
  }

  return new Uint8Array(buffer);
}

export function computeNormalizedRms(samples: Float32Array): number {
  if (samples.length === 0) return 0;
  let sumSq = 0;
  for (let i = 0; i < samples.length; i++) {
    const v = samples[i] ?? 0;
    sumSq += v * v;
  }
  const rms = Math.sqrt(sumSq / samples.length);
  return Math.max(0, Math.min(1, rms * 6));
}

export function isWavClipLongEnough(
  pcmSamplesCount: number,
  sampleRate: number = TARGET_SAMPLE_RATE
): boolean {
  const durationMs = (pcmSamplesCount / sampleRate) * 1000;
  return durationMs >= MIN_CLIP_DURATION_MS;
}
