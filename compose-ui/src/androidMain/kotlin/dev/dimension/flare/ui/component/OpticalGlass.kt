package dev.dimension.flare.ui.component

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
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

/** Shared optical treatment for controls and navigation surfaces outside their source layer. */
@OptIn(ExperimentalHazeApi::class)
@Composable
public fun Modifier.opticalGlass(
    hazeState: HazeState,
    shape: RoundedCornerShape,
    tint: Color = MaterialTheme.colorScheme.surface,
    dispersion: Boolean = false,
    control: Boolean = false,
): Modifier {
    val background = MaterialTheme.colorScheme.surface
    val dark = background.luminance() < 0.5f
    val style =
        remember(shape, tint, background, dark, dispersion, control) {
            GlassStyle.regular.then {
                shape(shape)
                backgroundColor(background)
                tint(
                    tint.copy(
                        alpha =
                            if (dispersion) {
                                if (dark) 0.22f else 0.30f
                            } else {
                                if (dark) 0.30f else 0.44f
                            },
                    ),
                )
                // Follow the app's theme, including an override of the system appearance.
                whitePoint(if (dark) -0.14f else 0.38f)
                specularIntensity(if (dark) 0.46f else 0.58f)
                ambientResponse(if (dark) 0.12f else 0.18f)
                contrast(if (dark) 0.06f else 0f)
                chromaMultiplier(if (dark) 1.15f else 1.55f)
                edgeShadow(Color.Black.copy(alpha = if (dark) 0.36f else 0.16f))
                if (dispersion || control) {
                    // Keep the center diffuse and concentrate the RGB split at the glass edge.
                    optics(
                        refractionStrength = 0.78f,
                        refractionHeightFraction = 0.16f,
                        refractionDisplacement = if (control) 16.dp else 34.dp,
                        refractionProfile = RefractionProfile.Edge(if (control) 10.dp else 26.dp),
                        depth = 0.85f,
                        blurRadius = if (control) 14.dp else 26.dp,
                        refractionDetailIntensity = 0f,
                    )
                }
                chromaticAberrationStrength(
                    if (dispersion) {
                        0.20f
                    } else if (control) {
                        0.10f
                    } else {
                        0f
                    },
                )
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
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (dark) 0.34f else 0.62f),
                            Color.White.copy(alpha = if (dark) 0.10f else 0.20f),
                            Color.White.copy(alpha = if (dark) 0.18f else 0.32f),
                        ),
                    ),
                shape = shape,
            )
        } else {
            Modifier
        },
    )
}
