package dev.dimension.flare.ui.component.status

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import dev.dimension.flare.compose.ui.Res
import dev.dimension.flare.compose.ui.feed_open_article
import dev.dimension.flare.ui.model.ClickContext
import dev.dimension.flare.ui.model.UiMedia
import dev.dimension.flare.ui.model.UiTimelineV2
import dev.dimension.flare.ui.model.isSakamichiBlog
import dev.dimension.flare.ui.route.DeeplinkRoute
import dev.dimension.flare.ui.route.toUri
import kotlinx.collections.immutable.ImmutableList
import org.jetbrains.compose.resources.stringResource

private const val FEED_BODY_MAX_LINES = 6

/**
 * RSS / blog / RSSHub cards share the exact same visual template as social posts: the feed is
 * projected onto a [UiTimelineV2.Post] (see [toDisplayPost]) and rendered by [CommonStatusComponent],
 * so header, body typography, media grid and corner radii always follow the post style.
 */
@Composable
internal fun FeedComponent(
    data: UiTimelineV2.Feed,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    val openArticleLabel = stringResource(Res.string.feed_open_article)
    val openGallery = LocalOpenRssMedia.current
    val post = remember(data) { data.toDisplayPost() }
    val isBlog = data.isSakamichiBlog
    CommonStatusComponent(
        item = post,
        modifier =
            Modifier
                .clickable(onClickLabel = openArticleLabel) {
                    data.onClicked.invoke(ClickContext(uriHandler::openUri))
                }.padding(
                    start = StatusComponentDefaults.horizontalPadding,
                    top = StatusComponentDefaults.topPadding,
                    end = StatusComponentDefaults.horizontalPadding,
                    bottom = 8.dp,
                ).then(modifier),
        isClickable = false,
        maxLines = FEED_BODY_MAX_LINES,
        showExpandButton = isBlog,
        allowMediaCarousel = true,
        carouselOuterHorizontalPadding = StatusComponentDefaults.horizontalPadding,
        forceHideActions = true,
        showReplyTo = false,
        showInsight = false,
        mediaClickOverride = { index ->
            openFeedMedia(post.images, index, openGallery, uriHandler::openUri)
        },
        fullTextAction =
            if (isBlog) {
                {
                    uriHandler.openUri(
                        DeeplinkRoute.Rss
                            .Detail(
                                url = data.url,
                                descriptionHtml = data.descriptionHtml?.takeIf { it.isNotBlank() },
                                title = data.title,
                            ).toUri(),
                    )
                }
            } else {
                null
            },
    )
}

internal fun openFeedMedia(
    items: ImmutableList<UiMedia>,
    index: Int,
    openGallery: ((ImmutableList<UiMedia>, Int) -> Unit)?,
    launcher: (String) -> Unit,
) {
    val item = items.getOrNull(index) ?: return
    when {
        openGallery != null -> {
            openGallery(items, index)
        }

        item is UiMedia.Image -> {
            launcher(
                DeeplinkRoute.Media
                    .Image(item.url, item.previewUrl, item.customHeaders, item.proxy)
                    .toUri(),
            )
        }

        else -> {
            launcher(item.url)
        }
    }
}

public val LocalOpenRssMedia: ProvidableCompositionLocal<((ImmutableList<UiMedia>, Int) -> Unit)?> = compositionLocalOf { null }
