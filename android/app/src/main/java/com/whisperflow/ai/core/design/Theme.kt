package com.whisperflow.ai.core.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val WfBlack = Color(0xFF0B0614)
val WfPurple = Color(0xFF1A0B33)
val WfViolet = Color(0xFF8B5CF6)
val WfBlue = Color(0xFF38BDF8)

private val DarkScheme = darkColorScheme(
    primary = WfViolet,
    onPrimary = Color.White,
    secondary = WfBlue,
    onSecondary = Color(0xFF04121C),
    background = WfBlack,
    onBackground = Color(0xFFEDE9FE),
    surface = Color(0xFF150C24),
    onSurface = Color(0xFFEDE9FE),
    surfaceVariant = Color(0xFF1E1233),
    onSurfaceVariant = Color(0xFFB8A9D9),
    error = Color(0xFFFF6B8A),
)

@Composable
fun WhisperFlowTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkScheme, content = content)
}

/** Frosted "glass" card used across the dashboard. */
@Composable
fun GlassCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0x22FFFFFF), Color(0x0DFFFFFF))))
            .border(1.dp, Color(0x33A78BFA), shape)
            .padding(16.dp),
        content = content,
    )
}
