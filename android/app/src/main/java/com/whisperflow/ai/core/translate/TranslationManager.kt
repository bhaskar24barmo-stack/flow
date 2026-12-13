package com.whisperflow.ai.core.translate

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/** On-device language detection + translation (ML Kit). Models download once, then work offline. */
@Singleton
class TranslationManager @Inject constructor() {
    private val identifier by lazy { LanguageIdentification.getClient() }
    private val translators = mutableMapOf<String, Translator>()

    /** Returns a base language code like "hi" or null if undetermined. */
    suspend fun detect(text: String): String? = try {
        val code = identifier.identifyLanguage(text).await()
        if (code == "und") null else code.substringBefore('-')
    } catch (e: Exception) {
        null
    }

    suspend fun translate(text: String, source: String, target: String): Result<String> = runCatching {
        if (source == target) return@runCatching text
        val translator = translators.getOrPut("$source>$target") {
            Translation.getClient(
                TranslatorOptions.Builder()
                    .setSourceLanguage(source)
                    .setTargetLanguage(target)
                    .build()
            )
        }
        translator.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
        translator.translate(text).await()
    }
}
