@file:OptIn(ExperimentalSharedTransitionApi::class)

package dev.dimension.flare.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

public const val MEDIA_SHARED_TRANSITION_DURATION_MS: Int = 400

public val MediaSharedElementEasing: Easing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)

public val MediaSharedElementBoundsTransform: BoundsTransform =
    BoundsTransform { _, _ ->
        tween(
            durationMillis = MEDIA_SHARED_TRANSITION_DURATION_MS,
            easing = MediaSharedElementEasing,
        )
    }

private val MediaSharedElementSnapBoundsTransform: BoundsTransform =
    BoundsTransform { _, _ ->
        snap()
    }

public val LocalSharedTransitionScope: ProvidableCompositionLocal<SharedTransitionScope?> =
    compositionLocalOf { null }

public val LocalSharedElementAnimatedVisibilityScope: ProvidableCompositionLocal<AnimatedVisibilityScope?> =
    compositionLocalOf { null }

public val LocalMediaSharedElementCoordinator: ProvidableCompositionLocal<MediaSharedElementCoordinator?> =
    compositionLocalOf { null }

public val LocalSharedElementHostIdentity: ProvidableCompositionLocal<Any?> =
    compositionLocalOf { null }

@Composable
public fun WithoutMediaSharedElement(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalSharedTransitionScope provides null,
        LocalSharedElementAnimatedVisibilityScope provides null,
        LocalMediaSharedElementCoordinator provides null,
        LocalSharedElementHostIdentity provides null,
        content = content,
    )
}

@Stable
public class MediaSharedElementCoordinator {
    public var activeKey: MediaSharedElementKey? by mutableStateOf(null)
        private set

    public var isViewerOpen: Boolean by mutableStateOf(false)
        private set

    public var isTransitioning: Boolean by mutableStateOf(false)
        private set

    private var currentSessionId: Long = 0L

    public fun beginOpen(key: MediaSharedElementKey): Long {
        currentSessionId += 1L
        activeKey = key
        isViewerOpen = true
        isTransitioning = true
        return currentSessionId
    }

    public fun onOverlayEntered(): Long {
        if (!isViewerOpen) {
            currentSessionId += 1L
            isViewerOpen = true
            isTransitioning = true
        }
        return currentSessionId
    }

    public fun updateActiveKey(key: MediaSharedElementKey) {
        if (isViewerOpen) {
            activeKey = key
        }
    }

    public fun finishOpen(sessionId: Long) {
        if (currentSessionId == sessionId && isViewerOpen) {
            isTransitioning = false
        }
    }

    public fun beginClose(sessionId: Long) {
        if (currentSessionId == sessionId) {
            isViewerOpen = false
            isTransitioning = true
        }
    }

    public fun finishClose(sessionId: Long) {
        if (currentSessionId == sessionId && !isViewerOpen) {
            activeKey = null
            isTransitioning = false
        }
    }
}

public sealed interface MediaSharedElementKey {
    public data class Status(
        val statusKey: String,
        val index: Int,
    ) : MediaSharedElementKey

    public data class Url(
        val url: String,
    ) : MediaSharedElementKey
}

public data class MediaSharedElementCorners(
    val topStart: Dp = 0.dp,
    val topEnd: Dp = 0.dp,
    val bottomEnd: Dp = 0.dp,
    val bottomStart: Dp = 0.dp,
) {
    public companion object {
        public val Zero: MediaSharedElementCorners = MediaSharedElementCorners()
    }
}

private data class MediaSharedElementMetadata(
    val corners: MediaSharedElementCorners,
    val aspectRatio: Float?,
)

private object MediaSharedElementRegistry {
    private val entries = mutableMapOf<MediaSharedElementKey, MediaSharedElementMetadata>()

    fun record(
        key: MediaSharedElementKey,
        corners: MediaSharedElementCorners,
        aspectRatio: Float?,
    ) {
        if (entries.size > 256) {
            entries.clear()
        }
        val validRatio = aspectRatio?.takeIf { it.isFinite() && it > 0f } ?: entries[key]?.aspectRatio
        entries[key] = MediaSharedElementMetadata(corners = corners, aspectRatio = validRatio)
    }

    fun getCorners(key: MediaSharedElementKey): MediaSharedElementCorners = entries[key]?.corners ?: MediaSharedElementCorners.Zero

    fun getAspectRatio(key: MediaSharedElementKey): Float? = entries[key]?.aspectRatio
}

public fun recordedMediaSharedElementAspectRatio(key: MediaSharedElementKey): Float? = MediaSharedElementRegistry.getAspectRatio(key)

@Composable
private fun rememberCornerRadii(shape: Shape): MediaSharedElementCorners {
    val density = LocalDensity.current
    return remember(shape, density) {
        val cornerShape = shape as? CornerBasedShape ?: return@remember MediaSharedElementCorners.Zero
        val sampleSize = Size(1000f, 1000f)
        with(density) {
            MediaSharedElementCorners(
                topStart = cornerShape.topStart.toPx(sampleSize, density).toDp(),
                topEnd = cornerShape.topEnd.toPx(sampleSize, density).toDp(),
                bottomEnd = cornerShape.bottomEnd.toPx(sampleSize, density).toDp(),
                bottomStart = cornerShape.bottomStart.toPx(sampleSize, density).toDp(),
            )
        }
    }
}

@Composable
private fun animateMediaSharedCornerShape(
    animatedVisibilityScope: AnimatedVisibilityScope,
    corners: MediaSharedElementCorners,
    roundedWhenVisible: Boolean,
    animate: Boolean,
): RoundedCornerShape {
    val transition = animatedVisibilityScope.transition
    val cornerSpec: FiniteAnimationSpec<Dp> =
        if (animate) {
            tween(
                durationMillis = MEDIA_SHARED_TRANSITION_DURATION_MS,
                easing = MediaSharedElementEasing,
            )
        } else {
            snap()
        }
    val topStart by transition.animateDp(
        transitionSpec = { cornerSpec },
        label = "MediaSharedCornerTopStart",
    ) { state ->
        val isRounded = if (roundedWhenVisible) state == EnterExitState.Visible else state != EnterExitState.Visible
        if (isRounded) corners.topStart else 0.dp
    }
    val topEnd by transition.animateDp(
        transitionSpec = { cornerSpec },
        label = "MediaSharedCornerTopEnd",
    ) { state ->
        val isRounded = if (roundedWhenVisible) state == EnterExitState.Visible else state != EnterExitState.Visible
        if (isRounded) corners.topEnd else 0.dp
    }
    val bottomEnd by transition.animateDp(
        transitionSpec = { cornerSpec },
        label = "MediaSharedCornerBottomEnd",
    ) { state ->
        val isRounded = if (roundedWhenVisible) state == EnterExitState.Visible else state != EnterExitState.Visible
        if (isRounded) corners.bottomEnd else 0.dp
    }
    val bottomStart by transition.animateDp(
        transitionSpec = { cornerSpec },
        label = "MediaSharedCornerBottomStart",
    ) { state ->
        val isRounded = if (roundedWhenVisible) state == EnterExitState.Visible else state != EnterExitState.Visible
        if (isRounded) corners.bottomStart else 0.dp
    }
    return RoundedCornerShape(
        topStart = topStart.coerceAtLeast(0.dp),
        topEnd = topEnd.coerceAtLeast(0.dp),
        bottomEnd = bottomEnd.coerceAtLeast(0.dp),
        bottomStart = bottomStart.coerceAtLeast(0.dp),
    )
}

@Composable
public fun MediaSharedElementSourceBox(
    key: MediaSharedElementKey,
    shape: Shape,
    modifier: Modifier = Modifier,
    aspectRatio: Float? = null,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val sharedTransitionScope = LocalSharedTransitionScope.current
    val coordinator = LocalMediaSharedElementCoordinator.current
    val expectedHost = LocalSharedElementHostIdentity.current
    val sameHost = expectedHost == null || expectedHost === currentSharedElementHostIdentity()
    if (!enabled || sharedTransitionScope == null || coordinator == null || !sameHost) {
        Box(modifier = modifier, content = content)
        return
    }
    val corners = rememberCornerRadii(shape)
    SideEffect {
        MediaSharedElementRegistry.record(key = key, corners = corners, aspectRatio = aspectRatio)
    }
    val isActive = coordinator.activeKey == key
    val isSourceVisible = !coordinator.isViewerOpen || !isActive
    val shouldAnimate = coordinator.isTransitioning && isActive
    val durationMs = if (shouldAnimate) MEDIA_SHARED_TRANSITION_DURATION_MS else 0
    val boundsTransform =
        if (shouldAnimate) {
            MediaSharedElementBoundsTransform
        } else {
            MediaSharedElementSnapBoundsTransform
        }
    val density = LocalDensity.current
    var lockedSize by remember(key) { mutableStateOf(IntSize.Zero) }
    val sizeLockModifier =
        if (!isSourceVisible && lockedSize.width > 0 && lockedSize.height > 0) {
            with(density) {
                Modifier.size(width = lockedSize.width.toDp(), height = lockedSize.height.toDp())
            }
        } else {
            Modifier
        }

    Box(
        modifier =
            modifier
                .then(sizeLockModifier)
                .onSizeChanged { measured ->
                    if (isSourceVisible && measured.width > 0 && measured.height > 0) {
                        lockedSize = measured
                    }
                },
    ) {
        AnimatedVisibility(
            visible = isSourceVisible,
            enter =
                fadeIn(
                    animationSpec =
                        tween(
                            durationMillis = durationMs,
                            easing = MediaSharedElementEasing,
                        ),
                ),
            exit =
                fadeOut(
                    animationSpec =
                        tween(
                            durationMillis = durationMs,
                            easing = MediaSharedElementEasing,
                        ),
                ),
        ) {
            val animatedShape =
                animateMediaSharedCornerShape(
                    animatedVisibilityScope = this,
                    corners = corners,
                    roundedWhenVisible = true,
                    animate = shouldAnimate,
                )
            with(sharedTransitionScope) {
                Box(
                    modifier =
                        Modifier
                            .sharedBounds(
                                sharedContentState = rememberSharedContentState(key = key),
                                animatedVisibilityScope = this@AnimatedVisibility,
                                enter = EnterTransition.None,
                                exit = ExitTransition.None,
                                boundsTransform = boundsTransform,
                                resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                                clipInOverlayDuringTransition = OverlayClip(animatedShape),
                            ).clip(animatedShape),
                    content = content,
                )
            }
        }
    }
}

@Composable
public fun Modifier.mediaSharedElementTarget(
    key: MediaSharedElementKey?,
    enabled: Boolean = true,
): Modifier {
    if (!enabled || key == null) return this
    val expectedHost = LocalSharedElementHostIdentity.current
    if (expectedHost != null && expectedHost !== currentSharedElementHostIdentity()) return this
    val sharedTransitionScope = LocalSharedTransitionScope.current ?: return this
    val animatedVisibilityScope = LocalSharedElementAnimatedVisibilityScope.current ?: return this
    val coordinator = LocalMediaSharedElementCoordinator.current
    val shouldAnimate = coordinator?.isTransitioning ?: true
    val boundsTransform =
        if (shouldAnimate) {
            MediaSharedElementBoundsTransform
        } else {
            MediaSharedElementSnapBoundsTransform
        }
    val corners = remember(key) { MediaSharedElementRegistry.getCorners(key) }
    val animatedShape =
        animateMediaSharedCornerShape(
            animatedVisibilityScope = animatedVisibilityScope,
            corners = corners,
            roundedWhenVisible = false,
            animate = shouldAnimate,
        )
    return with(sharedTransitionScope) {
        this@mediaSharedElementTarget
            .sharedBounds(
                sharedContentState = rememberSharedContentState(key = key),
                animatedVisibilityScope = animatedVisibilityScope,
                enter = EnterTransition.None,
                exit = ExitTransition.None,
                boundsTransform = boundsTransform,
                resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                clipInOverlayDuringTransition = OverlayClip(animatedShape),
            ).clip(animatedShape)
    }
}
