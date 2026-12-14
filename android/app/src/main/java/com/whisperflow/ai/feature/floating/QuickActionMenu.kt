package com.whisperflow.ai.feature.floating

import androidx.compose.runtime.Composable
import com.whisperflow.ai.core.design.Skin
import com.whisperflow.ai.core.design.Skins

/**
 * Compatibility wrapper preserving [QuickActionMenu] while rendering the compact [RadialControlRing].
 */
@Composable
fun QuickActionMenu(
    isSignedIn: Boolean = true,
    hasAccessibilityFeatures: Boolean = true,
    voiceRepliesEnabled: Boolean = true,
    roamingEnabled: Boolean = true,
    useGroqWhisper: Boolean = true,
    anchoredRightEdge: Boolean = true,
    characterEntry: CharacterEntry = CharacterManifestLoader.defaultEntry,
    skin: Skin = Skins.get(1),
    onTalk: () -> Unit = {},
    onDictate: () -> Unit,
    onBullets: () -> Unit = {},
    onRewrite: () -> Unit,
    onTranslate: () -> Unit = {},
    onSummarize: () -> Unit = {},
    onScreenAi: () -> Unit = {},
    onCommand: () -> Unit,
    onToggleVoiceReplies: () -> Unit = {},
    onToggleRoam: () -> Unit = {},
    onToggleSpeechEngine: () -> Unit = {},
    onMinimize: () -> Unit = {},
    onOpenApp: () -> Unit,
    onDismiss: () -> Unit,
) {
    RadialControlRing(
        isSignedIn = isSignedIn,
        hasAccessibilityFeatures = hasAccessibilityFeatures,
        voiceRepliesEnabled = voiceRepliesEnabled,
        roamingEnabled = roamingEnabled,
        useGroqWhisper = useGroqWhisper,
        anchoredRightEdge = anchoredRightEdge,
        characterEntry = characterEntry,
        skin = skin,
        onTalk = onTalk,
        onDictate = onDictate,
        onBullets = onBullets,
        onRewrite = onRewrite,
        onTranslate = onTranslate,
        onSummarize = onSummarize,
        onScreenAi = onScreenAi,
        onCommand = onCommand,
        onToggleVoiceReplies = onToggleVoiceReplies,
        onToggleRoam = onToggleRoam,
        onToggleSpeechEngine = onToggleSpeechEngine,
        onMinimize = onMinimize,
        onOpenApp = onOpenApp,
        onDismiss = onDismiss,
    )
}
