package dev.dimension.flare.ui.screen.status.action

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ComposeUiFlags
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import compose.icons.FontAwesomeIcons
import compose.icons.fontawesomeicons.Solid
import compose.icons.fontawesomeicons.solid.AngleRight
import dev.dimension.flare.R
import dev.dimension.flare.data.model.TimelineMediaLayout
import dev.dimension.flare.data.model.appearance.TimelineAppearance
import dev.dimension.flare.model.AccountType
import dev.dimension.flare.model.MicroBlogKey
import dev.dimension.flare.ui.FlareApp
import dev.dimension.flare.ui.component.FAIcon
import dev.dimension.flare.ui.component.FloatingVideoMiniPlayerHost
import dev.dimension.flare.ui.component.LocalMediaSharedElementCoordinator
import dev.dimension.flare.ui.component.LocalSharedElementHostIdentity
import dev.dimension.flare.ui.component.LocalSharedTransitionScope
import dev.dimension.flare.ui.component.LocalTimelineAppearance
import dev.dimension.flare.ui.component.MediaSharedElementCoordinator
import dev.dimension.flare.ui.component.RefreshWaveHost
import dev.dimension.flare.ui.component.currentSharedElementHostIdentity
import dev.dimension.flare.ui.component.platform.PlatformFilledTonalButton
import dev.dimension.flare.ui.component.status.StatusItem
import dev.dimension.flare.ui.component.status.StatusShareContent
import dev.dimension.flare.ui.model.UiHandle
import dev.dimension.flare.ui.model.UiIcon
import dev.dimension.flare.ui.model.UiMedia
import dev.dimension.flare.ui.model.UiState
import dev.dimension.flare.ui.model.UiTimelineV2
import dev.dimension.flare.ui.model.UiTranslatableText
import dev.dimension.flare.ui.model.asType
import dev.dimension.flare.ui.model.createSampleStatus
import dev.dimension.flare.ui.model.createSampleUser
import dev.dimension.flare.ui.presenter.status.StatusSharePresenter
import dev.dimension.flare.ui.render.toUiPlainText
import dev.dimension.flare.ui.screen.share.ShareCardSheet
import dev.dimension.flare.ui.theme.FlareTheme
import dev.dimension.flare.ui.theme.last
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import java.io.File

@OptIn(
    ExperimentalComposeUiApi::class,
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalSharedTransitionApi::class,
)
class StatusShareSheetMediaTest {
    @get:Rule(order = 0)
    val mediaQueries: ExternalResource =
        object : ExternalResource() {
            private val previous = ComposeUiFlags.isMediaQueryIntegrationEnabled

            override fun before() {
                ComposeUiFlags.isMediaQueryIntegrationEnabled = true
            }

            override fun after() {
                ComposeUiFlags.isMediaQueryIntegrationEnabled = previous
            }
        }

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private fun sampleXPost(
        id: String = "1890000000000000001",
        text: String = "Hello from X!",
        images: ImmutableList<UiMedia> = persistentListOf(),
    ): UiTimelineV2.Post {
        val statusKey = MicroBlogKey(id, "x.com")
        val user =
            createSampleUser().copy(
                key = MicroBlogKey("42", "x.com"),
                nameInternal = "Alice".toUiPlainText(),
                handle = UiHandle(raw = "alice", host = "x.com", displayOverride = "@alice"),
                platformId = "xQt",
                platformIcon = UiIcon.X.asType(),
                url = "https://x.com/alice",
            )
        return createSampleStatus(user).copy(
            platformId = "xQt",
            statusKey = statusKey,
            accountType = AccountType.Specific(MicroBlogKey("me", "x.com")),
            content = UiTranslatableText(original = text.toUiPlainText()),
            images = images,
        )
    }

    @Test
    fun shareSheetWithMountedXMediaPostDoesNotCrashAcrossModalWindow() {
        val post =
            sampleXPost(
                images =
                    persistentListOf(
                        UiMedia.Image(
                            url = "https://pbs.twimg.com/media/sample1.jpg",
                            previewUrl = "https://pbs.twimg.com/media/sample1.jpg",
                            description = null,
                            height = 600f,
                            width = 800f,
                            sensitive = false,
                        ),
                        UiMedia.Image(
                            url = "https://pbs.twimg.com/media/sample2.jpg",
                            previewUrl = "https://pbs.twimg.com/media/sample2.jpg",
                            description = null,
                            height = 600f,
                            width = 800f,
                            sensitive = false,
                        ),
                    ),
            )
        var fxEmbedClicked by mutableStateOf(false)
        var fixvxClicked by mutableStateOf(false)
        compose.setContent {
            FlareApp {
                FlareTheme {
                    FloatingVideoMiniPlayerHost {
                        RefreshWaveHost {
                            val coordinator = remember { MediaSharedElementCoordinator() }
                            SharedTransitionLayout {
                                val hostIdentity = currentSharedElementHostIdentity()
                                CompositionLocalProvider(
                                    LocalSharedTransitionScope provides this,
                                    LocalMediaSharedElementCoordinator provides coordinator,
                                    LocalSharedElementHostIdentity provides hostIdentity,
                                    LocalTimelineAppearance provides
                                        TimelineAppearance.Default.copy(mediaLayout = TimelineMediaLayout.Carousel),
                                ) {
                                    // Underlying timeline post mounted in the host SharedTransitionLayout window.
                                    StatusItem(item = post)

                                    val sheetState =
                                        rememberBottomSheetState(
                                            initialValue = SheetValue.Expanded,
                                            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
                                        )
                                    ModalBottomSheet(
                                        onDismissRequest = {},
                                        sheetState = sheetState,
                                    ) {
                                        ShareCardSheet(
                                            isReady = true,
                                            shareUrl = "https://x.com/alice/status/1890000000000000001",
                                            fileNamePrefix = "status",
                                            fileKey = post.statusKey.toString(),
                                            imageLoadingKey = post,
                                            onBack = {},
                                            extraActionButtons = {
                                                PlatformFilledTonalButton(onClick = { fxEmbedClicked = true }) {
                                                    Text(text = stringResource(id = R.string.status_menu_share_via_fxembed))
                                                }
                                                PlatformFilledTonalButton(onClick = { fixvxClicked = true }) {
                                                    Text(text = stringResource(id = R.string.status_menu_share_via_fixvx))
                                                }
                                            },
                                            extraOptionItem = { enabled ->
                                                SegmentedListItem(
                                                    onClick = {},
                                                    enabled = enabled,
                                                    shapes = ListItemDefaults.last(),
                                                    content = { Text(stringResource(R.string.share_replies_title)) },
                                                    trailingContent = {
                                                        Row(
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                        ) {
                                                            Text(stringResource(R.string.share_replies_count, 0))
                                                            FAIcon(
                                                                FontAwesomeIcons.Solid.AngleRight,
                                                                contentDescription = null,
                                                                modifier = Modifier.size(16.dp),
                                                            )
                                                        }
                                                    },
                                                )
                                            },
                                        ) {
                                            StatusShareContent(status = post, statusKey = post.statusKey, replies = emptyList())
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        compose
            .onNodeWithText(ctx.getString(R.string.status_menu_share_via_fxembed))
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        compose
            .onNodeWithText(ctx.getString(R.string.status_menu_share_via_fixvx))
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        compose.onNodeWithText(ctx.getString(R.string.status_share_sheet_preview_content)).performScrollTo().performClick()
        compose.onNodeWithText(ctx.getString(R.string.settings_appearance_theme_dark)).performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(fxEmbedClicked)
        assertTrue(fixvxClicked)
    }

    @Test
    fun hostWindowGuardPreventsCrossWindowSharedElementCrashInRawModalSheet() {
        val post =
            sampleXPost(
                id = "1890000000000000002",
                images =
                    persistentListOf(
                        UiMedia.Image(
                            url = "https://pbs.twimg.com/media/raw_modal.jpg",
                            previewUrl = "https://pbs.twimg.com/media/raw_modal.jpg",
                            description = null,
                            height = 600f,
                            width = 800f,
                            sensitive = false,
                        ),
                    ),
            )
        compose.setContent {
            FlareApp {
                FlareTheme {
                    val coordinator = remember { MediaSharedElementCoordinator() }
                    SharedTransitionLayout {
                        val hostIdentity = currentSharedElementHostIdentity()
                        CompositionLocalProvider(
                            LocalSharedTransitionScope provides this,
                            LocalMediaSharedElementCoordinator provides coordinator,
                            LocalSharedElementHostIdentity provides hostIdentity,
                        ) {
                            StatusItem(item = post)
                            ModalBottomSheet(
                                onDismissRequest = {},
                                sheetState =
                                    rememberBottomSheetState(
                                        initialValue = SheetValue.Expanded,
                                        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
                                    ),
                            ) {
                                // Intentionally does not wrap with WithoutMediaSharedElement to verify the host guard.
                                StatusItem(item = post)
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun shareSheetWithVideoLongCaptureAndReplySheetDoesNotCrash() {
        val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        val videoFile = File(targetContext.cacheDir, "share_regression_handoff.mp4")
        InstrumentationRegistry.getInstrumentation().context.assets.open("handoff.mp4").use { input ->
            videoFile.outputStream().use { output -> input.copyTo(output) }
        }
        val longText = (1..200).joinToString("\n") { "Line $it of a long X post with video." }
        val post =
            sampleXPost(
                id = "1890000000000000003",
                text = longText,
                images =
                    persistentListOf(
                        UiMedia.Video(
                            url = videoFile.toURI().toString(),
                            thumbnailUrl = "https://pbs.twimg.com/ext_tw_video_thumb/sample.jpg",
                            description = null,
                            height = 720f,
                            width = 1280f,
                        ),
                    ),
            )
        val reply =
            sampleXPost(
                id = "1890000000000000004",
                text = "Reply with photo",
                images =
                    persistentListOf(
                        UiMedia.Image(
                            url = "https://pbs.twimg.com/media/reply.jpg",
                            previewUrl = "https://pbs.twimg.com/media/reply.jpg",
                            description = null,
                            height = 400f,
                            width = 600f,
                            sensitive = false,
                        ),
                    ),
            )
        var showReplySheet by mutableStateOf(true)
        val fakeReplyState =
            object : StatusSharePresenter.State {
                override val status: UiState<UiTimelineV2> = UiState.Success(post)
                override val replies: ImmutableList<UiTimelineV2> = persistentListOf(reply)
                override val selectedReplies: ImmutableList<UiTimelineV2> = persistentListOf()
                override val expandableReplies: ImmutableList<MicroBlogKey> = persistentListOf()
                override val selecting: Boolean = showReplySheet
                override val selectedCount: Int = 0
                override val loading: Boolean = false
                override val error: Throwable? = null
                override val hasMore: Boolean = false

                override fun isSelected(key: MicroBlogKey): Boolean = false

                override fun selectReplies() {
                    showReplySheet = true
                }

                override fun toggleReply(key: MicroBlogKey) {}

                override fun clearSelection() {}

                override fun cancelSelection() {
                    showReplySheet = false
                }

                override fun confirmSelection() {
                    showReplySheet = false
                }

                override fun loadMore() {}

                override fun loadReplyChildren(key: MicroBlogKey) {}
            }

        compose.setContent {
            FlareApp {
                FlareTheme {
                    FloatingVideoMiniPlayerHost {
                        RefreshWaveHost {
                            val coordinator = remember { MediaSharedElementCoordinator() }
                            SharedTransitionLayout {
                                val hostIdentity = currentSharedElementHostIdentity()
                                CompositionLocalProvider(
                                    LocalSharedTransitionScope provides this,
                                    LocalMediaSharedElementCoordinator provides coordinator,
                                    LocalSharedElementHostIdentity provides hostIdentity,
                                ) {
                                    StatusItem(item = post)
                                    StatusItem(item = reply)
                                    if (showReplySheet) {
                                        StatusShareReplySheet(fakeReplyState)
                                    }
                                    ModalBottomSheet(
                                        onDismissRequest = {},
                                        sheetState =
                                            rememberBottomSheetState(
                                                initialValue = SheetValue.Expanded,
                                                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
                                            ),
                                    ) {
                                        ShareCardSheet(
                                            isReady = true,
                                            shareUrl = "https://x.com/alice/status/1890000000000000003",
                                            fileNamePrefix = "status",
                                            fileKey = post.statusKey.toString(),
                                            imageLoadingKey = post,
                                            onBack = {},
                                        ) {
                                            StatusShareContent(status = post, statusKey = post.statusKey, replies = listOf(reply))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText(targetContext.getString(R.string.share_replies_done)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(targetContext.getString(R.string.media_menu_share_image)).performScrollTo().performClick()
        compose.waitForIdle()
    }
}
