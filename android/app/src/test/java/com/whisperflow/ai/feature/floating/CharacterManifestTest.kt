package com.whisperflow.ai.feature.floating

import com.whisperflow.ai.model.CharacterState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CharacterManifestTest {

    @Test
    fun parsesManifestAndFallsBackOnInvalidJson() {
        val raw = """
            {
              "characters": [
                {
                  "id": "astro",
                  "name": "Astro Bot",
                  "file": "astro.glb",
                  "skinIndex": 2,
                  "jawNodeName": "Mouth",
                  "clips": {
                    "idle": "stand",
                    "listen": "ear_up",
                    "think": "ponder",
                    "talk": "speak",
                    "sleep": "nap",
                    "walk": "stride"
                  }
                }
              ]
            }
        """.trimIndent()
        val parsed = CharacterManifestLoader.parse(raw)
        assertEquals(1, parsed.size)
        assertEquals("astro", parsed[0].id)
        assertEquals("Mouth", parsed[0].jawNodeName)
        assertEquals("stride", parsed[0].clips.walk)

        val fallback = CharacterManifestLoader.parse("{bad json")
        assertEquals(7, fallback.size)
        assertEquals("kai_boy", fallback[0].id)
        assertEquals("hana_girl", fallback[1].id)
        assertEquals(CreatureArchetype.BOY, CreatureArchetype.fromKey(fallback[0].archetype))
        assertEquals(CreatureArchetype.GIRL, CreatureArchetype.fromKey(fallback[1].archetype))
    }

    @Test
    fun resolvesClipsAndFrameIntervals() {
        val clips = CharacterClips()
        assertEquals("idle", CharacterAnimationHelper.resolveClipName(clips, CharacterState.Idle, walking = false))
        assertEquals("walk", CharacterAnimationHelper.resolveClipName(clips, CharacterState.Idle, walking = true))
        assertEquals("listen", CharacterAnimationHelper.resolveClipName(clips, CharacterState.Listening, walking = false))
        assertEquals("think", CharacterAnimationHelper.resolveClipName(clips, CharacterState.Thinking, walking = false))
        assertEquals("talk", CharacterAnimationHelper.resolveClipName(clips, CharacterState.Speaking, walking = false))
        assertEquals("sleep", CharacterAnimationHelper.resolveClipName(clips, CharacterState.Sleeping, walking = false))

        assertEquals(
            CharacterAnimationHelper.PAUSED_FRAME_INTERVAL_NS,
            CharacterAnimationHelper.frameIntervalNanos(CharacterState.Sleeping, walking = false, screenOff = false),
        )
        assertEquals(
            CharacterAnimationHelper.PAUSED_FRAME_INTERVAL_NS,
            CharacterAnimationHelper.frameIntervalNanos(CharacterState.Idle, walking = false, screenOff = true),
        )
        assertEquals(
            CharacterAnimationHelper.IDLE_FRAME_INTERVAL_NS,
            CharacterAnimationHelper.frameIntervalNanos(CharacterState.Idle, walking = false, screenOff = false),
        )
        assertEquals(
            CharacterAnimationHelper.ACTIVE_FRAME_INTERVAL_NS,
            CharacterAnimationHelper.frameIntervalNanos(CharacterState.Listening, walking = false, screenOff = false),
        )
    }

    @Test
    fun jawOpenOffsetRespondsToListeningAndSpeaking() {
        assertEquals(0f, CharacterAnimationHelper.jawOpenOffset(CharacterState.Idle, 0.8f, 1.0f), 0.0001f)
        val listenDrop = CharacterAnimationHelper.jawOpenOffset(CharacterState.Listening, 0.9f, 0.5f)
        assertTrue(listenDrop < -0.04f)
        val speakDrop = CharacterAnimationHelper.jawOpenOffset(CharacterState.Speaking, 0f, 0.1f)
        assertTrue(speakDrop < 0f)
    }
}
