const MULTI_SPACE = /[ \t\r\v\f]+/g;
const SPACE_BEFORE_PUNCT = /\s+([,.!?;:])/g;
const FILLER_TOKENS = /\b(?:um+|uh+|erm+|hmm+)\b[,\s]*/gi;
const SELF_CORRECTION_CLAUSE = /\b([^.!?\n]{1,40})\s+(?:wait no|no actually|sorry I mean)\s+/gi;

export function sentenceCase(input: string): string {
  let out = "";
  let capitalizeNext = true;
  for (const ch of input) {
    if (capitalizeNext && /[a-zA-Z]/.test(ch)) {
      out += ch.toUpperCase();
      capitalizeNext = false;
    } else {
      out += ch;
      if (ch === "." || ch === "!" || ch === "?" || ch === "\n") {
        capitalizeNext = true;
      } else if (!/\s/.test(ch) && ch !== "•") {
        capitalizeNext = false;
      }
    }
  }
  return out;
}

export function cleanText(raw: string): string {
  const collapsed = raw
    .trim()
    .replace(MULTI_SPACE, " ")
    .replace(SPACE_BEFORE_PUNCT, "$1")
    .replace(/ *\n */g, "\n");
  if (!collapsed) return "";
  return sentenceCase(collapsed);
}

function convertSpokenListToBullets(input: string): string {
  const ordinalCue =
    /(?:^|[.,;\s])((?:point|step|item|number)\s+(?:one|two|three|four|five|\d+)|(?:first|firstly|second|secondly|third|thirdly|fourth|fifth))[:, \s]+/gi;
  const matches = [...input.matchAll(ordinalCue)];
  if (matches.length < 2) return input;

  const firstIdx = matches[0]!.index ?? 0;
  const prefix = input.slice(0, firstIdx).trim().replace(/[,;]+$/, "");
  const parts: string[] = [];
  if (prefix) {
    parts.push(prefix.endsWith(":") || prefix.endsWith(".") ? prefix : `${prefix}:`);
  }

  for (let i = 0; i < matches.length; i++) {
    const m = matches[i]!;
    const start = (m.index ?? 0) + m[0].length;
    const end = i + 1 < matches.length ? (matches[i + 1]!.index ?? input.length) : input.length;
    const item = input.slice(start, end).trim().replace(/^[,;.]+|[,;.]+$/g, "");
    if (item) {
      parts.push(`• ${item}`);
    }
  }

  return parts.join("\n");
}

export function whisperFlowFormat(raw: string): string {
  let text = raw.trim();
  if (!text) return "";

  text = text
    .replace(/\s*\bnew paragraph\b[,\s]*/gi, "\n\n")
    .replace(/\s*\bnew line\b[,\s]*/gi, "\n")
    .replace(/\s*\b(?:next bullet|bullet point|add bullet)\b[:\s]*/gi, "\n• ")
    .replace(/\s+question mark\b/gi, "?")
    .replace(/\s+exclamation mark\b/gi, "!")
    .replace(/\s+comma\b/gi, ",")
    .replace(/\s+(?:period|full stop)\b/gi, ".");

  text = text.replace(FILLER_TOKENS, " ");
  text = text.replace(SELF_CORRECTION_CLAUSE, "");
  text = convertSpokenListToBullets(text);

  text = text
    .replace(MULTI_SPACE, " ")
    .replace(SPACE_BEFORE_PUNCT, "$1")
    .replace(/ *\n */g, "\n")
    .replace(/\n{3,}/g, "\n\n")
    .trim();

  if (!text) return "";
  return sentenceCase(text);
}

/**
 * Strips Markdown symbols, bullet symbols, and links so Text-to-Speech reads cleanly aloud.
 */
export function formatForSpeech(raw: string): string {
  return raw
    .replace(/```[\s\S]*?```/g, " code snippet ")
    .replace(/`([^`]+)`/g, "$1")
    .replace(/\[([^\]]+)\]\([^)]+\)/g, "$1")
    .replace(/https?:\/\/\S+/g, "")
    .replace(/^#{1,6}\s+/gm, "")
    .replace(/^\s*[-*•]\s+/gm, "")
    .replace(/[*_~>#]/g, "")
    .replace(/\n+/g, ". ")
    .replace(/\s{2,}/g, " ")
    .trim();
}
