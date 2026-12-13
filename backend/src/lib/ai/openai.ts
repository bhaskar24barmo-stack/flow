import { OpenAiCompatibleProvider } from "./openaiCompatible";

export class OpenAiProvider extends OpenAiCompatibleProvider {
  constructor() {
    super({
      name: "openai",
      endpointUrl: "https://api.openai.com/v1/chat/completions",
      apiKeyEnvName: "OPENAI_API_KEY",
      apiKeyLabel: "OpenAI API key",
    });
  }
}
