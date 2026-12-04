package dev.dimension.flare.ui.component.platform

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import dev.dimension.flare.ui.component.TintedGlassButton

// Android callers can customize padding without changing the shared button signatures.
@Composable
internal actual fun PlatformButton(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    content: @Composable RowScope.() -> Unit,
) = PlatformButton(onClick, modifier, enabled, ButtonDefaults.ContentPadding, content)

@Composable
public fun PlatformButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    TintedGlassButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        color = lerp(colors.primary, colors.primaryContainer, 0.14f),
        contentColor = colors.onPrimary,
        contentPadding = contentPadding,
        elevation = 3.dp,
        content = content,
    )
}

@Composable
internal actual fun PlatformFilledTonalButton(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    content: @Composable RowScope.() -> Unit,
) = PlatformFilledTonalButton(onClick, modifier, enabled, ButtonDefaults.ContentPadding, content)

@Composable
public fun PlatformFilledTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    TintedGlassButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        color = lerp(colors.secondaryContainer, colors.surface, 0.20f),
        contentColor = colors.onSecondaryContainer,
        contentPadding = contentPadding,
        content = content,
    )
}

@Composable
internal actual fun PlatformOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    content: @Composable RowScope.() -> Unit,
) = PlatformOutlinedButton(onClick, modifier, enabled, ButtonDefaults.ContentPadding, content)

@Composable
public fun PlatformOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    TintedGlassButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        color = lerp(colors.surface, colors.surfaceContainerHighest, 0.18f),
        contentColor = colors.onSurface,
        contentPadding = contentPadding,
        borderWidth = 0.85.dp,
        content = content,
    )
}

@Composable
internal actual fun PlatformErrorButton(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    content: @Composable RowScope.() -> Unit,
) = PlatformErrorButton(onClick, modifier, enabled, ButtonDefaults.ContentPadding, content)

@Composable
public fun PlatformErrorButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    TintedGlassButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        color = lerp(colors.errorContainer, colors.error, 0.18f),
        contentColor = colors.onErrorContainer,
        contentPadding = contentPadding,
        content = content,
    )
}

@Composable
internal actual fun PlatformTextButton(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    content: @Composable RowScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    TextButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        interactionSource = interactionSource,
        colors = ButtonDefaults.textButtonColors(containerColor = pressHalo(pressed && enabled)),
        content = content,
    )
}

@Composable
internal actual fun PlatformIconButton(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    IconButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        interactionSource = interactionSource,
        colors = IconButtonDefaults.iconButtonColors(containerColor = pressHalo(pressed && enabled)),
        content = content,
    )
}

@Composable
private fun pressHalo(pressed: Boolean): Color = if (pressed) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f) else Color.Transparent
