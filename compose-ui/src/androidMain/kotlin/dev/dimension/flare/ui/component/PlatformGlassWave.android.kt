package dev.dimension.flare.ui.component

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp

@Composable
internal actual fun PlatformVoiceWaveGlow(
    active: Boolean,
    modifier: Modifier,
    level: Float?,
    height: Dp,
    content: @Composable BoxScope.() -> Unit,
) {
    GlassVoiceWaveGlow(
        active = active,
        modifier = modifier,
        level = level,
        height = height,
        content = content,
    )
}

@Composable
internal actual fun PlatformDistortionWaveOverlay(
    trigger: Any?,
    modifier: Modifier,
    direction: GlassWaveDirection,
    playOnMount: Boolean,
    content: @Composable BoxScope.() -> Unit,
) {
    GlassDistortionWaveOverlay(
        trigger = trigger,
        modifier = modifier,
        direction = direction,
        playOnMount = playOnMount,
        content = content,
    )
}
