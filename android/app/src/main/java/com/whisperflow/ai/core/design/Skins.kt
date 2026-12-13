package com.whisperflow.ai.core.design

import androidx.compose.ui.graphics.Color

data class Skin(
    val name: String,
    val primary: Color,
    val secondary: Color,
    val glow: Color,
    val eye: Color,
    val accent: Color = Color(0xFFF472B6),
)

object Skins {
    val all = listOf(
        Skin("Violet Aura", Color(0xFF8B5CF6), Color(0xFF3B1D8F), Color(0xFF7C3AED), Color(0xFF7DD3FC), Color(0xFFF472B6)),
        Skin("Electric Jelly", Color(0xFF38BDF8), Color(0xFF312E81), Color(0xFF60A5FA), Color(0xFFE0F2FE), Color(0xFFA78BFA)),
        Skin("Sakura Neko", Color(0xFFF472B6), Color(0xFF701A75), Color(0xFFFB7185), Color(0xFFFFF1F2), Color(0xFFFDE68A)),
        Skin("Mint Slime", Color(0xFF34D399), Color(0xFF065F46), Color(0xFF6EE7B7), Color(0xFFECFDF5), Color(0xFF38BDF8)),
        Skin("Peach Mochi", Color(0xFFFB923C), Color(0xFF9A3412), Color(0xFFFDBA74), Color(0xFFFFF7ED), Color(0xFFF472B6)),
        Skin("Kitsune Ember", Color(0xFFF97316), Color(0xFF7C2D12), Color(0xFFFBBF24), Color(0xFFFEF3C7), Color(0xFFFEF2F2)),
        Skin("Starlight", Color(0xFF6366F1), Color(0xFF1E1B4B), Color(0xFFFBBF24), Color(0xFFFEF9C3), Color(0xFF38BDF8)),
    )

    fun get(index: Int): Skin = all[index.coerceIn(0, all.lastIndex)]
}
