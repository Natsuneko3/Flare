package dev.dimension.flare.ui.screen.media

import android.Manifest
import android.content.ClipData
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.state.rememberPlayPauseButtonState
import androidx.window.core.layout.WindowSizeClass
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.memory.MemoryCache
import coil3.size.Size
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import compose.icons.FontAwesomeIcons
import compose.icons.fontawesomeicons.Solid
import compose.icons.fontawesomeicons.solid.Backward
import compose.icons.fontawesomeicons.solid.Check
import compose.icons.fontawesomeicons.solid.CircleInfo
import compose.icons.fontawesomeicons.solid.Compress
import compose.icons.fontawesomeicons.solid.Copy
import compose.icons.fontawesomeicons.solid.Download
import compose.icons.fontawesomeicons.solid.Expand
import compose.icons.fontawesomeicons.solid.Forward
import compose.icons.fontawesomeicons.solid.GaugeHigh
import compose.icons.fontawesomeicons.solid.Images
import compose.icons.fontawesomeicons.solid.Language
import compose.icons.fontawesomeicons.solid.Pause
import compose.icons.fontawesomeicons.solid.Play
import compose.icons.fontawesomeicons.solid.ShareNodes
import compose.icons.fontawesomeicons.solid.Xmark
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import dev.dimension.flare.R
import dev.dimension.flare.common.AndroidDownloadManager
import dev.dimension.flare.common.MediaFileNamePolicy
import dev.dimension.flare.common.hasValidMediaRoute
import dev.dimension.flare.common.shareImageMedia
import dev.dimension.flare.data.datastore.model.VideoPlaybackSpeed
import dev.dimension.flare.data.model.PostActionStyle
import dev.dimension.flare.data.model.ProxyRef
import dev.dimension.flare.model.AccountType
import dev.dimension.flare.model.MicroBlogKey
import dev.dimension.flare.ui.component.FAIcon
import dev.dimension.flare.ui.component.FlareDropdownMenu
import dev.dimension.flare.ui.component.GlassButtonGroup
import dev.dimension.flare.ui.component.GlassIconButton
import dev.dimension.flare.ui.component.GlassMaterial
import dev.dimension.flare.ui.component.Glassify
import dev.dimension.flare.ui.component.LiquidGlassLoadingIndicator
import dev.dimension.flare.ui.component.LocalFloatingVideoController
import dev.dimension.flare.ui.component.LocalGlobalAppearance
import dev.dimension.flare.ui.component.LocalInsideGlassButtonGroup
import dev.dimension.flare.ui.component.LocalMediaSharedElementCoordinator
import dev.dimension.flare.ui.component.LocalSharedTransitionScope
import dev.dimension.flare.ui.component.LocalSurfaceHazeState
import dev.dimension.flare.ui.component.LocalTimelineAppearance
import dev.dimension.flare.ui.component.MediaSharedElementKey
import dev.dimension.flare.ui.component.MediaViewerPlayback
import dev.dimension.flare.ui.component.MediaViewerSelection
import dev.dimension.flare.ui.component.PictureInPictureIcon
import dev.dimension.flare.ui.component.SurfaceBindingManager
import dev.dimension.flare.ui.component.UgoiraPlayer
import dev.dimension.flare.ui.component.VideoPlaybackHandoff
import dev.dimension.flare.ui.component.VideoPlayer
import dev.dimension.flare.ui.component.WithoutMediaSharedElement
import dev.dimension.flare.ui.component.accessibleDescription
import dev.dimension.flare.ui.component.mediaRouteFailed
import dev.dimension.flare.ui.component.mediaSharedElementTarget
import dev.dimension.flare.ui.component.onMediaDownloadProgress
import dev.dimension.flare.ui.component.placeholder
import dev.dimension.flare.ui.component.platform.PlatformIconButton
import dev.dimension.flare.ui.component.platform.PlatformTextButton
import dev.dimension.flare.ui.component.recordedMediaSharedElementAspectRatio
import dev.dimension.flare.ui.component.rememberMediaImageRequest
import dev.dimension.flare.ui.component.status.CommonStatusComponent
import dev.dimension.flare.ui.component.status.ListEmptyView
import dev.dimension.flare.ui.component.status.LocalStatusBackgroundColor
import dev.dimension.flare.ui.component.status.StatusComponentDefaults
import dev.dimension.flare.ui.humanizer.humanize
import dev.dimension.flare.ui.model.UiMedia
import dev.dimension.flare.ui.model.UiState
import dev.dimension.flare.ui.model.UiTimelineV2
import dev.dimension.flare.ui.model.asTimelinePostItem
import dev.dimension.flare.ui.model.contentPostOrNull
import dev.dimension.flare.ui.model.map
import dev.dimension.flare.ui.model.onSuccess
import dev.dimension.flare.ui.model.takeSuccess
import dev.dimension.flare.ui.model.toUiImage
import dev.dimension.flare.ui.presenter.invoke
import dev.dimension.flare.ui.presenter.media.ImageTranslationPresenter
import dev.dimension.flare.ui.presenter.media.VideoPlaybackSettingsPresenter
import dev.dimension.flare.ui.presenter.status.StatusPresenter
import dev.dimension.flare.ui.screen.settings.imageTranslationText
import dev.dimension.flare.ui.theme.FlareTheme
import dev.dimension.flare.ui.theme.screenHorizontalPadding
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.saket.telephoto.ExperimentalTelephotoApi
import me.saket.telephoto.zoomable.DoubleClickToZoomListener
import me.saket.telephoto.zoomable.Viewport
import me.saket.telephoto.zoomable.ZoomSpec
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState
import me.saket.telephoto.zoomable.spatial.CoordinateSpace
import me.saket.telephoto.zoomable.zoomable
import moe.tlaster.precompose.molecule.producePresenter
import org.koin.compose.koinInject
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalPermissionsApi::class,
)
@Composable
internal fun StatusMediaScreen(
    statusKey: MicroBlogKey,
    accountType: AccountType,
    index: Int,
    preview: String?,
    onDismiss: () -> Unit,
    toAltText: (UiMedia) -> Unit,
    uriHandler: UriHandler,
    videoHandoff: VideoPlaybackHandoff? = null,
    onExpandToFullScreen: ((Int, VideoPlaybackHandoff) -> Unit)? = null,
    surfaceBindingManager: SurfaceBindingManager = koinInject(),
) {
    val state by producePresenter {
        statusMediaPresenter(
            statusKey = statusKey,
            accountType = accountType,
        )
    }
    val status = state.status.takeSuccess()?.contentPostOrNull()
    MediaViewerScreen(
        medias = state.medias,
        initialIndex = index,
        previewProxy = ProxyRef.forAccountType(accountType),
        preview = preview,
        onDismiss = onDismiss,
        toAltText = toAltText,
        uriHandler = uriHandler,
        fileName = { media ->
            MediaFileNamePolicy.statusMediaFileName(
                statusKey = statusKey.toString(),
                userHandle = status?.user?.handle?.canonical ?: "unknown",
                media = media,
                mediaIndex =
                    state.medias
                        .takeSuccess()
                        ?.indexOf(media)
                        ?.coerceAtLeast(0)
                        ?: 0,
            )
        },
        fileNames = { medias ->
            MediaFileNamePolicy.statusMediaFileNames(
                statusKey = statusKey.toString(),
                userHandle = status?.user?.handle?.canonical ?: "unknown",
                medias = medias,
            )
        },
        status = status,
        quotes =
            state.status
                .takeSuccess()
                ?.asTimelinePostItem()
                ?.presentation
                ?.quotes ?: persistentListOf(),
        sharedElementStatusKey = statusKey.toString(),
        videoHandoff = videoHandoff,
        onExpandToFullScreen = onExpandToFullScreen,
        surfaceBindingManager = surfaceBindingManager,
    )
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalPermissionsApi::class,
)
@Composable
internal fun MediaViewerScreen(
    medias: UiState<ImmutableList<UiMedia>>,
    initialIndex: Int,
    preview: String?,
    previewProxy: ProxyRef,
    onDismiss: () -> Unit,
    toAltText: (UiMedia) -> Unit,
    uriHandler: UriHandler,
    fileName: (UiMedia) -> String,
    fileNames: (List<UiMedia>) -> Map<String, UiMedia>,
    status: UiTimelineV2.Post? = null,
    quotes: ImmutableList<UiTimelineV2.Post> = persistentListOf(),
    sharedElementStatusKey: String? = null,
    videoHandoff: VideoPlaybackHandoff? = null,
    onExpandToFullScreen: ((Int, VideoPlaybackHandoff) -> Unit)? = null,
    surfaceBindingManager: SurfaceBindingManager = koinInject(),
) {
    val floatingVideoController = LocalFloatingVideoController.current
    val showPost = LocalGlobalAppearance.current.showPostInMediaViewer
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val isBigScreen = currentWindowAdaptiveInfoV2().windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_LARGE_LOWER_BOUND)
    val hapticFeedback = LocalHapticFeedback.current
    val context = LocalContext.current
    val permissionState =
        rememberPermissionState(
            Manifest.permission.WRITE_EXTERNAL_STORAGE,
        )
    val state by producePresenter(key = MEDIA_VIEWER_PRESENTER_KEY) {
        mediaViewerPresenter(initialIndex = initialIndex)
    }
    val translation by producePresenter("image_translation_viewer") { remember { ImageTranslationPresenter(status?.accountType) }.invoke() }

    fun translatedFileName(
        media: UiMedia,
        originalName: String,
    ): String {
        val displayed = translation.displayed(media)
        return if (displayed.url ==
            media.url
        ) {
            originalName
        } else {
            originalName.substringBeforeLast('.') + "_" +
                dev.dimension.flare.common.MediaFileNamePolicy
                    .rawMediaFileName(displayed)
        }
    }
    val saveMedia: (UiMedia) -> Unit = { media ->
        state.save(
            data =
                dev.dimension.flare.common
                    .prepareImageTranslationExport(translation.displayed(media), context.cacheDir),
            fileName = translatedFileName(media, fileName(media)),
            context = context.applicationContext,
        )
    }
    val saveAllMedia: (List<UiMedia>) -> Unit = { media ->
        state.saveAll(
            media =
                fileNames(media)
                    .map { (name, original) ->
                        translatedFileName(original, name) to
                            dev.dimension.flare.common
                                .prepareImageTranslationExport(translation.displayed(original), context.cacheDir)
                    }.toMap(),
            context = context.applicationContext,
        )
    }
    val shareMedia: (UiMedia) -> Unit = { media ->
        state.shareMedia(
            data =
                dev.dimension.flare.common
                    .prepareImageTranslationExport(translation.displayed(media), context.cacheDir),
            fileName = translatedFileName(media, fileName(media)),
            context = context,
        )
    }
    val pagerState =
        rememberPagerState(
            initialPage = initialIndex,
            pageCount = {
                when (val mediaState = medias) {
                    is UiState.Error -> 1
                    is UiState.Loading -> 1
                    is UiState.Success -> mediaState.data.size.coerceAtLeast(1)
                }
            },
        )
    val playbackSettings = remember { VideoPlaybackSettingsPresenter() }.invoke()
    var isFastPlayback by remember { mutableStateOf(false) }
    LaunchedEffect(playbackSettings.saveFailed) {
        if (playbackSettings.saveFailed) {
            Toast.makeText(context, R.string.media_playback_speed_save_error, Toast.LENGTH_SHORT).show()
            playbackSettings.clearError()
        }
    }
    MediaLandscapeEffect(
        enabled = state.isLandscapeViewing,
        originalOrientation = state.originalOrientation,
        setOriginalOrientation = state::setOriginalOrientation,
    )
    LaunchedEffect(pagerState.currentPage) {
        state.setCurrentPage(pagerState.currentPage)
        isFastPlayback = false
    }
    val activePageMedia = medias.takeSuccess()?.getOrNull(pagerState.currentPage)
    var resume by remember(videoHandoff) { mutableStateOf(videoHandoff) }
    LaunchedEffect(activePageMedia?.cacheKey, pagerState.currentPage) {
        if (activePageMedia != null && (pagerState.currentPage != initialIndex || activePageMedia.cacheKey != resume?.uri)) {
            resume = null
        }
        if (activePageMedia is UiMedia.Video) {
            floatingVideoController?.dismiss()
        }
    }
    MediaViewerPlaybackTheme {
        val motionScheme = MaterialTheme.motionScheme
        val mediaItems = medias.takeSuccess().orEmpty()
        MediaViewerSelection(remember(mediaItems) { mediaItems.map { it.cacheKey } }, pagerState.currentPage)
        val sharedElementCoordinator = LocalMediaSharedElementCoordinator.current
        val currentPageSharedElementKey =
            if (sharedElementStatusKey != null) {
                MediaSharedElementKey.Status(sharedElementStatusKey, pagerState.currentPage)
            } else {
                mediaItems.getOrNull(pagerState.currentPage)?.url?.let(MediaSharedElementKey::Url)
                    ?: preview?.let(MediaSharedElementKey::Url)
            }
        LaunchedEffect(sharedElementCoordinator, currentPageSharedElementKey) {
            if (sharedElementCoordinator != null && currentPageSharedElementKey != null && sharedElementCoordinator.isViewerOpen) {
                sharedElementCoordinator.updateActiveKey(currentPageSharedElementKey)
            }
        }
        var dismissed by remember { mutableStateOf(false) }
        val safeOnDismiss: () -> Unit = {
            if (!dismissed) {
                dismissed = true
                onDismiss()
            }
        }
        BackHandler(enabled = !dismissed) {
            safeOnDismiss()
        }
        val overlayHazeState = rememberHazeState()
        val density = LocalDensity.current
        var dragOffsetY by remember { mutableFloatStateOf(0f) }
        var dragResetJob by remember { mutableStateOf<Job?>(null) }
        val maxDragDistancePx = with(density) { 280.dp.toPx() }
        val dismissDistancePx = with(density) { 100.dp.toPx() }
        val dismissVelocityPx = with(density) { 900.dp.toPx() }
        val minFlingDistancePx = with(density) { 16.dp.toPx() }
        val dragProgress = (dragOffsetY / maxDragDistancePx).coerceIn(0f, 1f)
        val backdropAlpha = (1f - dragProgress).coerceIn(0f, 1f)
        val chromeAlpha = (1f - dragProgress * 2f).coerceIn(0f, 1f)
        val draggableState =
            rememberDraggableState { delta ->
                if (!dismissed) {
                    dragOffsetY = (dragOffsetY + delta).coerceAtLeast(0f)
                }
            }
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background.copy(alpha = backdropAlpha)),
        ) {
            MediaPostSheet(
                post = status,
                quotes = quotes,
                visible =
                    showPost &&
                        !isBigScreen &&
                        state.showUi &&
                        !state.isLandscapeViewing &&
                        dragProgress == 0f &&
                        sharedElementCoordinator?.isViewerOpen != false,
                uriHandler = uriHandler,
            ) { postPeekHeight ->
                Row {
                    Box(
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .draggable(
                                        state = draggableState,
                                        orientation = Orientation.Vertical,
                                        enabled = !state.lockPager && !dismissed,
                                        onDragStarted = {
                                            dragResetJob?.cancel()
                                            dragResetJob = null
                                        },
                                        onDragStopped = { velocity ->
                                            if (dismissed) return@draggable
                                            val shouldDismiss =
                                                dragOffsetY >= dismissDistancePx ||
                                                    (dragOffsetY >= minFlingDistancePx && velocity >= dismissVelocityPx)
                                            if (shouldDismiss) {
                                                safeOnDismiss()
                                            } else if (dragOffsetY > 0f) {
                                                val startOffset = dragOffsetY
                                                dragResetJob?.cancel()
                                                dragResetJob =
                                                    scope.launch {
                                                        animate(
                                                            initialValue = startOffset,
                                                            targetValue = 0f,
                                                            animationSpec =
                                                                spring(
                                                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                                                    stiffness = Spring.StiffnessMediumLow,
                                                                ),
                                                        ) { value, _ ->
                                                            dragOffsetY = value
                                                        }
                                                    }
                                            }
                                        },
                                    ).offset { IntOffset(0, dragOffsetY.roundToInt()) },
                        ) {
                            HorizontalPager(
                                modifier = Modifier.hazeSource(overlayHazeState),
                                state = pagerState,
                                userScrollEnabled = !state.lockPager && dragOffsetY == 0f,
                                // Keep the loading placeholder attached to the image originally tapped.
                                key = { index -> if (medias is UiState.Success) index else initialIndex },
                            ) { index ->
                                val pageImage = mediaItems.getOrNull(index)?.takeIf { it is UiMedia.Image || it is UiMedia.Gif }
                                val displayedImage = pageImage?.let(translation::displayed)
                                var pageLoad by remember(displayedImage) { mutableStateOf<ViewerImageLoad?>(null) }
                                val pageHazeState = rememberHazeState()
                                val pageSharedElementKey =
                                    if (pagerState.currentPage == index) {
                                        currentPageSharedElementKey
                                    } else {
                                        null
                                    }
                                val isMediaLoaded = medias is UiState.Success
                                val isPageSharedTransitioning =
                                    pageSharedElementKey != null &&
                                        sharedElementCoordinator?.isTransitioning == true &&
                                        sharedElementCoordinator.activeKey == pageSharedElementKey
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    AnimatedContent(
                                        medias,
                                        modifier = Modifier.fillMaxSize().hazeSource(pageHazeState),
                                        transitionSpec = {
                                            if (initialState is UiState.Loading && targetState is UiState.Success && preview != null) {
                                                EnterTransition.None togetherWith ExitTransition.None
                                            } else {
                                                fadeIn() togetherWith fadeOut()
                                            }
                                        },
                                    ) { pageState ->
                                        pageState.onSuccess { medias ->
                                            val media = medias.getOrNull(index)
                                            if (media == null) {
                                                CompositionLocalProvider(
                                                    LocalContentColor provides MaterialTheme.colorScheme.onBackground,
                                                ) {
                                                    ListEmptyView(
                                                        modifier = Modifier.fillMaxSize(),
                                                        text = stringResource(R.string.empty_media),
                                                        icon = FontAwesomeIcons.Solid.Images,
                                                    )
                                                }
                                                return@onSuccess
                                            }
                                            if (pagerState.currentPage != index || media is UiMedia.Image || media is UiMedia.Gif) {
                                                ImageItem(
                                                    onOriginalLoad = if (media == pageImage) { load -> pageLoad = load } else null,
                                                    translating = translation.item(media).loading,
                                                    sharedElementKey =
                                                        if (isMediaLoaded && (media is UiMedia.Image || media is UiMedia.Gif)) {
                                                            pageSharedElementKey
                                                        } else {
                                                            null
                                                        },
                                                    suppressContentDuringTransition = isPageSharedTransitioning,
                                                    modifier =
                                                        Modifier
                                                            .fillMaxSize(),
                                                    media =
                                                        if (media is UiMedia.Image ||
                                                            media is UiMedia.Gif
                                                        ) {
                                                            translation.displayed(media)
                                                        } else {
                                                            media.preview
                                                        },
                                                    onLoadError = {
                                                        val result = translation.displayed(media)
                                                        if (result.url != media.url) translation.imageFailed(media, result.url)
                                                    },
                                                    description = media.accessibleDescription(),
                                                    onClick = {
                                                        state.setShowUi(!state.showUi)
                                                    },
                                                    setLockPager = {
                                                        if (pagerState.currentPage == index) {
                                                            if (!isBigScreen) {
                                                                state.setShowUi(!it)
                                                            }
                                                            state.setLockPager(it)
                                                        }
                                                    },
                                                    onLongClick = {
                                                        hapticFeedback.performHapticFeedback(
                                                            HapticFeedbackType.LongPress,
                                                        )
                                                        state.setShowSheet(true)
                                                    },
                                                )
                                            } else if (media is UiMedia.Ugoira) {
                                                val zoom = rememberZoomableState(zoomSpec = ZoomSpec(maxZoomFactor = 10f))
                                                LaunchedEffect(zoom.zoomFraction) {
                                                    state.setLockPager((zoom.zoomFraction ?: 0f) > .01f)
                                                }
                                                UgoiraPlayer(media, Modifier.fillMaxSize().zoomable(zoom))
                                            } else if (media is UiMedia.Video) {
                                                val selectedSpeed = playbackSettings.speedFor(media)
                                                val videoSharedElementKey = pageSharedElementKey.takeIf { media.preview != null }
                                                val sharedTransitionScope = LocalSharedTransitionScope.current
                                                val videoTransitionActive =
                                                    videoSharedElementKey != null &&
                                                        (sharedTransitionScope?.isTransitionActive == true || isPageSharedTransitioning)
                                                val videoAspectRatio =
                                                    media.aspectRatio.takeIf { it.isFinite() && it > 0f }
                                                        ?: videoSharedElementKey?.let(::recordedMediaSharedElementAspectRatio)
                                                val videoBoundsModifier =
                                                    if (videoAspectRatio != null) {
                                                        Modifier.aspectRatio(videoAspectRatio)
                                                    } else {
                                                        Modifier.fillMaxSize()
                                                    }
                                                Box(
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    if (!videoTransitionActive) {
                                                        VideoPlayer(
                                                            media = media,
                                                            handoff = resume?.takeIf { index == initialIndex },
                                                            contentDescription = media.accessibleDescription(),
                                                            modifier = Modifier.fillMaxSize(),
                                                            aspectRatio = media.aspectRatio,
                                                            autoPlay = selectedSpeed != null && index == pagerState.currentPage,
                                                            playbackSpeed =
                                                                if (isFastPlayback) {
                                                                    FAST_PLAYBACK_SPEED
                                                                } else {
                                                                    selectedSpeed?.rate
                                                                        ?: NORMAL_PLAYBACK_SPEED
                                                                },
                                                            onClick = null,
                                                            showControls = true,
                                                            keepScreenOn = true,
                                                            muted = resume?.takeIf { it.uri == media.cacheKey }?.muted ?: false,
                                                            contentScale = ContentScale.Fit,
                                                        )
                                                        surfaceBindingManager.playerFor(media)?.let { player ->
                                                            key(media.cacheKey) {
                                                                VideoGestureOverlay(
                                                                    player = player,
                                                                    onClick = {
                                                                        state.setShowUi(!state.showUi)
                                                                    },
                                                                    onFastPlaybackChanged = {
                                                                        isFastPlayback = it
                                                                    },
                                                                    modifier = Modifier.fillMaxSize(),
                                                                )
                                                            }
                                                        }
                                                    }
                                                    if (videoSharedElementKey != null) {
                                                        val previewRequest = rememberMediaImageRequest(media.preview, crossfade = false)
                                                        Box(
                                                            modifier =
                                                                Modifier
                                                                    .align(Alignment.Center)
                                                                    .then(videoBoundsModifier)
                                                                    .mediaSharedElementTarget(key = videoSharedElementKey)
                                                                    .alpha(if (videoTransitionActive) 1f else 0f),
                                                        ) {
                                                            AsyncImage(
                                                                model = previewRequest,
                                                                contentDescription = null,
                                                                contentScale = ContentScale.Crop,
                                                                alignment = Alignment.Center,
                                                                modifier = Modifier.fillMaxSize(),
                                                            )
                                                        }
                                                    }
                                                }
                                            } else if (media is UiMedia.Audio) {
                                                VideoPlayer(
                                                    media = media,
                                                    contentDescription = media.accessibleDescription(),
                                                    autoPlay = false,
                                                    onClick = {
                                                        state.setShowUi(!state.showUi)
                                                    },
                                                    onLongClick = {
                                                        hapticFeedback.performHapticFeedback(
                                                            HapticFeedbackType.LongPress,
                                                        )
                                                        state.setShowSheet(true)
                                                    },
                                                )
                                            }
                                        }
                                        if (pageState !is UiState.Success) {
                                            if (preview != null) {
                                                ImageItem(
                                                    media = preview.toUiImage(proxy = previewProxy),
                                                    description = null,
                                                    sharedElementKey = if (!isMediaLoaded) pageSharedElementKey else null,
                                                    suppressContentDuringTransition = isPageSharedTransitioning,
                                                    onClick = { /*TODO*/ },
                                                    setLockPager = {
                                                        if (!isBigScreen) {
                                                            state.setShowUi(!it)
                                                        }
                                                        state.setLockPager(it)
                                                    },
                                                    modifier =
                                                        Modifier
                                                            .fillMaxSize(),
                                                    onLongClick = { },
                                                )
                                            } else {
                                                Box(
                                                    modifier =
                                                        Modifier
                                                            .aspectRatio(1f)
                                                            .fillMaxSize()
                                                            .placeholder(pageState is UiState.Loading),
                                                )
                                            }
                                        }
                                    }
                                    val loadingOriginal =
                                        pageImage != null && displayedImage?.isRemote == true && !translation.item(pageImage).loading
                                    CompositionLocalProvider(LocalSurfaceHazeState provides pageHazeState) {
                                        ImageLoadingIndicator(
                                            pending = medias is UiState.Loading || (loadingOriginal && pageLoad?.finished != true),
                                            progress = { pageLoad?.fraction },
                                        )
                                    }
                                }
                            }
                        }
                        androidx.compose.animation.AnimatedVisibility(
                            visible = state.showUi,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.TopCenter)
                                    .alpha(chromeAlpha),
                            enter =
                                slideInVertically(
                                    motionScheme.defaultSpatialSpec(),
                                ) { -it } + fadeIn(motionScheme.defaultEffectsSpec()),
                            exit =
                                slideOutVertically(motionScheme.defaultSpatialSpec()) { -it } + fadeOut(motionScheme.defaultEffectsSpec()),
                        ) {
                            Row(
                                modifier =
                                    Modifier
                                        .systemBarsPadding()
                                        .padding(horizontal = 4.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                GlassIconButton(
                                    hazeState = overlayHazeState,
                                    onClick = safeOnDismiss,
                                ) {
                                    FAIcon(
                                        FontAwesomeIcons.Solid.Xmark,
                                        contentDescription = stringResource(id = R.string.navigate_back),
                                    )
                                }
                                Spacer(modifier = Modifier.weight(1f))
                                medias.onSuccess { medias ->
                                    val current = medias.getOrNull(state.currentPage) ?: return@onSuccess
                                    GlassButtonGroup(
                                        hazeState = overlayHazeState,
                                        material = GlassMaterial.Clear,
                                    ) {
                                        if (current is UiMedia.Video && floatingVideoController != null) {
                                            GlassIconButton(
                                                hazeState = overlayHazeState,
                                                onClick = {
                                                    val playback = surfaceBindingManager.capturePlayback(current, resume)
                                                    val pageIndex = state.currentPage
                                                    floatingVideoController.openMiniPlayer(
                                                        media = current,
                                                        initialPositionMs = playback.positionMs,
                                                        playWhenReady = playback.playWhenReady,
                                                        muted = playback.muted,
                                                        onExpandToFullScreen = {
                                                            onExpandToFullScreen?.invoke(pageIndex, it)
                                                        },
                                                    )
                                                    safeOnDismiss()
                                                },
                                            ) {
                                                FAIcon(
                                                    PictureInPictureIcon,
                                                    contentDescription = stringResource(id = R.string.media_mini_player),
                                                )
                                            }
                                        }
                                        GlassIconButton(
                                            hazeState = overlayHazeState,
                                            onClick = {
                                                state.setLandscapeViewing(!state.isLandscapeViewing)
                                            },
                                        ) {
                                            FAIcon(
                                                if (state.isLandscapeViewing) {
                                                    FontAwesomeIcons.Solid.Compress
                                                } else {
                                                    FontAwesomeIcons.Solid.Expand
                                                },
                                                contentDescription =
                                                    if (state.isLandscapeViewing) "Exit landscape view" else "Landscape view",
                                            )
                                        }
                                        val translationItem = translation.item(current)
                                        if (translation.canToggle(current)) {
                                            GlassIconButton(
                                                hazeState = overlayHazeState,
                                                onClick = {
                                                    translation.toggle(current)
                                                },
                                                enabled = !translationItem.loading,
                                            ) {
                                                FAIcon(
                                                    FontAwesomeIcons.Solid.Language,
                                                    contentDescription =
                                                        imageTranslationText(
                                                            if (translationItem.showingTranslated) {
                                                                "Show original"
                                                            } else if (translationItem.translated != null) {
                                                                "Show translation"
                                                            } else {
                                                                "Translate image"
                                                            },
                                                        ),
                                                )
                                            }
                                        }
                                        if (!current.description.isNullOrEmpty()) {
                                            GlassIconButton(
                                                hazeState = overlayHazeState,
                                                onClick = {
                                                    toAltText.invoke(current)
                                                },
                                            ) {
                                                FAIcon(
                                                    FontAwesomeIcons.Solid.CircleInfo,
                                                    contentDescription = stringResource(id = R.string.media_alt_text),
                                                )
                                            }
                                        }
                                        GlassIconButton(
                                            hazeState = overlayHazeState,
                                            onClick = {
                                                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                                                    if (!permissionState.status.isGranted) {
                                                        permissionState.launchPermissionRequest()
                                                    } else {
                                                        saveMedia(current)
                                                    }
                                                } else {
                                                    saveMedia(current)
                                                }
                                            },
                                        ) {
                                            FAIcon(
                                                FontAwesomeIcons.Solid.Download,
                                                contentDescription = stringResource(id = R.string.media_menu_save),
                                            )
                                        }
                                        AnimatedVisibility(current is UiMedia.Image) {
                                            GlassIconButton(
                                                hazeState = overlayHazeState,
                                                onClick = {
                                                    shareMedia(current)
                                                },
                                            ) {
                                                FAIcon(
                                                    FontAwesomeIcons.Solid.ShareNodes,
                                                    contentDescription = stringResource(id = R.string.media_menu_share_image),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        val currentMedia = medias.takeSuccess()?.getOrNull(state.currentPage)
                        val isCurrentVideo = currentMedia is UiMedia.Video
                        val shouldShowBottomUi =
                            when {
                                state.isLandscapeViewing -> {
                                    isCurrentVideo &&
                                        (state.showUi || isFastPlayback)
                                }

                                isCurrentVideo -> {
                                    state.showUi || isFastPlayback
                                }

                                else -> {
                                    state.showUi &&
                                        (pagerState.pageCount > 1)
                                }
                            }
                        androidx.compose.animation.AnimatedVisibility(
                            visible = shouldShowBottomUi,
                            modifier =
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .alpha(chromeAlpha)
                                    .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
                                    .padding(
                                        start = 16.dp,
                                        end = 16.dp,
                                        bottom =
                                            maxOf(
                                                postPeekHeight,
                                                WindowInsets.systemBars.asPaddingValues().calculateBottomPadding(),
                                            ) + 8.dp,
                                    ).widthIn(max = BottomSheetDefaults.SheetMaxWidth),
                            enter = slideInVertically(motionScheme.defaultSpatialSpec()) { it } + fadeIn(motionScheme.defaultEffectsSpec()),
                            exit =
                                slideOutVertically(
                                    motionScheme.defaultSpatialSpec(),
                                ) { it } + fadeOut(motionScheme.defaultEffectsSpec()),
                        ) {
                            Glassify(
                                hazeState = overlayHazeState,
                                shape = RoundedCornerShape(28.dp),
                                shadowElevation = 5.dp,
                            ) {
                                CompositionLocalProvider(
                                    LocalSurfaceHazeState provides overlayHazeState,
                                    LocalInsideGlassButtonGroup provides true,
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        if (!state.isLandscapeViewing && pagerState.pageCount > 1) {
                                            if (status == null && pagerState.pageCount > 10) {
                                                MediaPageSlider(
                                                    pageCount = pagerState.pageCount,
                                                    currentPage = pagerState.currentPage,
                                                    onPageSelected = { page ->
                                                        scope.launch {
                                                            if (pagerState.currentPage != page) {
                                                                pagerState.scrollToPage(page)
                                                            }
                                                        }
                                                    },
                                                    modifier = Modifier.widthIn(max = 480.dp),
                                                )
                                            } else {
                                                Row(
                                                    horizontalArrangement = Arrangement.Center,
                                                ) {
                                                    repeat(pagerState.pageCount) { iteration ->
                                                        val color =
                                                            if (pagerState.currentPage == iteration) {
                                                                MaterialTheme.colorScheme.primary
                                                            } else {
                                                                MaterialTheme.colorScheme.onBackground.copy(
                                                                    alpha = 0.5f,
                                                                )
                                                            }
                                                        Box(
                                                            modifier =
                                                                Modifier
                                                                    .padding(2.dp)
                                                                    .clip(CircleShape)
                                                                    .background(color)
                                                                    .size(8.dp),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        medias.onSuccess { medias ->
                                            val current =
                                                remember(
                                                    medias,
                                                    state.currentPage,
                                                ) {
                                                    medias.getOrNull(state.currentPage)
                                                }
                                            val selectedSpeed = (current as? UiMedia.Video)?.let(playbackSettings::speedFor)
                                            if (current is UiMedia.Video && selectedSpeed != null) {
                                                surfaceBindingManager.playerFor(current)?.let { player ->
                                                    key(current.cacheKey) {
                                                        PlayerControl(
                                                            player,
                                                            selectedSpeed = selectedSpeed,
                                                            onSpeedSelected =
                                                                if (current.kind ==
                                                                    UiMedia.Video.Kind.Video
                                                                ) {
                                                                    playbackSettings::selectSpeed
                                                                } else {
                                                                    null
                                                                },
                                                            isFastPlayback = isFastPlayback,
                                                            modifier =
                                                                Modifier
                                                                    .widthIn(max = 480.dp),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (isBigScreen && status != null && showPost) {
                        AnimatedVisibility(state.showUi && !state.isLandscapeViewing) {
                            Surface(
                                modifier =
                                    Modifier
                                        .width(320.dp)
                                        .fillMaxHeight()
                                        .verticalScroll(rememberScrollState()),
                                color = MaterialTheme.colorScheme.surface,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ) {
                                WithoutMediaSharedElement {
                                    CompositionLocalProvider(
                                        LocalUriHandler provides uriHandler,
                                        LocalStatusBackgroundColor provides MaterialTheme.colorScheme.surface,
                                    ) {
                                        CommonStatusComponent(
                                            item = status,
                                            quotes = quotes,
                                            showMedia = false,
                                            modifier =
                                                Modifier
                                                    .padding(
                                                        horizontal = StatusComponentDefaults.horizontalPadding,
                                                        vertical = 8.dp,
                                                    ).windowInsetsPadding(
                                                        WindowInsets.systemBars.only(
                                                            WindowInsetsSides.End + WindowInsetsSides.Vertical,
                                                        ),
                                                    ),
                                            maxLines = Int.MAX_VALUE,
                                            showExpandButton = false,
                                            isQuote = false,
                                            isDetail = true,
                                            forceHideActions = LocalTimelineAppearance.current.postActionStyle == PostActionStyle.Hidden,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        val translationCurrent = medias.takeSuccess()?.getOrNull(state.currentPage)
        translationCurrent?.let { current ->
            ImageTranslationErrorDialog(translation, current)
        }
        if (state.showSheet) {
            ModalBottomSheet(
                onDismissRequest = {
                    state.setShowSheet(false)
                },
            ) {
                ListItem(
                    modifier =
                        Modifier
                            .clickable {
                                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                                    if (!permissionState.status.isGranted) {
                                        permissionState.launchPermissionRequest()
                                    } else {
                                        medias.onSuccess { medias ->
                                            medias.getOrNull(state.currentPage)?.let(saveMedia)
                                        }
                                    }
                                } else {
                                    medias.onSuccess { medias ->
                                        medias.getOrNull(state.currentPage)?.let(saveMedia)
                                    }
                                }
                                state.setShowSheet(false)
                            },
                    leadingContent = {
                        FAIcon(
                            FontAwesomeIcons.Solid.Download,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                        )
                    },
                    colors =
                        ListItemDefaults.colors(
                            containerColor = Color.Transparent,
                        ),
                    elevation = ListItemDefaults.elevation(),
                    content = {
                        Text(stringResource(id = R.string.media_menu_save))
                    },
                )
                medias.onSuccess { medias ->
                    if (medias.size > 1) {
                        ListItem(
                            modifier =
                                Modifier
                                    .clickable {
                                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                                            if (!permissionState.status.isGranted) {
                                                permissionState.launchPermissionRequest()
                                            } else {
                                                saveAllMedia(medias)
                                            }
                                        } else {
                                            saveAllMedia(medias)
                                        }
                                        state.setShowSheet(false)
                                    },
                            leadingContent = {
                                FAIcon(
                                    FontAwesomeIcons.Solid.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(24.dp),
                                )
                            },
                            colors =
                                ListItemDefaults.colors(
                                    containerColor = Color.Transparent,
                                ),
                            elevation = ListItemDefaults.elevation(),
                            content = {
                                Text(stringResource(id = R.string.media_menu_download_all))
                            },
                        )
                    }

                    val current = medias.getOrNull(state.currentPage)
                    if (current is UiMedia.Image) {
                        if (translation.canRegenerate(current)) {
                            ListItem(
                                modifier =
                                    Modifier.clickable {
                                        translation.regenerate(current)
                                        state.setShowSheet(false)
                                    },
                                content = { Text(imageTranslationText("Translate again")) },
                            )
                        }
                        ListItem(
                            modifier =
                                Modifier
                                    .clickable {
                                        shareMedia(current)
                                        state.setShowSheet(false)
                                    },
                            leadingContent = {
                                FAIcon(
                                    FontAwesomeIcons.Solid.ShareNodes,
                                    contentDescription = null,
                                    modifier = Modifier.size(24.dp),
                                )
                            },
                            colors =
                                ListItemDefaults.colors(
                                    containerColor = Color.Transparent,
                                ),
                            elevation = ListItemDefaults.elevation(),
                            content = {
                                Text(stringResource(id = R.string.media_menu_share_image))
                            },
                        )
                    }
                }

                medias.onSuccess { medias ->
                    val label = stringResource(R.string.media_menu_media_link)
                    val current = medias.getOrNull(state.currentPage) ?: return@onSuccess
                    ListItem(
                        modifier =
                            Modifier
                                .clickable {
                                    scope.launch {
                                        val url = current.url
                                        clipboard.setClipEntry(
                                            ClipEntry(
                                                ClipData.newPlainText(
                                                    label,
                                                    url,
                                                ),
                                            ),
                                        )
                                        state.setShowSheet(false)
                                    }
                                },
                        leadingContent = {
                            FAIcon(
                                FontAwesomeIcons.Solid.Copy,
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                            )
                        },
                        colors =
                            ListItemDefaults.colors(
                                containerColor = Color.Transparent,
                            ),
                        elevation = ListItemDefaults.elevation(),
                        content = {
                            Text(stringResource(id = R.string.media_menu_copy_link))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaViewerPlaybackTheme(content: @Composable () -> Unit) {
    MediaViewerPlayback {
        FlareTheme(darkTheme = true, content = content)
    }
}

@Composable
private fun MediaPageSlider(
    pageCount: Int,
    currentPage: Int,
    onPageSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val maxPage = (pageCount - 1).coerceAtLeast(0)
    var isDragging by remember { mutableStateOf(false) }
    val sliderState =
        remember(pageCount) {
            SliderState(
                value = currentPage.coerceIn(0, maxPage).toFloat(),
                steps = (pageCount - 2).coerceAtLeast(0),
                trackRange = 0f..maxPage.toFloat(),
            )
        }
    LaunchedEffect(currentPage, maxPage, isDragging) {
        if (!isDragging) {
            sliderState.value = currentPage.coerceIn(0, maxPage).toFloat()
        }
    }

    val sliderPage = sliderState.value.roundToInt().coerceIn(0, maxPage)
    val positionLabel = stringResource(R.string.media_page_position)
    val pageDescription = stringResource(R.string.media_page_of, sliderPage + 1, pageCount)
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = (sliderPage + 1).toString(),
            style = MaterialTheme.typography.labelMedium,
        )
        Slider(
            state = sliderState,
            onValueChange = { value ->
                val page = value.roundToInt().coerceIn(0, maxPage)
                isDragging = true
                sliderState.value = page.toFloat()
                if (page != currentPage) {
                    onPageSelected(page)
                }
            },
            onValueChangeFinished = {
                val page = sliderState.value.roundToInt().coerceIn(0, maxPage)
                isDragging = false
                if (page != currentPage) {
                    onPageSelected(page)
                }
            },
            modifier =
                Modifier
                    .weight(1f)
                    .semantics {
                        contentDescription = positionLabel
                        stateDescription = pageDescription
                    },
        )
        Text(
            text = pageCount.toString(),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlayerControl(
    player: ExoPlayer,
    selectedSpeed: VideoPlaybackSpeed,
    onSpeedSelected: ((VideoPlaybackSpeed) -> Unit)?,
    modifier: Modifier = Modifier,
    isFastPlayback: Boolean = false,
) {
    val playPauseButtonState = rememberPlayPauseButtonState(player)
    val playbackPositionLabel = stringResource(R.string.media_playback_position)
    var isLoaded by remember { mutableStateOf(false) }
    LaunchedEffect(player) {
        while (!isLoaded) {
            isLoaded = player.playbackState == androidx.media3.common.Player.STATE_READY
            awaitFrame()
        }
    }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AnimatedVisibility(
            visible = isFastPlayback,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Row(
                modifier =
                    Modifier
                        .padding(top = 8.dp)
                        .background(Color.Black.copy(alpha = 0.65f), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FAIcon(
                    FontAwesomeIcons.Solid.GaugeHigh,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = Color.White,
                )
                Text(
                    VideoPlaybackSpeed.DOUBLE.label,
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!isLoaded) {
                LinearWavyProgressIndicator(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                )
            } else {
                var time by remember { mutableStateOf("") }
                var isSliderChanging by remember {
                    mutableStateOf(false)
                }
                val sliderState = rememberSliderState()
                if (!isSliderChanging) {
                    LaunchedEffect(player, playPauseButtonState.showPlay) {
                        while (true) {
                            val duration = player.duration.coerceAtLeast(0)
                            val position = player.currentPosition.coerceIn(0, duration)
                            sliderState.value = if (duration > 0) position.toFloat() / duration else 0f
                            time =
                                buildString {
                                    append(position.milliseconds.humanize())
                                    append(" / ")
                                    append(duration.milliseconds.humanize())
                                }
                            if (playPauseButtonState.showPlay) break
                            awaitFrame()
                        }
                    }
                }
                PlatformIconButton(
                    onClick = {
                        playPauseButtonState.onClick()
                    },
                    enabled = playPauseButtonState.isEnabled,
                ) {
                    Icon(
                        if (playPauseButtonState.showPlay) {
                            FontAwesomeIcons.Solid.Play
                        } else {
                            FontAwesomeIcons.Solid.Pause
                        },
                        contentDescription =
                            stringResource(
                                if (playPauseButtonState.showPlay) {
                                    R.string.media_play
                                } else {
                                    R.string.media_pause
                                },
                            ),
                        modifier = Modifier.size(16.dp),
                    )
                }
                Slider(
                    state = sliderState,
                    onValueChange = {
                        isSliderChanging = true
                        sliderState.value = it
                        time =
                            buildString {
                                append((player.duration * it).toLong().milliseconds.humanize())
                                append(" / ")
                                append(player.duration.milliseconds.humanize())
                            }
                    },
                    onValueChangeFinished = {
                        player.seekTo((player.duration * sliderState.value).toLong())
                        isSliderChanging = false
                    },
                    modifier =
                        Modifier
                            .weight(1f)
                            .semantics {
                                contentDescription = playbackPositionLabel
                            },
                )
                Text(time)
                if (onSpeedSelected != null) PlaybackSpeedMenu(selectedSpeed, onSpeedSelected)
                Spacer(Modifier.width(screenHorizontalPadding))
            }
        }
    }
}

@Composable
private fun PlaybackSpeedMenu(
    selectedSpeed: VideoPlaybackSpeed,
    onSpeedSelected: (VideoPlaybackSpeed) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val label = stringResource(R.string.media_playback_speed)
    Box {
        PlatformTextButton(
            onClick = { expanded = true },
            modifier =
                Modifier.semantics {
                    contentDescription = label
                    stateDescription = selectedSpeed.label
                },
        ) {
            Text(selectedSpeed.label, maxLines = 1)
        }
        FlareDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            VideoPlaybackSpeed.entries.forEach { speed ->
                DropdownMenuItem(
                    text = { Text(speed.label) },
                    onClick = {
                        onSpeedSelected(speed)
                        expanded = false
                    },
                    modifier = Modifier.semantics { selected = selectedSpeed == speed },
                    trailingIcon = {
                        if (selectedSpeed == speed) {
                            FAIcon(FontAwesomeIcons.Solid.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun VideoGestureOverlay(
    player: ExoPlayer,
    onClick: () -> Unit,
    onFastPlaybackChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnFastPlaybackChanged by rememberUpdatedState(onFastPlaybackChanged)
    var seekFeedback by remember { mutableStateOf<SeekFeedback?>(null) }
    var seekFeedbackVersion by remember { mutableIntStateOf(0) }
    var fastPlaybackWasPlaying by remember { mutableStateOf(false) }
    var isFastPlayback by remember { mutableStateOf(false) }

    fun showSeekFeedback(feedback: SeekFeedback) {
        seekFeedback = feedback
        seekFeedbackVersion += 1
    }

    fun beginFastPlayback() {
        if (isFastPlayback) return
        fastPlaybackWasPlaying = player.isPlaying
        if (!player.isPlaying) {
            player.play()
        }
        isFastPlayback = true
        currentOnFastPlaybackChanged(true)
    }

    fun endFastPlayback() {
        if (!isFastPlayback) return
        if (!fastPlaybackWasPlaying) {
            player.pause()
        }
        isFastPlayback = false
        currentOnFastPlaybackChanged(false)
    }

    LaunchedEffect(seekFeedbackVersion) {
        if (seekFeedbackVersion > 0) {
            delay(SEEK_FEEDBACK_VISIBLE_MS)
            seekFeedback = null
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { endFastPlayback() }
    androidx.compose.runtime.DisposableEffect(player) {
        onDispose {
            if (isFastPlayback) {
                currentOnFastPlaybackChanged(false)
            }
        }
    }

    Box(
        modifier =
            modifier
                .pointerInput(player) {
                    detectTapGestures(
                        onTap = {
                            currentOnClick()
                        },
                        onDoubleTap = { offset ->
                            if (offset.x < size.width / 2f) {
                                player.seekBy(-SEEK_INTERVAL_MS)
                                showSeekFeedback(SeekFeedback.Backward)
                            } else {
                                player.seekBy(SEEK_INTERVAL_MS)
                                showSeekFeedback(SeekFeedback.Forward)
                            }
                        },
                        onLongPress = {},
                        onPress = {
                            var longPressStarted = false
                            coroutineScope {
                                val longPressJob =
                                    launch {
                                        delay(LONG_PRESS_DELAY_MS)
                                        longPressStarted = true
                                        beginFastPlayback()
                                    }
                                try {
                                    tryAwaitRelease()
                                } finally {
                                    longPressJob.cancel()
                                    if (longPressStarted) {
                                        endFastPlayback()
                                    }
                                }
                            }
                        },
                    )
                },
    ) {
        SeekFeedbackOverlay(seekFeedback)
    }
}

@Composable
private fun SeekFeedbackOverlay(feedback: SeekFeedback?) {
    Box(
        modifier = Modifier.fillMaxSize(),
    ) {
        AnimatedVisibility(
            visible = feedback == SeekFeedback.Backward,
            modifier =
                Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 56.dp),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            SeekFeedbackContent(SeekFeedback.Backward)
        }
        AnimatedVisibility(
            visible = feedback == SeekFeedback.Forward,
            modifier =
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 56.dp),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            SeekFeedbackContent(SeekFeedback.Forward)
        }
    }
}

@Composable
private fun SeekFeedbackContent(feedback: SeekFeedback) {
    Column(
        modifier =
            Modifier
                .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FAIcon(
            when (feedback) {
                SeekFeedback.Backward -> FontAwesomeIcons.Solid.Backward
                SeekFeedback.Forward -> FontAwesomeIcons.Solid.Forward
            },
            contentDescription =
                stringResource(
                    when (feedback) {
                        SeekFeedback.Backward -> R.string.seek_backward_5_seconds
                        SeekFeedback.Forward -> R.string.seek_forward_5_seconds
                    },
                ),
            modifier = Modifier.size(32.dp),
            tint = Color.White,
        )
        Text(
            "5s",
            color = Color.White,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

private enum class SeekFeedback {
    Backward,
    Forward,
}

private fun ExoPlayer.seekBy(offsetMs: Long) {
    val durationMs = duration.takeIf { it > 0L && it != C.TIME_UNSET }
    val targetMs = currentPosition + offsetMs
    seekTo(
        if (durationMs != null) {
            targetMs.coerceIn(0L, durationMs)
        } else {
            targetMs.coerceAtLeast(0L)
        },
    )
}

private const val SEEK_INTERVAL_MS = 5_000L
private const val LONG_PRESS_DELAY_MS = 350L
private const val SEEK_FEEDBACK_VISIBLE_MS = 450L
private const val NORMAL_PLAYBACK_SPEED = 1f
private const val FAST_PLAYBACK_SPEED = 2f
private const val MEDIA_VIEWER_PRESENTER_KEY = "media_viewer"

internal class ViewerImageLoad {
    var fraction by mutableStateOf<Float?>(null)
    var finished by mutableStateOf(false)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ImageLoadingIndicator(
    pending: Boolean,
    progress: () -> Float?,
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(pending) {
        if (pending) delay(300)
        visible = pending
    }
    AnimatedVisibility(
        visible = visible && pending,
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        val description = stringResource(R.string.media_image_loading)
        val fraction = progress()
        val indicatorSize = IconButtonDefaults.smallContainerSize()
        Box(
            Modifier.size(indicatorSize).clearAndSetSemantics {
                contentDescription = description
                progressBarRangeInfo = fraction?.let { ProgressBarRangeInfo(it, 0f..1f) } ?: ProgressBarRangeInfo.Indeterminate
            },
        ) {
            LiquidGlassLoadingIndicator(
                modifier = Modifier.matchParentSize(),
                contained = true,
                size = indicatorSize.width,
                progress = fraction?.let { { it } },
            )
        }
    }
}

@OptIn(ExperimentalTelephotoApi::class, ExperimentalSharedTransitionApi::class)
@Composable
internal fun ImageItem(
    media: UiMedia?,
    description: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    setLockPager: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onLoadError: () -> Unit = {},
    translating: Boolean = false,
    sharedElementKey: MediaSharedElementKey? = null,
    suppressContentDuringTransition: Boolean = false,
    onOriginalLoad: ((ViewerImageLoad) -> Unit)? = null,
) {
    val loadingEffect by animateFloatAsState(
        targetValue = if (translating) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "Image translation loading",
    )
    val loadingDescription = stringResource(R.string.image_translation_loading)
    val currentOnLoadError by rememberUpdatedState(onLoadError)
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongClick by rememberUpdatedState(onLongClick)
    val currentSetLockPager by rememberUpdatedState(setLockPager)
    val scope = rememberCoroutineScope()
    val zoomableState =
        rememberZoomableState(zoomSpec = ZoomSpec(maxZoomFactor = 10f))
    val imageState = rememberZoomableImageState(zoomableState)
    LaunchedEffect(zoomableState.zoomFraction) {
        zoomableState.zoomFraction?.let {
            currentSetLockPager(it > 0.01f)
        } ?: currentSetLockPager(false)
    }
    BackHandler(
        enabled = (zoomableState.zoomFraction ?: 0f) > 0.01f,
    ) {
        scope.launch {
            zoomableState.resetZoom()
        }
    }
    var retry by remember(media) { mutableIntStateOf(0) }
    val baseRequest = rememberMediaImageRequest(media, crossfade = false, retry = retry)
    if (baseRequest.mediaRouteFailed) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Button(onClick = { retry++ }) {
                Text(stringResource(R.string.status_loadmore_error_retry))
            }
        }
        return
    }
    var imageAspect by remember(baseRequest) { mutableFloatStateOf(0f) }
    var previousCacheKey by remember(baseRequest) { mutableStateOf<MemoryCache.Key?>(null) }
    val currentMediaKey by rememberUpdatedState(baseRequest.memoryCacheKey)
    val load = remember(baseRequest) { ViewerImageLoad() }
    var requestEnded by remember(baseRequest) { mutableStateOf(false) }
    val trackDownload = onOriginalLoad != null && media?.isRemote == true
    val request =
        remember(baseRequest, trackDownload) {
            val requestedKey = baseRequest.memoryCacheKey
            baseRequest
                .newBuilder()
                .size(Size.ORIGINAL)
                .apply {
                    previousCacheKey?.let { placeholderMemoryCacheKey(it) }
                    if (trackDownload) onMediaDownloadProgress { load.fraction = it }
                }.listener(onError = { _, _ ->
                    if (requestedKey == currentMediaKey && baseRequest.data == media?.url) {
                        load.finished = true
                        requestEnded = true
                        currentOnLoadError()
                    }
                }, onSuccess = { _, result ->
                    if (requestedKey == currentMediaKey) {
                        previousCacheKey = result.memoryCacheKey
                        requestEnded = true
                        if (result.image.width > 0) imageAspect = result.image.height.toFloat() / result.image.width
                    }
                })
                .build()
        }
    val isLongImage = imageAspect > 19.5f / 9f
    val alignment = if (isLongImage) Alignment.TopCenter else Alignment.Center
    val contentScale = if (isLongImage) ContentScale.FillWidth else ContentScale.Fit
    if (onOriginalLoad != null) {
        val displayed = requestEnded && imageState.isImageDisplayed
        SideEffect {
            if (displayed) load.finished = true
            onOriginalLoad(load)
        }
    }
    val imageHazeState = rememberHazeState()
    val sharedTransitionScope = LocalSharedTransitionScope.current
    val sharedElementCoordinator = LocalMediaSharedElementCoordinator.current
    val isSharedTransitionActive =
        sharedElementKey != null &&
            (
                sharedTransitionScope?.isTransitionActive == true ||
                    (sharedElementCoordinator?.isTransitioning == true && sharedElementCoordinator.activeKey == sharedElementKey)
            )
    val hideZoomableImage = isSharedTransitionActive || suppressContentDuringTransition
    val knownMediaRatio =
        when (media) {
            is UiMedia.Image -> if (media.width > 0f && media.height > 0f) media.width / media.height else null
            is UiMedia.Gif -> if (media.width > 0f && media.height > 0f) media.width / media.height else null
            is UiMedia.Video -> if (media.width > 0f && media.height > 0f) media.width / media.height else null
            is UiMedia.Ugoira -> if (media.width > 0f && media.height > 0f) media.width / media.height else null
            is UiMedia.Audio, null -> null
        }
    val widthToHeightRatio =
        when {
            imageAspect > 0f -> 1f / imageAspect
            knownMediaRatio != null && knownMediaRatio.isFinite() && knownMediaRatio > 0f -> knownMediaRatio
            else -> sharedElementKey?.let(::recordedMediaSharedElementAspectRatio)
        }
    val sharedBoundsModifier =
        if (widthToHeightRatio != null && !isLongImage) {
            Modifier.aspectRatio(widthToHeightRatio)
        } else {
            Modifier.fillMaxSize()
        }

    Box(modifier, contentAlignment = alignment) {
        ZoomableAsyncImage(
            model = request,
            contentDescription = description,
            state = imageState,
            modifier =
                Modifier
                    .matchParentSize()
                    .hazeSource(imageHazeState)
                    .blur((8 * loadingEffect).dp)
                    .alpha(
                        if (hideZoomableImage) {
                            0f
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            1f
                        } else {
                            1f - 0.2f * loadingEffect
                        },
                    ),
            contentScale = contentScale,
            alignment = alignment,
            onClick = {
                currentOnClick()
            },
            onLongClick = {
                currentOnLongClick()
            },
            onDoubleClick = DoubleClickToZoomListener.cycle(2f),
        )
        if (sharedElementKey != null) {
            Box(
                modifier =
                    Modifier
                        .align(alignment)
                        .then(sharedBoundsModifier)
                        .mediaSharedElementTarget(key = sharedElementKey)
                        .alpha(if (isSharedTransitionActive) 1f else 0f),
            ) {
                AsyncImage(
                    model = request,
                    contentDescription = null,
                    contentScale = if (isLongImage) ContentScale.FillWidth else ContentScale.Crop,
                    alignment = alignment,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        AnimatedVisibility(
            visible = translating || (media != null && !media.isRemote && !requestEnded),
            modifier = Modifier.align(Alignment.Center),
            enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
        ) {
            CompositionLocalProvider(LocalSurfaceHazeState provides imageHazeState) {
                LiquidGlassLoadingIndicator(
                    contained = true,
                    modifier = if (translating) Modifier.semantics { contentDescription = loadingDescription } else Modifier,
                )
            }
        }
    }
}

@Composable
private fun statusMediaPresenter(
    statusKey: MicroBlogKey,
    accountType: AccountType,
) = run {
    val state =
        remember(accountType, statusKey) {
            StatusPresenter(accountType = accountType, statusKey = statusKey)
        }.invoke()
    // Prevent media changes after the first successful load so the visible page stays stable.
    var firstMediaList by remember(accountType, statusKey) { mutableStateOf<UiState.Success<ImmutableList<UiMedia>>?>(null) }
    val medias =
        firstMediaList ?: state.status.map {
            it
                .contentPostOrNull()
                ?.images
                .orEmpty()
                .toImmutableList()
        }
    if (firstMediaList == null && medias is UiState.Success) {
        SideEffect { firstMediaList = medias }
    }
    object {
        val status = state.status
        val medias = medias
    }
}

@OptIn(ExperimentalCoilApi::class)
@Composable
private fun mediaViewerPresenter(
    initialIndex: Int,
    scope: CoroutineScope = koinInject(),
    mediaDownloadManager: AndroidDownloadManager = koinInject(),
) = run {
    var showSheet by remember {
        mutableStateOf(false)
    }
    var showUi by remember {
        mutableStateOf(true)
    }
    var lockPager by remember {
        mutableStateOf(false)
    }
    var isLandscapeViewing by remember {
        mutableStateOf(false)
    }
    var originalOrientation: Int? by remember {
        mutableStateOf<Int?>(null)
    }
    var currentPage by remember {
        mutableIntStateOf(initialIndex)
    }
    object {
        val showUi = showUi
        val currentPage = currentPage
        val lockPager = lockPager
        val showSheet = showSheet
        val isLandscapeViewing = isLandscapeViewing
        val originalOrientation = originalOrientation

        fun setShowSheet(value: Boolean) {
            showSheet = value
        }

        fun setShowUi(value: Boolean) {
            if (!lockPager) {
                showUi = value
            }
        }

        fun setCurrentPage(value: Int) {
            currentPage = value
        }

        fun setLockPager(value: Boolean) {
            lockPager = value
        }

        fun setLandscapeViewing(value: Boolean) {
            isLandscapeViewing = value
        }

        fun setOriginalOrientation(value: Int?) {
            originalOrientation = value
        }

        fun save(
            data: UiMedia,
            fileName: String,
            context: Context,
        ) {
            when (data) {
                is UiMedia.Audio -> download(data, fileName, context)
                is UiMedia.Gif -> download(data, fileName, context)
                is UiMedia.Image -> saveImage(data, fileName, context)
                is UiMedia.Video -> download(data, fileName, context)
                is UiMedia.Ugoira -> scope.launch { mediaDownloadManager.saveUgoira(data, fileName) }
            }
        }

        fun saveAll(
            media: Map<String, UiMedia>,
            context: Context,
        ) {
            scope.launch {
                withContext(Dispatchers.Main) {
                    Toast
                        .makeText(
                            context,
                            context.getString(R.string.media_download_started),
                            Toast.LENGTH_SHORT,
                        ).show()
                }
                val result =
                    runCatching {
                        mediaDownloadManager.downloadAllMedia(media)
                    }.getOrNull()
                withContext(Dispatchers.Main) {
                    Toast
                        .makeText(
                            context,
                            context.getString(
                                if (result != null && result.failedFileNames.isEmpty()) {
                                    R.string.media_save_success
                                } else {
                                    R.string.media_save_fail
                                },
                            ),
                            Toast.LENGTH_SHORT,
                        ).show()
                }
            }
        }

        fun shareMedia(
            data: UiMedia,
            fileName: String,
            context: Context,
        ) {
            when (data) {
                is UiMedia.Audio -> {}

                is UiMedia.Gif -> {}

                is UiMedia.Image -> {
                    scope.launch {
                        shareImageMedia(
                            context = context,
                            media = data,
                            fileName = fileName,
                        )
                    }
                }

                is UiMedia.Video, is UiMedia.Ugoira -> {}
            }
        }

        fun download(
            media: UiMedia,
            fileName: String,
            context: Context,
        ) {
            scope.launch {
                mediaDownloadManager.downloadMedia(
                    media = media,
                    fileName = fileName,
                    callback =
                        object : AndroidDownloadManager.DownloadCallback {
                            override fun onDownloadStarted(downloadId: Long) {
                                scope.launch {
                                    withContext(Dispatchers.Main) {
                                        Toast
                                            .makeText(
                                                context,
                                                context.getString(R.string.media_download_started),
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                    }
                                }
                            }

                            override fun onDownloadSuccess(downloadId: Long) {
                                scope.launch {
                                    withContext(Dispatchers.Main) {
                                        Toast
                                            .makeText(
                                                context,
                                                context.getString(R.string.media_save_success),
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                    }
                                }
                            }

                            override fun onDownloadFailed(downloadId: Long) {
                                scope.launch {
                                    withContext(Dispatchers.Main) {
                                        Toast
                                            .makeText(
                                                context,
                                                context.getString(R.string.media_save_fail),
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                    }
                                }
                            }
                        },
                )
            }
        }

        fun saveImage(
            media: UiMedia.Image,
            fileName: String,
            context: Context,
        ) {
            scope.launch {
                if (!media.hasValidMediaRoute()) {
                    Toast.makeText(context, R.string.media_save_fail, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                context.imageLoader.diskCache?.openSnapshot(media.cacheKey)?.use {
                    val success =
                        mediaDownloadManager.saveImageFile(
                            file = it.data.toFile(),
                            fileName = fileName,
                        )
                    withContext(Dispatchers.Main) {
                        Toast
                            .makeText(
                                context,
                                context.getString(
                                    if (success) {
                                        R.string.media_save_success
                                    } else {
                                        R.string.media_save_fail
                                    },
                                ),
                                Toast.LENGTH_SHORT,
                            ).show()
                    }
                } ?: run { download(media, fileName, context) }
            }
        }
    }
}
