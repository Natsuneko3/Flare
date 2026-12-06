package dev.dimension.flare.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

@Composable
public actual fun GlassBackdropSection(
    modifier: Modifier,
    backdrop: @Composable BoxScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val sectionHazeState = rememberHazeState()
    Box(modifier = modifier) {
        Box(
            modifier =
                Modifier
                    .matchParentSize()
                    .hazeSource(sectionHazeState),
            content = backdrop,
        )
        CompositionLocalProvider(LocalSurfaceHazeState provides sectionHazeState) {
            content()
        }
    }
}
