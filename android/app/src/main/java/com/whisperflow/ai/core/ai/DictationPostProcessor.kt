package com.whisperflow.ai.core.ai

import com.whisperflow.ai.core.diagnostics.AppLogger
import com.whisperflow.ai.core.text.TextCleaner
import com.whisperflow.ai.core.translate.TranslationManager
import com.whisperflow.ai.model.AppSettings
import com.whisperflow.ai.model.Languages
import javax.inject.Inject
import javax.inject.Singleton

data class ProcessedDictation(
    val finalText: String,
    val translatedTo: String? = null,
    val usedAiPolish: Boolean = false,
    val translateFailed: Boolean = false,
    val aiStatusNote: String? = null,
)

/**
 * Shared speech-to-text post-processing pipeline used by [com.whisperflow.ai.service.overlay.OverlayService]
 * and [com.whisperflow.ai.service.ime.WhisperInputMethodService].
 *
 * Runs on-device WhisperFlow cleanup (bullet points, fillers, punctuation, self-corrections)
 * immediately, then refines via Cloud OpenRouter (`mode = polish`) without dropping content,
 * followed by optional ML Kit / Cloud translation.
 */
@Singleton
class DictationPostProcessor @Inject constructor(
    private val aiRepository: AiRepository,
    private val translationManager: TranslationManager,
) {
    suspend fun process(
        raw: String,
        settings: AppSettings,
        onStageChanged: (String) -> Unit = {},
    ): ProcessedDictation {
        var text = TextCleaner.whisperFlowFormat(raw)
        if (text.isBlank()) {
            return ProcessedDictation(finalText = "")
        }

        var usedAiPolish = false
        var aiStatusNote: String? = null

        if (settings.aiPolishEnabled) {
            if (aiRepository.isCloudReady()) {
                if (text.length >= MIN_AI_POLISH_CHARS) {
                    onStageChanged("Polishing with Flowba AI…")
                    aiRepository.rewrite(text, RewriteMode.POLISH)
                        .onSuccess { polished ->
                            val trimmed = polished.trim()
                            if (trimmed.isNotEmpty()) {
                                text = trimmed
                                usedAiPolish = true
                            }
                        }
                        .onFailure { err ->
                            AppLogger.w(TAG, "Cloud polish failed; keeping on-device WhisperFlow formatting", err)
                            aiStatusNote = err.message ?: "Used on-device WhisperFlow formatter"
                        }
                }
            } else {
                aiStatusNote = "On-device formatter active (cloud endpoint not configured)"
            }
        }

        var translatedTo: String? = null
        var translateFailed = false

        if (settings.translateEnabled) {
            onStageChanged("Translating…")
            val sourceCode = translationManager.detect(text) ?: Languages.bySpeechTag(settings.speechLanguage).mlKitCode
            val mlResult = translationManager.translate(text, sourceCode, settings.targetLanguage)
            if (mlResult.isSuccess) {
                text = mlResult.getOrThrow()
                translatedTo = settings.targetLanguage
            } else if (aiRepository.isCloudReady()) {
                val targetLabel = Languages.targets.firstOrNull { it.mlKitCode == settings.targetLanguage }?.label
                    ?: settings.targetLanguage
                val cloudResult = aiRepository.translate(text, source = null, target = targetLabel)
                cloudResult
                    .onSuccess { translated ->
                        val trimmed = translated.trim()
                        if (trimmed.isNotEmpty()) {
                            text = trimmed
                            translatedTo = settings.targetLanguage
                        }
                    }
                    .onFailure { err ->
                        translateFailed = true
                        AppLogger.w(TAG, "Both ML Kit and cloud translation failed", err)
                    }
            } else {
                translateFailed = true
                AppLogger.w(TAG, "Translation failed offline", mlResult.exceptionOrNull())
            }
        }

        return ProcessedDictation(
            finalText = text,
            translatedTo = translatedTo,
            usedAiPolish = usedAiPolish,
            translateFailed = translateFailed,
            aiStatusNote = aiStatusNote,
        )
    }

    private companion object {
        const val TAG = "DictationPostProcessor"
        const val MIN_AI_POLISH_CHARS = 3
    }
}
