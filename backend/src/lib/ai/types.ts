export type LlmRole = "system" | "user" | "assistant";

export interface LlmMessage {
  role: LlmRole;
  content: string;
}

export interface LlmGenerateOptions {
  model: string;
  messages: LlmMessage[];
  temperature?: number;
  maxTokens?: number;
  timeoutMs: number;
  signal?: AbortSignal;
}

export interface LlmResult {
  text: string;
  tokensIn: number;
  tokensOut: number;
  model: string;
  provider: string;
}

export type LlmStreamChunk =
  | {
      type: "delta";
      text: string;
    }
  | {
      type: "done";
      tokensIn: number;
      tokensOut: number;
    };

export interface LlmProvider {
  readonly name: string;
  generate(options: LlmGenerateOptions): Promise<LlmResult>;
  stream(options: LlmGenerateOptions): AsyncIterable<LlmStreamChunk>;
}
