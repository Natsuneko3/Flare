package dev.dimension.flare.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalView

@Composable
public actual fun currentSharedElementHostIdentity(): Any? = LocalView.current
