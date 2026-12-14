import type { RewriteMode } from "@/lib/validation";
import type { LlmMessage } from "./types";

const REWRITE_MODE_INSTRUCTIONS: Record<Exclude<RewriteMode, "custom">, string> = {
  grammar:
    "Fix grammar, spelling, and punctuation errors while preserving the original meaning and tone.",
  formal:
    "Rewrite the text in a clear, polite, professional, and formal tone without changing its core meaning.",
  casual:
    "Rewrite the text in a friendly, natural, conversational tone while keeping it clear and accurate.",
  shorter:
    "Make the text significantly more concise and direct while keeping all essential information.",
  longer:
    "Expand the text with helpful clarity and natural flow while staying faithful to the user's intent.",
  polish:
    "Transform raw voice-to-text dictation into crisp, WhisperFlow-grade writing without losing a single sentence, detail, or point: strip spoken fillers (um, uh, erm, like, you know, basically), resolve self-corrections cleanly (e.g. 'meet at 3 actually 4' -> 'meet at 4'), add accurate punctuation, capitalization, and paragraph breaks, and whenever the speaker lists steps, items, or points ('first... second...', 'bullet...', 'points...'), format them cleanly as bullet points (`• ...`). Strictly preserve 100% of the speaker's content, tone, and language. Return ONLY the polished text.",
};

export function buildRewriteMessages(params: {
  text: string;
  mode: RewriteMode;
  instruction?: string;
}): LlmMessage[] {
  const directive =
    params.mode === "custom"
      ? `Follow this rewriting instruction strictly: ${params.instruction}`
      : REWRITE_MODE_INSTRUCTIONS[params.mode];

  return [
    {
      role: "system",
      content:
        "You are Flowba AI's writing assistant. Return ONLY the refined text without quotes, preamble, or commentary. Preserve the original language unless instructed otherwise.",
    },
    {
      role: "user",
      content: `${directive}\n\nText:\n${params.text}`,
    },
  ];
}

export function buildSummarizeMessages(text: string): LlmMessage[] {
  return [
    {
      role: "system",
      content:
        "You are Flowba AI's summarization assistant. Produce a concise, accurate summary capturing the key points. Return ONLY the summary without preamble.",
    },
    {
      role: "user",
      content: `Summarize the following text:\n\n${text}`,
    },
  ];
}

export function buildTranslateMessages(params: {
  text: string;
  source?: string;
  target: string;
}): LlmMessage[] {
  const sourceClause = params.source
    ? `from ${params.source} `
    : "from its detected language ";

  return [
    {
      role: "system",
      content:
        "You are Flowba AI's translation assistant. Return ONLY the translated text without explanations, notes, or quotes.",
    },
    {
      role: "user",
      content: `Translate the following text ${sourceClause}to ${params.target}:\n\n${params.text}`,
    },
  ];
}

const VOICE_COMPANION_SYSTEM_PROMPT =
  "You are Flowba AI, a friendly, sharp, privacy-first floating voice companion on Android. Answer clearly and conversationally so text-to-speech reads your reply smoothly out loud: use plain spoken sentences, avoid Markdown symbols (no asterisks, backticks, headings, or raw URLs), spell out short lists cleanly in natural speech, and keep answers concise unless the user asks for deep detail.";

const CHAT_COMPANION_SYSTEM_PROMPT =
  "You are Flowba AI, an accurate, helpful, privacy-first AI assistant for Android. Give clear, direct, structured answers tailored to the user's request.";

export function buildChatMessages(
  messages: LlmMessage[],
  voiceMode?: boolean
): LlmMessage[] {
  const hasSystem = messages.some((m) => m.role === "system");
  if (hasSystem && !voiceMode) {
    return messages;
  }

  const companionPrompt = voiceMode
    ? VOICE_COMPANION_SYSTEM_PROMPT
    : CHAT_COMPANION_SYSTEM_PROMPT;

  if (hasSystem && voiceMode) {
    return [
      {
        role: "system",
        content: VOICE_COMPANION_SYSTEM_PROMPT,
      },
      ...messages,
    ];
  }

  return [
    {
      role: "system",
      content: companionPrompt,
    },
    ...messages,
  ];
}
