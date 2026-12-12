package dev.dimension.flare.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.scene.OverlayScene
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import kotlinx.coroutines.flow.first

private class MediaOverlayScene<T : Any>(
    override val key: Any,
    override val previousEntries: List<NavEntry<T>>,
    override val overlaidEntries: List<NavEntry<T>>,
    private val entry: NavEntry<T>,
    private val coordinator: MediaSharedElementCoordinator,
) : OverlayScene<T> {
    override val entries: List<NavEntry<T>> = listOf(entry)

    private val visibleState =
        MutableTransitionState(false).apply {
            targetState = true
        }

    private var activeSessionId: Long? = null

    override val content: @Composable (() -> Unit) = {
        val sessionId =
            remember {
                coordinator.onOverlayEntered().also { activeSessionId = it }
            }
        LaunchedEffect(sessionId, visibleState.isIdle, visibleState.currentState, visibleState.targetState) {
            if (visibleState.isIdle && visibleState.currentState && visibleState.targetState) {
                coordinator.finishOpen(sessionId)
            }
        }
        DisposableEffect(sessionId) {
            onDispose {
                coordinator.finishClose(sessionId)
            }
        }
        AnimatedVisibility(
            visibleState = visibleState,
            modifier = Modifier.fillMaxSize(),
            enter =
                fadeIn(
                    animationSpec =
                        tween(
                            durationMillis = MEDIA_SHARED_TRANSITION_DURATION_MS,
                            easing = MediaSharedElementEasing,
                        ),
                ),
            exit =
                fadeOut(
                    animationSpec =
                        tween(
                            durationMillis = MEDIA_SHARED_TRANSITION_DURATION_MS,
                            easing = MediaSharedElementEasing,
                        ),
                ),
        ) {
            CompositionLocalProvider(LocalSharedElementAnimatedVisibilityScope provides this) {
                Box(modifier = Modifier.fillMaxSize()) {
                    entry.Content()
                }
            }
        }
    }

    override suspend fun onRemove() {
        val sessionId = activeSessionId
        if (sessionId != null) {
            coordinator.beginClose(sessionId)
        }
        visibleState.targetState = false
        if (visibleState.currentState || !visibleState.isIdle) {
            snapshotFlow { visibleState.isIdle && !visibleState.currentState }.first { it }
        }
        if (sessionId != null) {
            coordinator.finishClose(sessionId)
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || this::class != other::class) return false

        other as MediaOverlayScene<*>

        // Compare by contentKey values rather than NavEntry object identity so recompositions
        // do not create duplicate overlay scenes while animating.
        return key == other.key &&
            previousEntries.map { it.contentKey } == other.previousEntries.map { it.contentKey } &&
            overlaidEntries.map { it.contentKey } == other.overlaidEntries.map { it.contentKey } &&
            entry.contentKey == other.entry.contentKey
    }

    override fun hashCode(): Int =
        key.hashCode() * 31 +
            previousEntries.map { it.contentKey }.hashCode() * 31 +
            overlaidEntries.map { it.contentKey }.hashCode() * 31 +
            entry.contentKey.hashCode()
}

internal class MediaOverlaySceneStrategy<T : Any>(
    private val coordinator: MediaSharedElementCoordinator,
) : SceneStrategy<T> {
    override fun SceneStrategyScope<T>.calculateScene(entries: List<NavEntry<T>>): Scene<T>? {
        val lastEntry = entries.lastOrNull()
        val isMediaOverlay = lastEntry?.metadata?.get(MEDIA_OVERLAY_KEY) == true
        return if (isMediaOverlay) {
            MediaOverlayScene(
                key = lastEntry.contentKey,
                previousEntries = entries.dropLast(1),
                overlaidEntries = entries.dropLast(1),
                entry = lastEntry,
                coordinator = coordinator,
            )
        } else {
            null
        }
    }

    companion object {
        private const val MEDIA_OVERLAY_KEY = "media_overlay"

        fun mediaOverlay(): Map<String, Any> = mapOf(MEDIA_OVERLAY_KEY to true)
    }
}
