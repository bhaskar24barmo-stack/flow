package com.whisperflow.ai.feature.floating

import android.content.Context
import com.whisperflow.ai.core.diagnostics.AppLogger
import com.whisperflow.ai.model.CharacterState
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.sin

@Serializable
data class CharacterClips(
    val idle: String = "idle",
    val listen: String = "listen",
    val think: String = "think",
    val talk: String = "talk",
    val sleep: String = "sleep",
    val walk: String = "walk",
)

@Serializable
data class CharacterEntry(
    val id: String,
    val name: String,
    val description: String = "",
    val file: String,
    val skinIndex: Int = 0,
    val jawNodeName: String = "Jaw",
    val clips: CharacterClips = CharacterClips(),
)

@Serializable
data class CharacterManifest(
    val characters: List<CharacterEntry> = emptyList(),
)

object CharacterManifestLoader {
    private const val TAG = "CharacterManifest"
    private const val MANIFEST_PATH = "characters/manifest.json"
    private val json = Json { ignoreUnknownKeys = true }

    val defaultEntry = CharacterEntry(
        id = "whisper_orb",
        name = "Whisper Orb",
        description = "Default floating assistant orb",
        file = "whisper_orb.glb",
        skinIndex = 0,
        jawNodeName = "Jaw",
    )

    fun parse(rawJson: String): List<CharacterEntry> {
        val parsed = runCatching { json.decodeFromString<CharacterManifest>(rawJson).characters }
            .getOrElse { emptyList() }
        return parsed.ifEmpty { listOf(defaultEntry) }
    }

    fun loadFromAssets(context: Context): List<CharacterEntry> = try {
        context.assets.open(MANIFEST_PATH).bufferedReader().use { reader ->
            parse(reader.readText())
        }
    } catch (e: Exception) {
        AppLogger.w(TAG, "Falling back to default 3D character manifest", e)
        listOf(defaultEntry)
    }

    fun findById(entries: List<CharacterEntry>, id: String): CharacterEntry =
        entries.firstOrNull { it.id == id } ?: entries.firstOrNull() ?: defaultEntry
}

object CharacterAnimationHelper {
    const val IDLE_FRAME_INTERVAL_NS = 41_666_666L // ~24 fps when idle
    const val ACTIVE_FRAME_INTERVAL_NS = 16_666_666L // ~60 fps when active
    const val PAUSED_FRAME_INTERVAL_NS = -1L

    fun resolveClipName(clips: CharacterClips, state: CharacterState, walking: Boolean): String = when {
        state == CharacterState.Sleeping -> clips.sleep
        state == CharacterState.Listening -> clips.listen
        state == CharacterState.Thinking -> clips.think
        state == CharacterState.Speaking -> clips.talk
        walking -> clips.walk
        else -> clips.idle
    }

    fun frameIntervalNanos(state: CharacterState, walking: Boolean, screenOff: Boolean): Long = when {
        screenOff || state == CharacterState.Sleeping -> PAUSED_FRAME_INTERVAL_NS
        state == CharacterState.Idle && !walking -> IDLE_FRAME_INTERVAL_NS
        else -> ACTIVE_FRAME_INTERVAL_NS
    }

    /**
     * Computes vertical jaw drop (in model-local Y units, <= 0f) driven by [level] during
     * listening/speaking.
     */
    fun jawOpenOffset(state: CharacterState, level: Float, timeSec: Float): Float = when (state) {
        CharacterState.Listening -> -0.055f * level.coerceIn(0f, 1f)
        CharacterState.Speaking -> {
            val pulse = abs(sin(timeSec * 12f))
            -0.06f * (0.35f + 0.65f * pulse).coerceIn(0f, 1f)
        }
        else -> 0f
    }
}
