import { getAiRuntimeConfig, type AiRuntimeConfig } from "@/lib/config";
import { AppError } from "@/lib/errors";
import { AnthropicProvider } from "./anthropic";
import { GeminiProvider } from "./gemini";
import { GroqLlmProvider } from "./groq";
import { OpenAiProvider } from "./openai";
import { OpenRouterProvider } from "./openrouter";
import type { LlmProvider } from "./types";

type ProviderFactory = () => LlmProvider;

const PROVIDER_REGISTRY: Record<string, ProviderFactory> = {
  gemini: () => new GeminiProvider(),
  groq: () => new GroqLlmProvider(),
  openai: () => new OpenAiProvider(),
  anthropic: () => new AnthropicProvider(),
  openrouter: () => new OpenRouterProvider(),
};

export function getSupportedProviders(): string[] {
  return Object.keys(PROVIDER_REGISTRY);
}

export function resolveProvider(providerName: string): LlmProvider {
  const normalized = providerName.trim().toLowerCase();
  const factory = PROVIDER_REGISTRY[normalized];
  if (!factory) {
    throw new AppError(
      "CONFIG_ERROR",
      500,
      `Unsupported AI_PROVIDER '${providerName}'.`
    );
  }
  return factory();
}

export function getConfiguredAiClient(): {
  provider: LlmProvider;
  config: AiRuntimeConfig;
} {
  const config = getAiRuntimeConfig();
  const provider = resolveProvider(config.provider);
  return { provider, config };
}
