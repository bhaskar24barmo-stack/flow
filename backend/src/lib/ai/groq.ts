import { OpenAiCompatibleProvider } from "./openaiCompatible";

/**
 * Groq OpenAI-compatible Chat Completions provider (uses `GROQ_API_KEY` server-side).
 */
export class GroqLlmProvider extends OpenAiCompatibleProvider {
  constructor() {
    super({
      name: "groq",
      endpointUrl: "https://api.groq.com/openai/v1/chat/completions",
      apiKeyEnvName: "GROQ_API_KEY",
      apiKeyLabel: "Groq API key",
    });
  }
}
