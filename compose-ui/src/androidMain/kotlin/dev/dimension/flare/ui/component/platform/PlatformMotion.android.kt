package dev.dimension.flare.ui.component.platform

import androidx.compose.runtime.Composable
import dev.dimension.flare.ui.component.glassReducesMotion

@Composable
internal actual fun platformReducesMotion(): Boolean = glassReducesMotion()
