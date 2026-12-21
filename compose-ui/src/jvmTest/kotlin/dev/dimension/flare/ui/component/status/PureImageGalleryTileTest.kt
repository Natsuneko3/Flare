package dev.dimension.flare.ui.component.status

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.dimension.flare.data.model.TimelineDisplayMode
import dev.dimension.flare.data.model.appearance.TimelineAppearance
import dev.dimension.flare.model.AccountType
import dev.dimension.flare.model.MicroBlogKey
import dev.dimension.flare.ui.component.LocalNetworkImageAllowHardware
import dev.dimension.flare.ui.component.LocalTimelineAppearance
import dev.dimension.flare.ui.model.UiHandle
import dev.dimension.flare.ui.model.UiMedia
import dev.dimension.flare.ui.model.UiTimelineV2
import dev.dimension.flare.ui.model.UiTranslatableText
import dev.dimension.flare.ui.model.createSampleStatus
import dev.dimension.flare.ui.model.createSampleUser
import dev.dimension.flare.ui.render.toUiPlainText
import dev.dimension.flare.ui.route.DeeplinkRoute
import io.github.composefluent.FluentTheme
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import java.awt.image.BufferedImage
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull

class PureImageGalleryTileTest {
    @get:Rule
    val compose = createComposeRule()

    private fun tempImageUri(): String {
        val file = Files.createTempFile("pinterest-tile", ".png").toFile().apply { deleteOnExit() }
        ImageIO.write(BufferedImage(12, 18, BufferedImage.TYPE_INT_RGB), "png", file)
        return file.toPath().toUri().toString()
    }

    private fun samplePinterestPost(
        images: List<UiMedia>,
        authorName: String = "Sakura Creator",
        authorHandle: String = "sakura_pin",
        bodyText: String = "Anime Scenery Wallpaper Description",
    ): UiTimelineV2.Post {
        val accountKey = MicroBlogKey("84210987654321", "www.pinterest.com")
        val user =
            createSampleUser().copy(
                key = MicroBlogKey("334455", "www.pinterest.com"),
                platformId = "pinterest",
                nameInternal = authorName.toUiPlainText(),
                handle = UiHandle(raw = authorHandle, host = "www.pinterest.com"),
            )
        return createSampleStatus(user).copy(
            platformId = "pinterest",
            statusKey = MicroBlogKey("987654321012345", "www.pinterest.com"),
            accountType = AccountType.Specific(accountKey),
            content = UiTranslatableText(original = bodyText.toUiPlainText()),
            images = persistentListOf(*images.toTypedArray()),
        )
    }

    @Test
    fun pureImageStyleHidesPublisherInfoPreservesAspectRatioAndOpensFullscreenViewerOnClick() {
        val uri = tempImageUri()
        val portraitMedia =
            UiMedia.Image(
                url = "https://i.pinimg.com/originals/aa/bb/hd_orig.jpg",
                previewUrl = uri,
                description = "Portrait pin",
                width = 1200f,
                height = 1800f,
                sensitive = false,
            )
        val post = samplePinterestPost(images = listOf(portraitMedia))
        var openedUri: String? = null
        val fakeUriHandler =
            object : UriHandler {
                override fun openUri(uri: String) {
                    openedUri = uri
                }
            }
        var galleryStyle by mutableStateOf(TimelineGalleryStyle.PureImageThreeColumn)

        compose.setContent {
            FluentTheme {
                CompositionLocalProvider(
                    LocalTimelineAppearance provides TimelineAppearance(timelineDisplayMode = TimelineDisplayMode.Gallery),
                    LocalDensity provides Density(1f),
                    LocalUriHandler provides fakeUriHandler,
                    LocalNetworkImageAllowHardware provides false,
                ) {
                    Box(modifier = Modifier.width(120.dp)) {
                        GalleryTimelineItem(
                            item = post,
                            galleryStyle = galleryStyle,
                            modifier = Modifier.testTag("pinterest-tile"),
                        )
                    }
                }
            }
        }

        compose.waitForIdle()

        // Publisher name, @handle, and description text are completely hidden in PureImageThreeColumn mode
        assertEquals(0, compose.onAllNodesWithText("Sakura Creator", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText("sakura_pin", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText("Anime Scenery Wallpaper", substring = true).fetchSemanticsNodes().size)

        // Single image shows zero corner badges
        assertEquals(0, compose.onAllNodesWithTag("pure-gallery-multi-badge").fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithTag("pure-gallery-video-badge").fetchSemanticsNodes().size)

        // 1200x1800 (2:3) image at 120dp column width preserves exact 180dp height
        compose.onNodeWithTag("pinterest-tile").assertWidthIsEqualTo(120.dp)
        compose.onNodeWithTag("pinterest-tile").assertHeightIsEqualTo(180.dp)

        // Clicking opens the full-screen StatusMedia viewer route for this pin
        compose.onNodeWithTag("pinterest-tile").performClick()
        val targetUri = assertNotNull(openedUri)
        val parsedRoute = assertIs<DeeplinkRoute.Media.StatusMedia>(DeeplinkRoute.parse(targetUri))
        assertEquals(post.statusKey, parsedRoute.statusKey)
        assertEquals(0, parsedRoute.index)

        // Standard gallery mode (used by other platforms) still shows the publisher name
        compose.runOnIdle { galleryStyle = TimelineGalleryStyle.Standard }
        compose.waitForIdle()
        compose.onNodeWithText("Sakura Creator").assertIsDisplayed()
    }

    @Test
    fun pureImageStyleShowsLightweightBadgesOnlyForMultiImageAndVideoPins() {
        val uri = tempImageUri()
        val multiImagePost =
            samplePinterestPost(
                images =
                    listOf(
                        UiMedia.Image(uri, uri, null, height = 1000f, width = 1000f, sensitive = false),
                        UiMedia.Image(uri, uri, null, height = 1000f, width = 1000f, sensitive = false),
                        UiMedia.Image(uri, uri, null, height = 1000f, width = 1000f, sensitive = false),
                    ),
            )
        val videoPost =
            samplePinterestPost(
                images =
                    listOf(
                        UiMedia.Video(
                            url = "https://v1.pinimg.com/videos/mc/720p/pin.mp4",
                            thumbnailUrl = uri,
                            description = null,
                            height = 1600f,
                            width = 800f,
                            durationMillis = 15_000L,
                        ),
                    ),
            )
        var currentPost by mutableStateOf(multiImagePost)

        compose.setContent {
            FluentTheme {
                CompositionLocalProvider(
                    LocalTimelineAppearance provides TimelineAppearance(timelineDisplayMode = TimelineDisplayMode.Gallery),
                    LocalDensity provides Density(1f),
                    LocalNetworkImageAllowHardware provides false,
                ) {
                    Box(modifier = Modifier.width(120.dp)) {
                        GalleryTimelineItem(
                            item = currentPost,
                            galleryStyle = TimelineGalleryStyle.PureImageThreeColumn,
                            modifier = Modifier.testTag("badge-tile"),
                        )
                    }
                }
            }
        }

        compose.waitForIdle()
        compose.onNodeWithTag("pure-gallery-multi-badge").assertIsDisplayed()
        compose.onNodeWithText("3").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithTag("pure-gallery-video-badge").fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText("Sakura Creator", substring = true).fetchSemanticsNodes().size)

        compose.runOnIdle { currentPost = videoPost }
        compose.waitForIdle()
        compose.onNodeWithTag("pure-gallery-video-badge").assertIsDisplayed()
        compose.onNodeWithText("0:15").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithTag("pure-gallery-multi-badge").fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText("Sakura Creator", substring = true).fetchSemanticsNodes().size)
        // 800x1600 (1:2) video at 120dp column width preserves exact 240dp height
        compose.onNodeWithTag("badge-tile").assertHeightIsEqualTo(240.dp)
    }
}
