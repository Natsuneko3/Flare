package dev.dimension.flare.ui.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import dev.dimension.flare.ui.component.platform.platformReducesMotion

private const val SHIMMER_DURATION_MS = 1550
private val SkeletonCardShape = RoundedCornerShape(16.dp)
private val SkeletonMediaShape = RoundedCornerShape(12.dp)
private val SkeletonLineShape = RoundedCornerShape(6.dp)
private val SkeletonPillShape = RoundedCornerShape(999.dp)

private val LightCardFill = Color.White.copy(alpha = 0.54f)
private val LightCardBorder = Color.White.copy(alpha = 0.65f)
private val DarkCardFill = Color.White.copy(alpha = 0.08f)
private val DarkCardBorder = Color.White.copy(alpha = 0.14f)

private val LightBoneBase = Color(0xFF788296).copy(alpha = 0.16f)
private val DarkBoneBase = Color.White.copy(alpha = 0.10f)

private val LightShimmerColors =
    listOf(
        Color.Transparent,
        Color.White.copy(alpha = 0.55f),
        Color(0xFFBAE6FD).copy(alpha = 0.35f),
        Color.Transparent,
    )

private val DarkShimmerColors =
    listOf(
        Color.Transparent,
        Color.White.copy(alpha = 0.22f),
        Color(0xFF7DD3FC).copy(alpha = 0.18f),
        Color.Transparent,
    )

@Composable
public fun rememberGlassShimmerPhase(): State<Float> {
    if (platformReducesMotion()) {
        return remember { mutableFloatStateOf(GLASS_SHIMMER_REDUCED_MOTION_PHASE) }
    }
    val transition = rememberInfiniteTransition(label = "GlassShimmerPhase")
    return transition.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.6f,
        animationSpec =
            infiniteRepeatable(
                animation = tween(durationMillis = SHIMMER_DURATION_MS, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
        label = "GlassShimmerOffset",
    )
}

@Composable
public fun GlassSkeletonBox(
    modifier: Modifier = Modifier,
    shape: Shape = SkeletonLineShape,
    phase: () -> Float = { GLASS_SHIMMER_REDUCED_MOTION_PHASE },
) {
    val isDark = isSystemInDarkTheme()
    val reducesMotion = platformReducesMotion()
    val baseColor = if (isDark) DarkBoneBase else LightBoneBase
    val shimmerColors = if (isDark) DarkShimmerColors else LightShimmerColors

    Box(
        modifier =
            modifier
                .clip(shape)
                .background(baseColor)
                .drawWithCache {
                    onDrawWithContent {
                        drawContent()
                        if (!reducesMotion) {
                            val currentPhase = resolveGlassShimmerPhase(phase(), reducesMotion = false)
                            val band = computeGlassShimmerBand(size.width, size.height, currentPhase)
                            if (band != null) {
                                val brush =
                                    Brush.linearGradient(
                                        colors = shimmerColors,
                                        start = Offset(band.startX, band.startY),
                                        end = Offset(band.endX, band.endY),
                                    )
                                drawRect(brush = brush)
                            }
                        }
                    }
                },
    )
}

@Composable
private fun GlassSkeletonCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val isDark = isSystemInDarkTheme()
    val fillColor = if (isDark) DarkCardFill else LightCardFill
    val borderColor = if (isDark) DarkCardBorder else LightCardBorder

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(SkeletonCardShape)
                .background(fillColor)
                .border(BorderStroke(1.dp, borderColor), SkeletonCardShape)
                .padding(contentPadding),
        content = content,
    )
}

@Composable
public fun GlassTimelineSkeletonList(
    modifier: Modifier = Modifier,
    itemCount: Int = 5,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
) {
    val phaseState = rememberGlassShimmerPhase()
    val phaseProvider = { phaseState.value }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        repeat(itemCount) { index ->
            GlassTimelineSkeletonItem(
                phase = phaseProvider,
                showMedia = index % 2 == 1,
            )
        }
    }
}

@Composable
public fun GlassTimelineSkeletonItem(
    modifier: Modifier = Modifier,
    phase: () -> Float = { GLASS_SHIMMER_REDUCED_MOTION_PHASE },
    showMedia: Boolean = false,
) {
    GlassSkeletonCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlassSkeletonBox(
                modifier = Modifier.size(42.dp),
                shape = CircleShape,
                phase = phase,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                GlassSkeletonBox(
                    modifier =
                        Modifier
                            .fillMaxWidth(0.45f)
                            .height(14.dp),
                    phase = phase,
                )
                GlassSkeletonBox(
                    modifier =
                        Modifier
                            .fillMaxWidth(0.3f)
                            .height(11.dp),
                    phase = phase,
                )
            }
            GlassSkeletonBox(
                modifier =
                    Modifier
                        .width(34.dp)
                        .height(11.dp),
                phase = phase,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassSkeletonBox(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(13.dp),
                phase = phase,
            )
            GlassSkeletonBox(
                modifier =
                    Modifier
                        .fillMaxWidth(0.88f)
                        .height(13.dp),
                phase = phase,
            )
            GlassSkeletonBox(
                modifier =
                    Modifier
                        .fillMaxWidth(0.62f)
                        .height(13.dp),
                phase = phase,
            )
        }

        if (showMedia) {
            Spacer(modifier = Modifier.height(12.dp))
            GlassSkeletonBox(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(168.dp),
                shape = SkeletonMediaShape,
                phase = phase,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(4) {
                GlassSkeletonBox(
                    modifier =
                        Modifier
                            .width(44.dp)
                            .height(14.dp),
                    shape = SkeletonPillShape,
                    phase = phase,
                )
            }
        }
    }
}

@Composable
public fun GlassProfileHeaderSkeleton(modifier: Modifier = Modifier) {
    val phaseState = rememberGlassShimmerPhase()
    val phaseProvider = { phaseState.value }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GlassSkeletonCard(contentPadding = PaddingValues(0.dp)) {
            GlassSkeletonBox(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(136.dp),
                shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
                phase = phaseProvider,
            )
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassSkeletonBox(
                        modifier = Modifier.size(72.dp),
                        shape = CircleShape,
                        phase = phaseProvider,
                    )
                    GlassSkeletonBox(
                        modifier =
                            Modifier
                                .width(104.dp)
                                .height(34.dp),
                        shape = SkeletonPillShape,
                        phase = phaseProvider,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    GlassSkeletonBox(
                        modifier =
                            Modifier
                                .fillMaxWidth(0.52f)
                                .height(18.dp),
                        phase = phaseProvider,
                    )
                    GlassSkeletonBox(
                        modifier =
                            Modifier
                                .fillMaxWidth(0.36f)
                                .height(13.dp),
                        phase = phaseProvider,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    GlassSkeletonBox(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(13.dp),
                        phase = phaseProvider,
                    )
                    GlassSkeletonBox(
                        modifier =
                            Modifier
                                .fillMaxWidth(0.76f)
                                .height(13.dp),
                        phase = phaseProvider,
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(3) {
                        GlassSkeletonBox(
                            modifier =
                                Modifier
                                    .width(68.dp)
                                    .height(14.dp),
                            shape = SkeletonPillShape,
                            phase = phaseProvider,
                        )
                    }
                }
            }
        }
    }
}

@Composable
public fun GlassDetailSkeleton(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(16.dp),
) {
    val phaseState = rememberGlassShimmerPhase()
    val phaseProvider = { phaseState.value }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GlassSkeletonCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GlassSkeletonBox(
                    modifier = Modifier.size(48.dp),
                    shape = CircleShape,
                    phase = phaseProvider,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GlassSkeletonBox(
                        modifier =
                            Modifier
                                .fillMaxWidth(0.5f)
                                .height(15.dp),
                        phase = phaseProvider,
                    )
                    GlassSkeletonBox(
                        modifier =
                            Modifier
                                .fillMaxWidth(0.35f)
                                .height(12.dp),
                        phase = phaseProvider,
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                GlassSkeletonBox(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(15.dp),
                    phase = phaseProvider,
                )
                GlassSkeletonBox(
                    modifier =
                        Modifier
                            .fillMaxWidth(0.94f)
                            .height(15.dp),
                    phase = phaseProvider,
                )
                GlassSkeletonBox(
                    modifier =
                        Modifier
                            .fillMaxWidth(0.78f)
                            .height(15.dp),
                    phase = phaseProvider,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            GlassSkeletonBox(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(210.dp),
                shape = SkeletonMediaShape,
                phase = phaseProvider,
            )

            Spacer(modifier = Modifier.height(14.dp))

            GlassSkeletonBox(
                modifier =
                    Modifier
                        .fillMaxWidth(0.42f)
                        .height(12.dp),
                phase = phaseProvider,
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                repeat(4) {
                    GlassSkeletonBox(
                        modifier =
                            Modifier
                                .width(52.dp)
                                .height(16.dp),
                        shape = SkeletonPillShape,
                        phase = phaseProvider,
                    )
                }
            }
        }

        repeat(2) {
            GlassTimelineSkeletonItem(
                phase = phaseProvider,
                showMedia = false,
            )
        }
    }
}
