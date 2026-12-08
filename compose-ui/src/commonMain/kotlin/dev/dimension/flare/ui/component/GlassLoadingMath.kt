package dev.dimension.flare.ui.component

internal const val PRISM_RING_MIN_SWEEP_DEGREES: Float = 52f
internal const val PRISM_RING_MAX_SWEEP_DEGREES: Float = 245f
internal const val PRISM_RING_REDUCED_MOTION_SWEEP_DEGREES: Float = 140f
internal const val PRISM_RING_DETERMINATE_MIN_SWEEP_DEGREES: Float = 16f
internal const val PRISM_RING_DETERMINATE_MAX_SWEEP_DEGREES: Float = 320f
internal const val GLASS_SHIMMER_REDUCED_MOTION_PHASE: Float = 0.5f

internal data class PrismRingArcState(
    val rotationDegrees: Float,
    val sweepDegrees: Float,
    val visible: Boolean,
)

internal data class GlassShimmerBand(
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
)

internal fun resolvePrismRingDeterminateArc(progress: Float): PrismRingArcState {
    val fraction = progress.coerceIn(0f, 1f)
    if (fraction <= 0f) {
        return PrismRingArcState(
            rotationDegrees = -90f,
            sweepDegrees = 0f,
            visible = false,
        )
    }
    val sweep = (fraction * PRISM_RING_DETERMINATE_MAX_SWEEP_DEGREES).coerceAtLeast(PRISM_RING_DETERMINATE_MIN_SWEEP_DEGREES)
    val rotation = -90f + fraction * 90f
    return PrismRingArcState(
        rotationDegrees = rotation,
        sweepDegrees = sweep,
        visible = true,
    )
}

internal fun resolvePrismRingIndeterminateArc(
    animatedRotation: Float,
    animatedSweep: Float,
    reducesMotion: Boolean,
): PrismRingArcState =
    if (reducesMotion) {
        PrismRingArcState(
            rotationDegrees = -90f,
            sweepDegrees = PRISM_RING_REDUCED_MOTION_SWEEP_DEGREES,
            visible = true,
        )
    } else {
        PrismRingArcState(
            rotationDegrees = animatedRotation - 90f,
            sweepDegrees = animatedSweep.coerceIn(PRISM_RING_MIN_SWEEP_DEGREES, PRISM_RING_MAX_SWEEP_DEGREES),
            visible = true,
        )
    }

internal fun resolveGlassShimmerPhase(
    animatedPhase: Float,
    reducesMotion: Boolean,
): Float = if (reducesMotion) GLASS_SHIMMER_REDUCED_MOTION_PHASE else animatedPhase

internal fun computeGlassShimmerBand(
    width: Float,
    height: Float,
    phase: Float,
): GlassShimmerBand? {
    if (width <= 0f || height <= 0f) return null
    val bandWidth = (width * 0.75f).coerceAtLeast(120f)
    val travel = width + height + bandWidth
    val startX = phase * travel - bandWidth
    val startY = startX * 0.35f
    return GlassShimmerBand(
        startX = startX,
        startY = startY,
        endX = startX + bandWidth,
        endY = startY + bandWidth * 0.65f,
    )
}
