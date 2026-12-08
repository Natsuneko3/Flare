package dev.dimension.flare.ui.component.status

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.dimension.flare.compose.ui.Res
import dev.dimension.flare.compose.ui.feed_open_article
import dev.dimension.flare.compose.ui.post_show_full_text
import dev.dimension.flare.ui.component.DateTimeText
import dev.dimension.flare.ui.component.LocalTimelineCarouselItem
import dev.dimension.flare.ui.component.NetworkImage
import dev.dimension.flare.ui.component.TimelineCarouselItem
import dev.dimension.flare.ui.component.accessibleDescription
import dev.dimension.flare.ui.component.platform.PlatformText
import dev.dimension.flare.ui.component.platform.PlatformTextButton
import dev.dimension.flare.ui.model.ClickContext
import dev.dimension.flare.ui.model.TranslationDisplayState
import dev.dimension.flare.ui.model.UiMedia
import dev.dimension.flare.ui.model.UiTimelineV2
import dev.dimension.flare.ui.model.instagramMedia
import dev.dimension.flare.ui.model.isNogizakaBlog
import dev.dimension.flare.ui.model.nogizakaBlogMedia
import dev.dimension.flare.ui.route.DeeplinkRoute
import dev.dimension.flare.ui.route.toUri
import dev.dimension.flare.ui.theme.PlatformContentColor
import dev.dimension.flare.ui.theme.PlatformTheme
import kotlinx.collections.immutable.ImmutableList
import org.jetbrains.compose.resources.stringResource

private val FeedFaviconShape = RoundedCornerShape(4.dp)
private val FeedMediaShape = RoundedCornerShape(12.dp)
private val FeedContentSpacing = 8.dp
private val FeedMediaExtraTopSpacing = (StatusComponentDefaults.attachmentSpacing - FeedContentSpacing).coerceAtLeast(0.dp)
private const val FEED_MEDIA_MIN_ASPECT_RATIO = 0.75f
private const val FEED_MEDIA_MAX_ASPECT_RATIO = 2.0f

internal fun resolveFeedMediaAspectRatio(aspectRatio: Float): Float =
    aspectRatio
        .takeIf { it.isFinite() && it > 0f }
        ?.coerceIn(FEED_MEDIA_MIN_ASPECT_RATIO, FEED_MEDIA_MAX_ASPECT_RATIO)
        ?: 1f

@Composable
internal fun FeedComponent(
    data: UiTimelineV2.Feed,
    modifier: Modifier = Modifier,
) = CompositionLocalProvider(
    PlatformContentColor provides StatusComponentDefaults.contentColor,
) {
    val uriHandler = LocalUriHandler.current
    val openArticleLabel = stringResource(Res.string.feed_open_article)
    val contentColor = StatusComponentDefaults.contentColor
    val secondaryColor = StatusComponentDefaults.secondaryColor
    Column(
        modifier =
            Modifier
                .clickable(onClickLabel = openArticleLabel) {
                    data.onClicked.invoke(
                        ClickContext(uriHandler::openUri),
                    )
                }.padding(
                    start = StatusComponentDefaults.horizontalPadding,
                    top = StatusComponentDefaults.topPadding,
                    end = StatusComponentDefaults.horizontalPadding,
                    bottom = 12.dp,
                ).then(modifier),
        verticalArrangement = Arrangement.spacedBy(FeedContentSpacing),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            data.source.media?.let {
                NetworkImage(
                    model = it,
                    contentDescription = data.source.name,
                    contentScale = ContentScale.Crop,
                    modifier =
                        Modifier
                            .size(16.dp)
                            .clip(FeedFaviconShape),
                )
            }
            PlatformText(
                text = data.source.name,
                style = PlatformTheme.typography.caption,
                color = contentColor,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val captionIconSize =
                with(LocalDensity.current) {
                    PlatformTheme.typography.caption.fontSize
                        .toDp()
                }
            AnimatedVisibility(data.translationDisplayState != TranslationDisplayState.Hidden) {
                TranslationDisplayBadge(
                    state = data.translationDisplayState,
                    iconSize = captionIconSize,
                    color = secondaryColor,
                )
            }
            data.actualCreatedAt?.let {
                DateTimeText(
                    it,
                    style = PlatformTheme.typography.caption,
                    color = secondaryColor,
                )
            }
        }
        data.title?.let { title ->
            PlatformText(
                text = title,
                style = PlatformTheme.typography.title,
                color = contentColor,
            )
        }
        val isBlog = data.isNogizakaBlog
        val media =
            remember(data.url, data.descriptionHtml, data.media, data.source.proxy, data.pluginId) {
                if (isBlog) data.nogizakaBlogMedia() else data.instagramMedia()
            }
        if (isBlog) {
            data.description?.takeIf { it.isNotBlank() && it != data.title }?.let {
                PlatformText(
                    text = it,
                    style = PlatformTheme.typography.caption,
                    color = secondaryColor,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (media.isNotEmpty()) {
                FeedMediaGallery(
                    items = media,
                    modifier = Modifier.padding(top = FeedMediaExtraTopSpacing),
                )
            }
            PlatformTextButton(
                onClick = {
                    uriHandler.openUri(
                        DeeplinkRoute.Rss
                            .Detail(
                                url = data.url,
                                descriptionHtml = data.descriptionHtml?.takeIf { it.isNotBlank() },
                                title = data.title,
                            ).toUri(),
                    )
                },
            ) {
                PlatformText(stringResource(Res.string.post_show_full_text))
            }
        } else if (media.isNotEmpty()) {
            data.description?.takeIf { it.isNotBlank() && it != data.title }?.let {
                PlatformText(
                    text = it,
                    style = PlatformTheme.typography.caption,
                    color = secondaryColor,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FeedMediaGallery(
                items = media,
                modifier = Modifier.padding(top = FeedMediaExtraTopSpacing),
            )
        } else {
            val hasDescription = !data.description.isNullOrBlank()
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier =
                    if (!hasDescription && data.media != null) {
                        Modifier.padding(top = FeedMediaExtraTopSpacing)
                    } else {
                        Modifier
                    },
            ) {
                data.description?.takeIf { it.isNotBlank() }?.let {
                    PlatformText(
                        text = it,
                        style = PlatformTheme.typography.caption,
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis,
                        color = secondaryColor,
                        modifier =
                            Modifier.let { mod ->
                                if (data.media != null) {
                                    mod.weight(1f)
                                } else {
                                    mod
                                }
                            },
                    )
                }
                data.media?.let {
                    NetworkImage(
                        model = it,
                        contentDescription = it.accessibleDescription(),
                        contentScale = ContentScale.Crop,
                        modifier =
                            Modifier
                                .let { mod ->
                                    if (hasDescription) {
                                        mod.size(80.dp)
                                    } else {
                                        mod.fillMaxWidth().aspectRatio(16f / 9f)
                                    }
                                }.clip(FeedMediaShape),
                    )
                }
            }
        }
    }
}

public val LocalOpenRssMedia: ProvidableCompositionLocal<((ImmutableList<UiMedia>, Int) -> Unit)?> = compositionLocalOf { null }

@Composable
private fun FeedMediaGallery(
    items: ImmutableList<UiMedia>,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    val openGallery = LocalOpenRssMedia.current
    val ratio =
        when (val first = items.first()) {
            is UiMedia.Image -> first.aspectRatio
            is UiMedia.Video -> first.aspectRatio
            else -> 1f
        }
    val frame =
        modifier
            .fillMaxWidth()
            .aspectRatio(resolveFeedMediaAspectRatio(ratio))
            .clip(FeedMediaShape)
    val group = remember(items) { Any() }
    val showItem: @Composable (Int, Boolean) -> Unit = { index, selected ->
        val item = items[index]
        CompositionLocalProvider(LocalTimelineCarouselItem provides TimelineCarouselItem(group, index, selected, items.size > 1)) {
            MediaItem(
                media = item,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .clip(FeedMediaShape)
                        .clickable {
                            if (openGallery != null) {
                                openGallery(items, index)
                            } else if (item is UiMedia.Image) {
                                uriHandler.openUri(
                                    DeeplinkRoute.Media
                                        .Image(item.url, item.previewUrl, item.customHeaders, item.proxy)
                                        .toUri(),
                                )
                            } else {
                                uriHandler.openUri(item.url)
                            }
                        },
                keepAspectRatio = false,
                contentScale = ContentScale.Crop,
            )
        }
    }
    if (items.size == 1) {
        Box(frame) { showItem(0, true) }
    } else {
        val pager = rememberPagerState { items.size }
        Box(frame) {
            HorizontalPager(state = pager, modifier = Modifier.matchParentSize(), key = { items[it].url }) { index ->
                showItem(index, index == pager.currentPage)
            }
            PlatformText(
                text = "${pager.currentPage + 1}/${items.size}",
                style = PlatformTheme.typography.caption,
                modifier =
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(PlatformTheme.shapes.small)
                        .background(PlatformTheme.colorScheme.card)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}
