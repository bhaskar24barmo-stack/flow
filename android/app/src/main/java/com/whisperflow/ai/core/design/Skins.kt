package com.whisperflow.ai.core.design

import androidx.compose.ui.graphics.Color

data class Skin(
    val name: String,
    val primary: Color,
    val secondary: Color,
    val glow: Color,
    val eye: Color,
)

object Skins {
    val all = listOf(
        Skin("Violet", Color(0xFF8B5CF6), Color(0xFF3B1D8F), Color(0xFF7C3AED), Color(0xFF7DD3FC)),
        Skin("Electric", Color(0xFF3B82F6), Color(0xFF1E3A8A), Color(0xFF38BDF8), Color(0xFFE0F2FE)),
        Skin("Neon", Color(0xFFEC4899), Color(0xFF831843), Color(0xFFF472B6), Color(0xFFFDE68A)),
        Skin("Mint", Color(0xFF10B981), Color(0xFF064E3B), Color(0xFF34D399), Color(0xFFECFDF5)),
    )

    fun get(index: Int): Skin = all[index.coerceIn(0, all.lastIndex)]
}
