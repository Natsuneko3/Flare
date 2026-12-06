package dev.dimension.flare.ui.component

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.ChromaticAberrationMode
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.RefractionProfile
import dev.chrisbanes.haze.glass.hazeGlass

internal const val CLEAR_GLASS_MIN_TINT_ALPHA: Float = 0.02f
internal const val CLEAR_GLASS_DEFAULT_TINT_ALPHA: Float = 0.04f
internal const val CLEAR_GLASS_DESTRUCTIVE_TINT_ALPHA: Float = 0.08f
internal const val CLEAR_GLASS_WHITE_POINT: Float = 0f
internal const val CLEAR_GLASS_REFRACTION_STRENGTH: Float = 0.85f
internal const val CLEAR_GLASS_REFRACTION_HEIGHT_FRACTION: Float = 0.22f
internal const val CLEAR_GLASS_DEPTH: Float = 0.92f
internal const val CLEAR_GLASS_REFRACTION_DETAIL_INTENSITY: Float = 0.42f
internal const val CLEAR_GLASS_CHROMATIC_ABERRATION_STRENGTH: Float = 0.22f
internal const val CLEAR_GLASS_SPECULAR_INTENSITY: Float = 0.88f
internal const val CLEAR_GLASS_AMBIENT_RESPONSE: Float = 0.22f
internal const val CLEAR_GLASS_CHROMA_MULTIPLIER: Float = 1.28f
internal const val CLEAR_GLASS_EDGE_SHADOW_ALPHA: Float = 0.24f

internal fun resolveClearGlassTint(
    tint: Color,
    dark: Boolean,
): Color =
    when {
        tint == Color.Unspecified -> {
            Color.White.copy(alpha = if (dark) 0.03f else CLEAR_GLASS_DEFAULT_TINT_ALPHA)
        }

        tint.alpha < 1f -> {
            tint.copy(alpha = tint.alpha.coerceIn(CLEAR_GLASS_MIN_TINT_ALPHA, CLEAR_GLASS_DESTRUCTIVE_TINT_ALPHA))
        }

        else -> {
            Color.White.copy(alpha = if (dark) 0.03f else CLEAR_GLASS_DEFAULT_TINT_ALPHA)
        }
    }

/** Shared Clear Liquid Glass optical treatment for controls and navigation surfaces outside their source layer. */
@OptIn(ExperimentalHazeApi::class)
@Composable
public fun Modifier.opticalGlass(
    hazeState: HazeState,
    shape: RoundedCornerShape,
    tint: Color = Color.White.copy(alpha = CLEAR_GLASS_DEFAULT_TINT_ALPHA),
    dispersion: Boolean = false,
    control: Boolean = false,
): Modifier {
    val background = MaterialTheme.colorScheme.surface
    val dark = background.luminance() < 0.5f
    val resolvedTint = resolveClearGlassTint(tint = tint, dark = dark)
    val style =
        remember(shape, resolvedTint, background, control) {
            GlassStyle.clear.then {
                shape(shape)
                backgroundColor(background)
                tint(resolvedTint)
                whitePoint(CLEAR_GLASS_WHITE_POINT)
                specularIntensity(CLEAR_GLASS_SPECULAR_INTENSITY)
                ambientResponse(CLEAR_GLASS_AMBIENT_RESPONSE)
                contrast(0f)
                chromaMultiplier(CLEAR_GLASS_CHROMA_MULTIPLIER)
                edgeShadow(Color.Black.copy(alpha = CLEAR_GLASS_EDGE_SHADOW_ALPHA))
                optics(
                    refractionStrength = CLEAR_GLASS_REFRACTION_STRENGTH,
                    refractionHeightFraction = CLEAR_GLASS_REFRACTION_HEIGHT_FRACTION,
                    refractionDisplacement = 24.dp,
                    refractionProfile = RefractionProfile.Edge(11.dp),
                    depth = CLEAR_GLASS_DEPTH,
                    blurRadius = if (control) 6.dp else 7.dp,
                    refractionDetailIntensity = CLEAR_GLASS_REFRACTION_DETAIL_INTENSITY,
                )
                chromaticAberrationStrength(CLEAR_GLASS_CHROMATIC_ABERRATION_STRENGTH)
                chromaticAberrationMode(ChromaticAberrationMode.Simple)
            }
        }
    return hazeGlass(
        input = HazeInput.Sources(hazeState),
        style = style,
        performanceMode = HazePerformanceMode.Balanced,
    ).then(
        if (dispersion) {
            Modifier.border(
                width = 0.75.dp,
                brush =
                    Brush.linearGradient(
                        0f to Color.White.copy(alpha = if (dark) 0.48f else 0.68f),
                        0.5f to Color.White.copy(alpha = 0.05f),
                        1f to Color.White.copy(alpha = if (dark) 0.22f else 0.30f),
                        start = Offset.Zero,
                        end = Offset.Infinite,
                    ),
                shape = shape,
            )
        } else {
            Modifier
        },
    )
}
