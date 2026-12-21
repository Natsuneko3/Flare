package dev.dimension.flare.ui.component.status

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.icons.FontAwesomeIcons
import compose.icons.fontawesomeicons.Solid
import compose.icons.fontawesomeicons.solid.Images
import compose.icons.fontawesomeicons.solid.Play
import dev.dimension.flare.data.model.TimelineDisplayMode
import dev.dimension.flare.data.model.VideoAutoplay
import dev.dimension.flare.ui.component.AvatarComponent
import dev.dimension.flare.ui.component.AvatarScaleRole
import dev.dimension.flare.ui.component.FAIcon
import dev.dimension.flare.ui.component.LocalMediaSharedElementCoordinator
import dev.dimension.flare.ui.component.LocalPostLineSpacing
import dev.dimension.flare.ui.component.LocalTimelineAppearance
import dev.dimension.flare.ui.component.MediaSharedElementKey
import dev.dimension.flare.ui.component.MediaSharedElementSourceBox
import dev.dimension.flare.ui.component.NetworkImage
import dev.dimension.flare.ui.component.RichText
import dev.dimension.flare.ui.component.accessibleDescription
import dev.dimension.flare.ui.component.placeholder
import dev.dimension.flare.ui.component.platform.PlatformText
import dev.dimension.flare.ui.component.scaledAvatarSize
import dev.dimension.flare.ui.model.ClickContext
import dev.dimension.flare.ui.model.TranslationDisplayState
import dev.dimension.flare.ui.model.UiMedia
import dev.dimension.flare.ui.model.UiTimelineV2
import dev.dimension.flare.ui.theme.PlatformTheme

private val GalleryTileShape = RoundedCornerShape(12.dp)
private val PureImageGalleryTileShape = RoundedCornerShape(8.dp)
private val PureGalleryBadgeShape = RoundedCornerShape(50)
private const val GALLERY_TEXT_MAX_LINES = 5

@Composable
public fun GalleryTimelineItem(
    item: UiTimelineV2?,
    modifier: Modifier = Modifier,
    galleryStyle: TimelineGalleryStyle = LocalTimelineGalleryStyle.current,
) {
    val isPureImage = galleryStyle == TimelineGalleryStyle.PureImageThreeColumn
    when (item) {
        is UiTimelineV2.Post -> {
            if (isPureImage) {
                PureImageGalleryPostTile(post = item, modifier = modifier)
            } else {
                GalleryPostTile(post = item, modifier = modifier)
            }
        }

        is UiTimelineV2.TimelinePostItem -> {
            if (isPureImage) {
                PureImageGalleryPostTile(post = item.displayPost, modifier = modifier)
            } else {
                GalleryPostTile(post = item.displayPost, modifier = modifier)
            }
        }

        is UiTimelineV2.Feed -> {
            if (isPureImage) {
                val post = remember(item) { item.toDisplayPost() }
                PureImageGalleryPostTile(post = post, modifier = modifier)
            } else {
                GalleryFeedTile(feed = item, modifier = modifier)
            }
        }

        null -> {
            if (isPureImage) {
                PureImageGalleryPlaceholderTile(modifier = modifier)
            } else {
                GalleryPlaceholderTile(modifier = modifier)
            }
        }

        else -> {
            // Unsupported types in gallery mode — fall back to the regular renderer inside the tile.
            Box(
                modifier =
                    modifier
                        .fillMaxWidth()
                        .clip(GalleryTileShape)
                        .background(PlatformTheme.colorScheme.card),
            ) {
                CompositionLocalProvider(LocalEffectiveTimelineDisplayMode provides TimelineDisplayMode.Gallery) {
                    StatusItem(item = item)
                }
            }
        }
    }
}

@Composable
private fun PureImageGalleryPostTile(
    post: UiTimelineV2.Post,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    val mediaActionConfig = LocalTimelineMediaActionConfig.current
    val sharedElementCoordinator = LocalMediaSharedElementCoordinator.current
    var isMenuExpanded by remember(post.itemKey) { mutableStateOf(false) }
    val firstMedia = post.images.firstOrNull()

    if (firstMedia == null) {
        Box(
            modifier =
                modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(PureImageGalleryTileShape)
                    .background(PlatformTheme.colorScheme.card)
                    .clickable {
                        post.onClicked.invoke(
                            ClickContext(launcher = uriHandler::openUri),
                        )
                    },
        )
        return
    }

    val aspectRatio = firstMedia.pureGalleryAspectRatio
    val supportsSharedElement =
        firstMedia is UiMedia.Image || firstMedia is UiMedia.Gif || firstMedia is UiMedia.Video
    val sharedElementKey =
        if (supportsSharedElement) {
            MediaSharedElementKey.Status(post.statusKey.toString(), 0)
        } else {
            null
        }
    val handleMediaClick: () -> Unit = {
        if (sharedElementKey != null) {
            sharedElementCoordinator?.beginOpen(sharedElementKey)
        }
        post.openMedia(
            index = 0,
            launcher = uriHandler::openUri,
        )
    }
    val mediaTrueAspectRatio =
        when (firstMedia) {
            is UiMedia.Image -> if (firstMedia.width > 0f && firstMedia.height > 0f) firstMedia.width / firstMedia.height else null
            is UiMedia.Gif -> if (firstMedia.width > 0f && firstMedia.height > 0f) firstMedia.width / firstMedia.height else null
            is UiMedia.Video -> if (firstMedia.width > 0f && firstMedia.height > 0f) firstMedia.width / firstMedia.height else null
            else -> null
        }

    val renderMediaContent: @Composable () -> Unit = {
        TimelineMediaMenuBox(
            expanded = isMenuExpanded,
            onExpandedChange = { isMenuExpanded = it },
            onClick = handleMediaClick,
            modifier = Modifier.fillMaxWidth(),
            menu = {
                if (mediaActionConfig != null) {
                    TimelineMediaDropdownMenu(
                        expanded = isMenuExpanded,
                        media = firstMedia,
                        showDownloadAll = post.images.size > 1,
                        mediaActionConfig = mediaActionConfig,
                        onDismissRequest = { isMenuExpanded = false },
                        onAction = { action ->
                            isMenuExpanded = false
                            mediaActionConfig.handler.handle(
                                post = post,
                                media = firstMedia,
                                action = action,
                            )
                        },
                    )
                } else {
                    StatusActionsDropdownMenu(
                        items = post.actions,
                        expanded = isMenuExpanded,
                        onDismissRequest = { isMenuExpanded = false },
                    )
                }
            },
        ) {
            NetworkImage(
                model = if (firstMedia is UiMedia.Gif) firstMedia else firstMedia.preview,
                contentDescription = firstMedia.accessibleDescription(),
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspectRatio),
            )
        }
    }

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(PureImageGalleryTileShape)
                .background(PlatformTheme.colorScheme.card),
    ) {
        if (sharedElementKey != null) {
            MediaSharedElementSourceBox(
                key = sharedElementKey,
                shape = PureImageGalleryTileShape,
                aspectRatio = mediaTrueAspectRatio,
                modifier = Modifier.fillMaxWidth(),
            ) {
                renderMediaContent()
            }
        } else {
            renderMediaContent()
        }

        if (post.images.size > 1) {
            PureGalleryCornerBadge(
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .testTag("pure-gallery-multi-badge"),
            ) {
                FAIcon(
                    imageVector = FontAwesomeIcons.Solid.Images,
                    contentDescription = null,
                    modifier = Modifier.size(10.dp),
                    tint = Color.White,
                )
                PlatformText(
                    text = post.images.size.toString(),
                    style = PlatformTheme.typography.caption.copy(fontSize = 10.sp, lineHeight = 12.sp),
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 1,
                )
            }
        }

        if (firstMedia is UiMedia.Video) {
            val durationLabel =
                firstMedia.durationMillis
                    ?.takeIf { it >= 1_000L }
                    ?.let(::formatCompactVideoDuration)
            PureGalleryCornerBadge(
                modifier =
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .testTag("pure-gallery-video-badge"),
            ) {
                FAIcon(
                    imageVector = FontAwesomeIcons.Solid.Play,
                    contentDescription = null,
                    modifier = Modifier.size(9.dp),
                    tint = Color.White,
                )
                if (durationLabel != null) {
                    PlatformText(
                        text = durationLabel,
                        style = PlatformTheme.typography.caption.copy(fontSize = 10.sp, lineHeight = 12.sp),
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun PureGalleryCornerBadge(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier =
            modifier
                .clip(PureGalleryBadgeShape)
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 6.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

private val UiMedia.pureGalleryAspectRatio: Float
    get() {
        val raw =
            when (this) {
                is UiMedia.Image -> aspectRatio
                is UiMedia.Gif -> aspectRatio
                is UiMedia.Video -> aspectRatio
                is UiMedia.Ugoira -> aspectRatio
                is UiMedia.Audio -> 1f
            }
        return raw.takeIf { it.isFinite() && it > 0f } ?: 1f
    }

private fun formatCompactVideoDuration(durationMillis: Long): String {
    val totalSeconds = (durationMillis / 1_000L).coerceAtLeast(1L)
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "$hours:${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
    } else {
        "$minutes:${seconds.toString().padStart(2, '0')}"
    }
}

@Composable
private fun PureImageGalleryPlaceholderTile(modifier: Modifier = Modifier) {
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(148.dp)
                .clip(PureImageGalleryTileShape)
                .placeholder(true),
    )
}

@Composable
private fun GalleryPostTile(
    post: UiTimelineV2.Post,
    modifier: Modifier = Modifier,
) = CompositionLocalProvider(
    LocalStatusBackgroundColor provides
        PlatformTheme.colorScheme.card.compositeOver(LocalStatusBackgroundColor.current ?: PlatformTheme.colorScheme.background),
) {
    val uriHandler = LocalUriHandler.current
    val appearance = LocalTimelineAppearance.current
    var isMenuExpanded by remember(post.itemKey) { mutableStateOf(false) }
    val showOriginalWithTranslation = appearance.aiConfig.showOriginalWithTranslation
    val translation = post.content.translation
    val visibleContent =
        if (post.translationDisplayState == TranslationDisplayState.Translated && translation != null) {
            if (showOriginalWithTranslation) {
                listOf(post.content.original, translation)
            } else {
                listOf(translation)
            }
        } else {
            listOf(post.content.original)
        }
    TimelineMediaMenuBox(
        expanded = isMenuExpanded,
        onExpandedChange = { isMenuExpanded = it },
        onClick = {
            post.onClicked.invoke(
                ClickContext(launcher = { uriHandler.openUri(it) }),
            )
        },
        modifier =
            modifier
                .fillMaxWidth()
                .clip(GalleryTileShape)
                .background(PlatformTheme.colorScheme.card),
        menu = {
            StatusActionsDropdownMenu(
                items = post.actions,
                expanded = isMenuExpanded,
                onDismissRequest = { isMenuExpanded = false },
            )
        },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (post.images.isNotEmpty() && appearance.showMedia) {
                val firstMedia = post.images.first()
                CompositionLocalProvider(
                    LocalTimelineAppearance provides
                        appearance.copy(videoAutoplay = VideoAutoplay.NEVER),
                ) {
                    TimelineMediaMenuBox(
                        expanded = isMenuExpanded,
                        onExpandedChange = { isMenuExpanded = it },
                        onClick = {
                            post.openMedia(
                                index = 0,
                                launcher = uriHandler::openUri,
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                        menu = {},
                    ) {
                        MediaItem(
                            media = firstMedia,
                            keepAspectRatio = true,
                        )
                    }
                }
            } else {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = StatusComponentDefaults.horizontalPadding, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    visibleContent.forEach { content ->
                        if (!content.isEmpty) {
                            RichText(
                                text = content,
                                textStyle = PlatformTheme.typography.postBody,
                                color = StatusComponentDefaults.contentColor,
                                modifier = Modifier.fillMaxWidth(),
                                maxLines = GALLERY_TEXT_MAX_LINES,
                                postLineSpacing = LocalPostLineSpacing.current,
                            )
                        }
                    }
                }
            }
            GalleryBottomRow(
                avatar = post.user?.avatar,
                name =
                    post.user
                        ?.name
                        ?.raw
                        .orEmpty(),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            start = StatusComponentDefaults.horizontalPadding,
                            end = StatusComponentDefaults.horizontalPadding,
                            top = 4.dp,
                            bottom = 8.dp,
                        ),
            )
        }
    }
}

/**
 * Feeds (RSS / blog / RSSHub) reuse the post tile so gallery mode stays visually identical to posts.
 */
@Composable
private fun GalleryFeedTile(
    feed: UiTimelineV2.Feed,
    modifier: Modifier = Modifier,
) {
    val post = remember(feed) { feed.toDisplayPost() }
    GalleryPostTile(post = post, modifier = modifier)
}

@Composable
private fun GalleryBottomRow(
    avatar: UiMedia.Image?,
    name: String,
    modifier: Modifier = Modifier,
) {
    val avatarSize = scaledAvatarSize(AvatarScaleRole.InlineMedium)
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AvatarComponent(
            data = avatar,
            size = avatarSize,
        )
        Spacer(modifier = Modifier.width(6.dp))
        PlatformText(
            text = name,
            style = PlatformTheme.typography.postBody,
            fontWeight = FontWeight.Bold,
            color = StatusComponentDefaults.contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun GalleryPlaceholderTile(modifier: Modifier = Modifier) {
    val avatarSize = scaledAvatarSize(AvatarScaleRole.InlineMedium)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(GalleryTileShape)
                .background(PlatformTheme.colorScheme.card),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .placeholder(true),
        )
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(avatarSize)
                        .clip(RoundedCornerShape(50))
                        .placeholder(true),
            )
            Spacer(modifier = Modifier.width(6.dp))
            PlatformText(
                text = "username",
                style = PlatformTheme.typography.caption,
                modifier = Modifier.placeholder(true),
            )
        }
    }
}
