import { OpenAiCompatibleProvider } from "./openaiCompatible";

export class OpenRouterProvider extends OpenAiCompatibleProvider {
  constructor() {
    super({
      name: "openrouter",
      endpointUrl: "https://openrouter.ai/api/v1/chat/completions",
      apiKeyEnvName: "OPENROUTER_API_KEY",
      apiKeyLabel: "OpenRouter API key",
      extraHeaders: () => {
        const referer = process.env.NEXT_PUBLIC_APP_URL?.trim();
        return {
          ...(referer ? { "HTTP-Referer": referer } : {}),
          "X-Title": "WhisperFlow AI",
        };
      },
    });
  }
}
