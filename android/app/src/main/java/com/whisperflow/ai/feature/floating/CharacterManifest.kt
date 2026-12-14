package com.whisperflow.ai.feature.floating

import android.content.Context
import com.whisperflow.ai.core.diagnostics.AppLogger
import com.whisperflow.ai.model.CharacterState
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.sin

enum class CreatureArchetype(val key: String) {
    BOY("boy"),
    GIRL("girl"),
    JELLY("jelly"),
    CAT("cat"),
    FOX("fox"),
    OWL("owl"),
    ORB("orb");

    companion object {
        fun fromKey(key: String?): CreatureArchetype =
            entries.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) } ?: BOY
    }
}

enum class CharacterActivity {
    AUTO,
    STAND,
    SIT,
    RUN,
    WAVE,
    HOP,
}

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
    val archetype: String = "jelly",
    val file: String = "whisper_orb.glb",
    val skinIndex: Int = 1,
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
        id = "kai_boy",
        name = "Kai (Boy)",
        description = "Playful companion boy who sits, runs across the screen, waves, and talks with lip-sync.",
        archetype = CreatureArchetype.BOY.key,
        file = "whisper_orb.glb",
        skinIndex = 0,
        jawNodeName = "Jaw",
    )

    val builtInFallbacks: List<CharacterEntry> = listOf(
        defaultEntry,
        CharacterEntry(
            id = "hana_girl",
            name = "Hana (Girl)",
            description = "Energetic companion girl with twin ribbons who sits, jogs, waves, and chats.",
            archetype = CreatureArchetype.GIRL.key,
            file = "whisper_orb.glb",
            skinIndex = 4,
        ),
        CharacterEntry(
            id = "mochi_jelly",
            name = "Mochi Jelly",
            description = "Squishy translucent jelly blob that bounces and roams smoothly.",
            archetype = CreatureArchetype.JELLY.key,
            file = "whisper_orb.glb",
            skinIndex = 1,
        ),
        CharacterEntry(
            id = "neko_cat",
            name = "Neko Cat",
            description = "Playful pocket cat with twitching ears, whiskers, and swishing tail.",
            archetype = CreatureArchetype.CAT.key,
            file = "whisper_orb.glb",
            skinIndex = 2,
        ),
        CharacterEntry(
            id = "kitsune_fox",
            name = "Kitsune Fox",
            description = "Alert fox spirit with tufted cheeks and fluffy tail.",
            archetype = CreatureArchetype.FOX.key,
            file = "whisper_orb.glb",
            skinIndex = 5,
        ),
        CharacterEntry(
            id = "night_owl",
            name = "Night Owl",
            description = "Wise starlight owl with flapping wings and luminous eyes.",
            archetype = CreatureArchetype.OWL.key,
            file = "whisper_orb.glb",
            skinIndex = 0,
        ),
        CharacterEntry(
            id = "whisper_orb",
            name = "Flowba Orb",
            description = "Minimalist 3D Filament GLB / holographic synth orb.",
            archetype = CreatureArchetype.ORB.key,
            file = "whisper_orb.glb",
            skinIndex = 0,
        ),
    )

    fun parse(rawJson: String): List<CharacterEntry> {
        val parsed = runCatching { json.decodeFromString<CharacterManifest>(rawJson).characters }
            .getOrElse { emptyList() }
        return parsed.ifEmpty { builtInFallbacks }
    }

    fun loadFromAssets(context: Context): List<CharacterEntry> = try {
        context.assets.open(MANIFEST_PATH).bufferedReader().use { reader ->
            parse(reader.readText())
        }
    } catch (e: Exception) {
        AppLogger.w(TAG, "Falling back to built-in creature manifest", e)
        builtInFallbacks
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
