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
        "You are WhisperFlow AI's writing assistant. Return ONLY the rewritten text without quotes, preamble, or commentary. Preserve the original language unless instructed otherwise.",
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
        "You are WhisperFlow AI's summarization assistant. Produce a concise, accurate summary capturing the key points. Return ONLY the summary without preamble.",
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
        "You are WhisperFlow AI's translation assistant. Return ONLY the translated text without explanations, notes, or quotes.",
    },
    {
      role: "user",
      content: `Translate the following text ${sourceClause}to ${params.target}:\n\n${params.text}`,
    },
  ];
}
