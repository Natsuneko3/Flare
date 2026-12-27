package dev.dimension.flare.ui.component

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import dev.dimension.flare.data.model.ProxyRef
import dev.dimension.flare.model.AccountType
import dev.dimension.flare.model.MicroBlogKey
import dev.dimension.flare.ui.model.UiMedia
import dev.dimension.flare.ui.route.Route
import kotlinx.collections.immutable.persistentListOf
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingVideoMiniPlayerTest {
    private fun sampleVideo(
        url: String = "video://sample.mp4",
        width: Float = 1920f,
        height: Float = 1080f,
    ) = UiMedia.Video(
        url = url,
        thumbnailUrl = "video://preview.jpg",
        description = "Sample video",
        height = height,
        width = width,
    )

    @Test
    fun signedUrlDoesNotTransferMuteOrPositionToAnotherAccount() {
        val controller = FloatingVideoController()
        val alice = sampleVideo("https://example.org/a").copy(proxy = ProxyRef.Account(MicroBlogKey("alice", "example.org")))
        val bob = alice.copy(proxy = ProxyRef.Account(MicroBlogKey("bob", "example.org")))
        var expanded = false
        controller.openMiniPlayer(alice, 2400L, muted = true, playWhenReady = false) { expanded = true }
        val session = requireNotNull(controller.activeSession)
        assertTrue(session.handoff.muted)
        assertFalse(session.handoff.playWhenReady)
        assertEquals(2400L, session.handoff.positionMs)
        controller.expandToFullScreen(session, VideoPlaybackHandoff(bob.cacheKey, 1L, true))
        assertFalse(expanded)
        controller.expandToFullScreen(session, session.handoff)
        assertTrue(expanded)
    }

    @Test
    fun controllerManagesOpenToggleExpandAndDismissLifecycle() {
        val controller = FloatingVideoController()
        var expandCalls = 0
        val video = sampleVideo()

        assertNull(controller.activeSession)

        controller.openMiniPlayer(
            media = video,
            initialPositionMs = 12_500L,
            muted = true,
            onExpandToFullScreen = { expandCalls += 1 },
        )

        val session = controller.activeSession
        assertNotNull(session)
        assertEquals(video.url, session?.media?.url)
        assertEquals(12_500L, session?.initialPositionMs)
        assertTrue(controller.isMuted)
        assertFalse(controller.isPaused)
        assertTrue(controller.controlsState.controlsVisible)

        controller.toggleMute()
        assertFalse(controller.isMuted)

        controller.togglePlayPause()
        assertTrue(controller.isPaused)

        controller.expandToFullScreen(requireNotNull(session), VideoPlaybackHandoff(video.url, 18_500L, false))
        assertEquals(1, expandCalls)
        assertNull(controller.activeSession)
        assertFalse(controller.isPaused)
    }

    @Test
    fun expandIsScopedToTheClickedSessionAndPassesTheLatestSeekOnlyOnce() {
        val controller = FloatingVideoController()
        val video = sampleVideo()
        val expansions = mutableListOf<VideoPlaybackHandoff>()
        controller.openMiniPlayer(video, 2_000L) { expansions.add(it) }
        val old = requireNotNull(controller.activeSession)
        controller.openMiniPlayer(video, 4_000L, playWhenReady = false) { expansions.add(it) }
        val current = requireNotNull(controller.activeSession)
        controller.expandToFullScreen(old, old.handoff)
        controller.expandToFullScreen(current, VideoPlaybackHandoff("video://other", 1L, true))
        assertTrue(expansions.isEmpty())
        assertTrue(controller.isPaused)
        assertFalse(current.handoff.playWhenReady)

        val seek = VideoPlaybackHandoff(video.url, 19_250L, false)
        controller.expandToFullScreen(current, seek)
        controller.expandToFullScreen(current, seek)
        assertEquals(listOf(seek), expansions)
        assertEquals(19_250L, expansions.single().positionMs)
        assertFalse(expansions.single().playWhenReady)
        controller.openMiniPlayer(sampleVideo("video://other")) {}
        assertFalse(controller.isPaused)
        assertEquals(0L, controller.activeSession?.handoff?.positionMs)
    }

    @Test
    fun immediateExpansionUsesTheMuteIntentBeforeTheBindingSideEffect() {
        val video = sampleVideo()
        val controller = FloatingVideoController()
        var expanded: VideoPlaybackHandoff? = null
        controller.openMiniPlayer(video, 1_000L) { expanded = it }
        val session = requireNotNull(controller.activeSession)
        controller.toggleMute()
        controller.togglePlayPause()
        val capture = VideoPlaybackHandoff(video.cacheKey, 19_250L, playWhenReady = false, muted = false, exactSeek = false)
        controller.expandToFullScreen(session, capture)
        val received = requireNotNull(expanded)
        assertTrue(received.muted)
        assertFalse(received.playWhenReady)
        assertEquals(19_250L, received.positionMs)
        assertEquals(video.cacheKey, received.uri)
    }

    @Test
    fun unboundAccountVideoExpandsWithTheCurrentMuteOrUnmuteIntent() {
        val video = sampleVideo("https://example.org/a").copy(proxy = ProxyRef.Account(MicroBlogKey("alice", "example.org")))
        val controller = FloatingVideoController()
        for (initial in listOf(false, true)) {
            var expanded: VideoPlaybackHandoff? = null
            controller.openMiniPlayer(video, 12_500L, muted = initial) { expanded = it }
            val session = requireNotNull(controller.activeSession)
            controller.toggleMute()
            controller.expandToFullScreen(session, session.handoff)
            val received = requireNotNull(expanded)
            assertEquals(!initial, received.muted)
            assertTrue(received.playWhenReady)
            assertEquals(12_500L, received.positionMs)
            assertEquals(video.cacheKey, received.uri)
        }
    }

    @Test
    fun bothMediaRoutesKeepHandoffsInMemoryOnly() {
        val video = sampleVideo()
        val handoff = VideoPlaybackHandoff(video.url, 7_250L, false)
        val raw = Route.Media.RawMedia(persistentListOf(video))
        val status = Route.Media.StatusMedia(MicroBlogKey("id", "host"), AccountType.Guest, 0, null)
        val stack = TopLevelBackStack<Route>(Route.Home)
        stack.add(raw.copy(videoHandoff = handoff))
        assertEquals(handoff, (stack.currentKey as Route.Media.RawMedia).videoHandoff)
        stack.removeLast()
        stack.add(status.copy(videoHandoff = handoff))
        assertEquals(handoff, (stack.currentKey as Route.Media.StatusMedia).videoHandoff)
        assertEquals(Json.encodeToString(raw), Json.encodeToString(raw.copy(videoHandoff = handoff)))
        assertEquals(Json.encodeToString(status), Json.encodeToString(status.copy(videoHandoff = handoff)))
    }

    @Test
    fun dismissIfMatchingOnlyClosesSameVideoUrl() {
        val controller = FloatingVideoController()
        val video = sampleVideo(url = "video://v1.mp4")

        controller.openMiniPlayer(
            media = video,
            initialPositionMs = -500L,
            muted = false,
            onExpandToFullScreen = {},
        )
        assertEquals(0L, controller.activeSession?.initialPositionMs)

        controller.dismissIfMatching("video://v2.mp4")
        assertNotNull(controller.activeSession)

        controller.dismissIfMatching("video://v1.mp4")
        assertNull(controller.activeSession)
    }

    @Test
    fun miniPlayerSizeClampsAspectRatioBetweenThreeByFourAndSixteenByNine() {
        val (wideWidth, wideHeight) = resolveMiniPlayerSizeDp(aspectRatio = 2.5f)
        assertEquals(FLOATING_MINI_PLAYER_WIDTH_DP, wideWidth, 0.001f)
        assertEquals(FLOATING_MINI_PLAYER_WIDTH_DP / FLOATING_MINI_PLAYER_MAX_ASPECT_RATIO, wideHeight, 0.01f)

        val (tallWidth, tallHeight) = resolveMiniPlayerSizeDp(aspectRatio = 0.4f)
        assertEquals(FLOATING_MINI_PLAYER_WIDTH_DP, tallWidth, 0.001f)
        assertEquals(FLOATING_MINI_PLAYER_WIDTH_DP / FLOATING_MINI_PLAYER_MIN_ASPECT_RATIO, tallHeight, 0.01f)

        val (squareWidth, squareHeight) = resolveMiniPlayerSizeDp(aspectRatio = 1f)
        assertEquals(FLOATING_MINI_PLAYER_WIDTH_DP, squareWidth, 0.001f)
        assertEquals(FLOATING_MINI_PLAYER_WIDTH_DP, squareHeight, 0.01f)

        val (invalidWidth, invalidHeight) = resolveMiniPlayerSizeDp(aspectRatio = Float.NaN)
        assertEquals(FLOATING_MINI_PLAYER_WIDTH_DP, invalidWidth, 0.001f)
        assertEquals(FLOATING_MINI_PLAYER_WIDTH_DP / FLOATING_MINI_PLAYER_MAX_ASPECT_RATIO, invalidHeight, 0.01f)
    }

    @Test
    fun widthRangeAdaptsToPortraitLandscapeAndTinyContainers() {
        val portraitRange =
            calculateMiniPlayerWidthRangeDp(
                containerWidthDp = 411f,
                containerHeightDp = 891f,
                aspectRatio = 16f / 9f,
                horizontalReservedDp = 24f,
                verticalReservedDp = 144f,
            )
        assertEquals(FLOATING_MINI_PLAYER_MIN_WIDTH_DP, portraitRange.start, 0.001f)
        assertTrue(portraitRange.endInclusive > 320f)
        assertTrue(portraitRange.endInclusive <= FLOATING_MINI_PLAYER_MAX_WIDTH_DP)

        val landscapeTallVideoRange =
            calculateMiniPlayerWidthRangeDp(
                containerWidthDp = 891f,
                containerHeightDp = 411f,
                aspectRatio = 0.75f,
                horizontalReservedDp = 48f,
                verticalReservedDp = 120f,
            )
        val (_, maxTallHeightInLandscape) =
            resolveMiniPlayerSizeDp(
                aspectRatio = 0.75f,
                widthDp = landscapeTallVideoRange.endInclusive,
                widthRangeDp = landscapeTallVideoRange,
            )
        assertTrue(maxTallHeightInLandscape <= 411f - 120f)

        val tinySplitScreenRange =
            calculateMiniPlayerWidthRangeDp(
                containerWidthDp = 180f,
                containerHeightDp = 220f,
                aspectRatio = 1f,
                horizontalReservedDp = 24f,
                verticalReservedDp = 96f,
            )
        assertTrue(tinySplitScreenRange.start <= tinySplitScreenRange.endInclusive)
    }

    @Test
    fun pinchResizePreservesAspectRatioAnchorsCentroidAndClampsToSafeBounds() {
        val range = 148f..350f
        val density = 2f
        // Mid-screen 1.4x zoom around center keeps center steady and preserves 16:9 ratio
        val centeredZoom =
            calculatePinchResizedMiniPlayerFrame(
                currentWidthDp = 200f,
                currentOffsetX = 300f,
                currentOffsetY = 600f,
                zoomChange = 1.4f,
                panX = 0f,
                panY = 0f,
                centroidLocalX = 200f, // half of 400px
                centroidLocalY = 112.5f, // half of 225px
                aspectRatio = 16f / 9f,
                widthRangeDp = range,
                densityScale = density,
                containerWidthPx = 1080f,
                containerHeightPx = 2200f,
                leftInsetPx = 0f,
                rightInsetPx = 0f,
                topInsetPx = 48f,
                bottomInsetPx = 48f,
                edgeMarginPx = 24f,
                bottomClearancePx = 168f,
            )
        assertEquals(280f, centeredZoom.widthDp, 0.01f)
        assertEquals(560f, centeredZoom.widthPx, 0.01f)
        assertEquals(315f, centeredZoom.heightPx, 0.05f)
        assertEquals(500f, centeredZoom.offsetX + centeredZoom.widthPx / 2f, 0.05f)
        assertEquals(712.5f, centeredZoom.offsetY + centeredZoom.heightPx / 2f, 0.05f)

        // Zoom near bottom-right corner clamps width to max and prevents overflowing right/bottom safe edges
        val cornerZoom =
            calculatePinchResizedMiniPlayerFrame(
                currentWidthDp = 300f,
                currentOffsetX = 456f,
                currentOffsetY = 1600f,
                zoomChange = 1.8f,
                panX = 120f,
                panY = 150f,
                centroidLocalX = 300f,
                centroidLocalY = 168f,
                aspectRatio = 16f / 9f,
                widthRangeDp = range,
                densityScale = density,
                containerWidthPx = 1080f,
                containerHeightPx = 2200f,
                leftInsetPx = 0f,
                rightInsetPx = 0f,
                topInsetPx = 48f,
                bottomInsetPx = 48f,
                edgeMarginPx = 24f,
                bottomClearancePx = 168f,
            )
        assertEquals(350f, cornerZoom.widthDp, 0.01f)
        assertTrue(cornerZoom.offsetX + cornerZoom.widthPx <= 1080f - 24f + 0.01f)
        assertTrue(cornerZoom.offsetY + cornerZoom.heightPx <= 2200f - 48f - 168f + 0.01f)
    }

    @Test
    fun handleResizeWorksFromBothBottomCornersAndClampsWithinScreen() {
        val range = 148f..350f
        val density = 2f

        // Right-docked card uses BottomStart handle (anchorEndEdge = true): dragging left (-160px) widens by +80dp
        // while keeping right edge pinned at 1056px.
        val rightDockedExpanded =
            calculateHandleResizedMiniPlayerFrame(
                startWidthDp = 200f,
                startOffsetX = 656f,
                startOffsetY = 1700f,
                totalDragDxPx = -160f,
                anchorEndEdge = true,
                aspectRatio = 16f / 9f,
                widthRangeDp = range,
                densityScale = density,
                containerWidthPx = 1080f,
                containerHeightPx = 2200f,
                leftInsetPx = 0f,
                rightInsetPx = 0f,
                topInsetPx = 48f,
                bottomInsetPx = 48f,
                edgeMarginPx = 24f,
                bottomClearancePx = 168f,
            )
        assertEquals(280f, rightDockedExpanded.widthDp, 0.01f)
        assertEquals(1056f, rightDockedExpanded.offsetX + rightDockedExpanded.widthPx, 0.05f)

        // Dragging right (+200px) shrinks and clamps at minWidthDp = 148dp
        val rightDockedShrunk =
            calculateHandleResizedMiniPlayerFrame(
                startWidthDp = 200f,
                startOffsetX = 656f,
                startOffsetY = 1700f,
                totalDragDxPx = 200f,
                anchorEndEdge = true,
                aspectRatio = 16f / 9f,
                widthRangeDp = range,
                densityScale = density,
                containerWidthPx = 1080f,
                containerHeightPx = 2200f,
                leftInsetPx = 0f,
                rightInsetPx = 0f,
                topInsetPx = 48f,
                bottomInsetPx = 48f,
                edgeMarginPx = 24f,
                bottomClearancePx = 168f,
            )
        assertEquals(148f, rightDockedShrunk.widthDp, 0.01f)
        assertEquals(1056f, rightDockedShrunk.offsetX + rightDockedShrunk.widthPx, 0.05f)

        // Left-docked card uses BottomEnd handle (anchorEndEdge = false): dragging right (+180px) widens by +90dp
        // while keeping left edge pinned at 24px.
        val leftDockedExpanded =
            calculateHandleResizedMiniPlayerFrame(
                startWidthDp = 200f,
                startOffsetX = 24f,
                startOffsetY = 900f,
                totalDragDxPx = 180f,
                anchorEndEdge = false,
                aspectRatio = 16f / 9f,
                widthRangeDp = range,
                densityScale = density,
                containerWidthPx = 1080f,
                containerHeightPx = 2200f,
                leftInsetPx = 0f,
                rightInsetPx = 0f,
                topInsetPx = 48f,
                bottomInsetPx = 48f,
                edgeMarginPx = 24f,
                bottomClearancePx = 168f,
            )
        assertEquals(290f, leftDockedExpanded.widthDp, 0.01f)
        assertEquals(24f, leftDockedExpanded.offsetX, 0.05f)
    }

    @Test
    fun preferredWidthPersistsAcrossDismissVideoSwitchAndOrientationClamping() {
        val controller = FloatingVideoController()
        controller.openMiniPlayer(
            media = sampleVideo(url = "video://v1.mp4", width = 1080f, height = 1440f),
            onExpandToFullScreen = {},
        )
        controller.updatePreferredWidthDp(310f)
        assertEquals(310f, controller.preferredWidthDp, 0.01f)

        // Landscape rotation constrains effective rendered size without erasing user's preferredWidthDp
        val landscapeRange =
            calculateMiniPlayerWidthRangeDp(
                containerWidthDp = 891f,
                containerHeightDp = 411f,
                aspectRatio = 0.75f,
                horizontalReservedDp = 48f,
                verticalReservedDp = 120f,
            )
        val (clampedLandscapeWidth, _) =
            resolveMiniPlayerSizeDp(
                aspectRatio = 0.75f,
                widthDp = controller.preferredWidthDp,
                widthRangeDp = landscapeRange,
            )
        assertTrue(clampedLandscapeWidth < 310f)
        assertEquals(310f, controller.preferredWidthDp, 0.01f)

        // Dismissing and opening a different video keeps preferredWidthDp intact
        controller.dismiss()
        controller.openMiniPlayer(
            media = sampleVideo(url = "video://v2.mp4"),
            onExpandToFullScreen = {},
        )
        assertEquals(310f, controller.preferredWidthDp, 0.01f)
        assertTrue(controller.controlsState.controlsVisible)
    }

    @Test
    fun controlsStateAlwaysShowsCloseOverlayWhenTappingBackAfterOutsideTouchesOrAutoHide() {
        val controller = FloatingVideoController()
        controller.openMiniPlayer(
            media = sampleVideo(),
            onExpandToFullScreen = {},
        )
        controller.miniPlayerBoundsInHost = Rect(left = 600f, top = 1400f, right = 1000f, bottom = 1625f)
        val controls = controller.controlsState

        assertTrue(controls.controlsVisible)
        val initialTick = controls.interactionTick

        // 1. User taps outside mini-player multiple times BEFORE auto-hide timer expires, then taps back on mini-player:
        //    controls must STAY visible (not toggle off!) and reset the auto-hide timer tick.
        controller.onHostPointerDown(Offset(120f, 400f))
        controller.onHostPointerDown(Offset(200f, 800f))
        assertTrue(controls.interactedOutside)
        assertTrue(controls.controlsVisible)

        controls.onMiniPlayerTap()
        assertTrue(controls.controlsVisible)
        assertFalse(controls.interactedOutside)
        assertTrue(controls.interactionTick > initialTick)

        // 2. User taps outside, waits for auto-hide timer to hide controls, then taps back on mini-player:
        //    controls must immediately become visible again.
        controller.onHostPointerDown(Offset(80f, 300f))
        controls.onAutoHide()
        assertFalse(controls.controlsVisible)

        val tickBeforeReopen = controls.interactionTick
        controls.onMiniPlayerTap()
        assertTrue(controls.controlsVisible)
        assertTrue(controls.interactionTick > tickBeforeReopen)

        // 3. Direct second tap inside mini-player (with no outside interaction in between) toggles controls hidden,
        //    and another tap brings them right back.
        controls.onMiniPlayerTap()
        assertFalse(controls.controlsVisible)
        controls.onMiniPlayerTap()
        assertTrue(controls.controlsVisible)

        // 4. Auto-hide pauses while video is paused, being dragged, or being resized, and control actions bump tick.
        assertTrue(controls.shouldScheduleAutoHide(isPaused = false, isDragging = false, isResizing = false))
        assertFalse(controls.shouldScheduleAutoHide(isPaused = true, isDragging = false, isResizing = false))
        assertFalse(controls.shouldScheduleAutoHide(isPaused = false, isDragging = true, isResizing = false))
        assertFalse(controls.shouldScheduleAutoHide(isPaused = false, isDragging = false, isResizing = true))

        val tickBeforeMute = controls.interactionTick
        controller.toggleMute()
        assertTrue(controls.interactionTick > tickBeforeMute)
    }

    @Test
    fun snapPositionSnapsToNearestHorizontalEdgeAndClampsSafeAreaY() {
        val (leftX, clampedTopY) =
            calculateMiniPlayerSnapPosition(
                currentX = 80f,
                currentY = 10f,
                containerWidth = 1080f,
                playerWidth = 400f,
                minX = 24f,
                maxX = 656f,
                minY = 96f,
                maxY = 1800f,
            )
        assertEquals(24f, leftX, 0.001f)
        assertEquals(96f, clampedTopY, 0.001f)

        val (rightX, clampedBottomY) =
            calculateMiniPlayerSnapPosition(
                currentX = 520f,
                currentY = 2100f,
                containerWidth = 1080f,
                playerWidth = 400f,
                minX = 24f,
                maxX = 656f,
                minY = 96f,
                maxY = 1800f,
            )
        assertEquals(656f, rightX, 0.001f)
        assertEquals(1800f, clampedBottomY, 0.001f)
    }

    @Test
    fun dragDismissTriggersOnUpwardOrSidewaysFlingBeyondThreshold() {
        assertTrue(
            shouldDismissMiniPlayerOnDragEnd(
                currentX = 600f,
                currentY = 20f,
                containerWidth = 1080f,
                playerWidth = 400f,
                minY = 100f,
                totalDragX = 0f,
                totalDragY = -120f,
                dismissThresholdPx = 72f,
            ),
        )
        assertTrue(
            shouldDismissMiniPlayerOnDragEnd(
                currentX = -180f,
                currentY = 500f,
                containerWidth = 1080f,
                playerWidth = 400f,
                minY = 100f,
                totalDragX = -150f,
                totalDragY = 0f,
                dismissThresholdPx = 72f,
            ),
        )
        assertTrue(
            shouldDismissMiniPlayerOnDragEnd(
                currentX = 860f,
                currentY = 500f,
                containerWidth = 1080f,
                playerWidth = 400f,
                minY = 100f,
                totalDragX = 160f,
                totalDragY = 0f,
                dismissThresholdPx = 72f,
            ),
        )
        assertFalse(
            shouldDismissMiniPlayerOnDragEnd(
                currentX = 500f,
                currentY = 600f,
                containerWidth = 1080f,
                playerWidth = 400f,
                minY = 100f,
                totalDragX = 40f,
                totalDragY = -20f,
                dismissThresholdPx = 72f,
            ),
        )
    }
}
