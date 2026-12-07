package dev.dimension.flare.ui.component

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp

@ExperimentalMaterial3Api
@Composable
fun FlareTopAppBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    expandedHeight: Dp = TopAppBarDefaults.TopAppBarExpandedHeight,
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
    colors: TopAppBarColors =
        TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            scrolledContainerColor = Color.Transparent,
            actionIconContentColor = MaterialTheme.colorScheme.primary,
        ),
    scrollBehavior: TopAppBarScrollBehavior? = null,
    scrimColor: Color = MaterialTheme.colorScheme.background,
    scrimFraction: Float? = null,
) {
    androidx.compose.material3.TopAppBar(
        title = title,
        modifier =
            modifier.transparentTopBarLegibilityScrim(
                colors = colors,
                scrimColor = scrimColor,
                scrollBehavior = scrollBehavior,
                scrimFraction = scrimFraction,
            ),
        navigationIcon = navigationIcon,
        actions = { GlassCohesionScope { actions() } },
        expandedHeight = expandedHeight,
        windowInsets = WindowInsets(),
        colors = colors,
        scrollBehavior = scrollBehavior,
        contentPadding = windowInsets.asPaddingValues(),
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FlareLargeFlexibleTopAppBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: (@Composable () -> Unit)? = null,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    titleHorizontalAlignment: Alignment.Horizontal = Alignment.Start,
    collapsedHeight: Dp = TopAppBarDefaults.LargeAppBarCollapsedHeight,
    expandedHeight: Dp =
        if (subtitle != null) {
            TopAppBarDefaults.LargeFlexibleAppBarWithSubtitleExpandedHeight
        } else {
            TopAppBarDefaults.LargeFlexibleAppBarWithoutSubtitleExpandedHeight
        },
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
    colors: TopAppBarColors =
        TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            scrolledContainerColor = Color.Transparent,
            actionIconContentColor = MaterialTheme.colorScheme.primary,
        ),
    scrollBehavior: TopAppBarScrollBehavior? = null,
    scrimColor: Color = MaterialTheme.colorScheme.background,
    scrimFraction: Float? = null,
) {
    androidx.compose.material3.LargeFlexibleTopAppBar(
        title = title,
        modifier =
            modifier.transparentTopBarLegibilityScrim(
                colors = colors,
                scrimColor = scrimColor,
                scrollBehavior = scrollBehavior,
                scrimFraction = scrimFraction,
            ),
        subtitle = subtitle,
        navigationIcon = navigationIcon,
        actions = { GlassCohesionScope { actions() } },
        titleHorizontalAlignment = titleHorizontalAlignment,
        collapsedHeight = collapsedHeight,
        expandedHeight = expandedHeight,
        windowInsets = windowInsets,
        colors = colors,
        scrollBehavior = scrollBehavior,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
private fun Modifier.transparentTopBarLegibilityScrim(
    colors: TopAppBarColors,
    scrimColor: Color,
    scrollBehavior: TopAppBarScrollBehavior?,
    scrimFraction: Float?,
): Modifier {
    if (colors.containerColor != Color.Transparent || colors.scrolledContainerColor != Color.Transparent) {
        return this
    }
    return drawBehind {
        val rawFraction =
            scrimFraction
                ?: scrollBehavior?.let { maxOf(it.state.overlappedFraction, it.state.collapsedFraction) }
                ?: 1f
        val strength = rawFraction.coerceIn(0.25f, 1f)
        drawRect(
            brush =
                Brush.verticalGradient(
                    0f to scrimColor.copy(alpha = 0.72f * strength),
                    0.62f to scrimColor.copy(alpha = 0.32f * strength),
                    1f to Color.Transparent,
                ),
        )
    }
}
