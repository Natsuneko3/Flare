package dev.dimension.flare.ui.component

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
internal expect fun PlatformVoiceWaveGlow(
    active: Boolean,
    modifier: Modifier = Modifier,
    level: Float? = null,
    height: Dp = 36.dp,
    content: @Composable BoxScope.() -> Unit,
)

@Composable
internal expect fun PlatformDistortionWaveOverlay(
    trigger: Any?,
    modifier: Modifier = Modifier,
    direction: GlassWaveDirection = GlassWaveDirection.Vertical,
    playOnMount: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
)
