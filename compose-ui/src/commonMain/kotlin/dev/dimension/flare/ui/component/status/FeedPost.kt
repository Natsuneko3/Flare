package dev.dimension.flare.ui.component.status

import dev.dimension.flare.ui.model.UiHandle
import dev.dimension.flare.ui.model.UiIcon
import dev.dimension.flare.ui.model.UiMedia
import dev.dimension.flare.ui.model.UiProfile
import dev.dimension.flare.ui.model.UiTimelineV2
import dev.dimension.flare.ui.model.UiTranslatableText
import dev.dimension.flare.ui.model.asType
import dev.dimension.flare.ui.model.instagramMedia
import dev.dimension.flare.ui.model.isSakamichiBlog
import dev.dimension.flare.ui.model.sakamichiBlogMedia
import dev.dimension.flare.ui.model.toUiImage
import dev.dimension.flare.ui.render.RenderContent
import dev.dimension.flare.ui.render.RenderRun
import dev.dimension.flare.ui.render.RenderTextStyle
import dev.dimension.flare.ui.render.UiRichText
import dev.dimension.flare.ui.render.uiRichTextOf
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList

internal const val FEED_PLATFORM_ID = "RSS"

/**
 * Projects a feed item (RSS, Sakamichi blogs, RSSHub Instagram, plugin feeds...) onto a social
 * [UiTimelineV2.Post] so it can be rendered by the shared post template:
 * - `source.icon` / `source.name` become the avatar / display name, the site host the subtitle;
 * - `title` (bold) + `description` become the body;
 * - blog / instagram / single media become the post media;
 * - actions are empty, clicks keep the original feed click event (never a status route).
 */
internal fun UiTimelineV2.Feed.toDisplayPost(): UiTimelineV2.Post {
    val host = feedHost(url)
    val avatar =
        source.icon.toUiImage(proxy = source.proxy)
            ?: host
                ?.takeIf { url.startsWith("http", ignoreCase = true) }
                ?.let { "https://$it/favicon.ico".toUiImage(proxy = source.proxy) }
    val subtitle = host?.removePrefix("www.").orEmpty()
    val user =
        UiProfile(
            key = statusKey,
            handle = UiHandle(raw = subtitle, host = subtitle, displayOverride = subtitle),
            avatar = avatar,
            nameInternal = feedPlainText(source.name),
            platformId = FEED_PLATFORM_ID,
            platformIcon = UiIcon.Rss.asType(),
            clickEvent = clickEvent,
            banner = null,
            description = null,
            matrices = UiProfile.Matrices(fansCount = 0L, followsCount = 0L, statusesCount = 0L),
            mark = persistentListOf(),
            bottomContent = null,
        )
    return UiTimelineV2.Post(
        platformId = FEED_PLATFORM_ID,
        images = feedMedia(),
        sensitive = false,
        contentWarning = null,
        user = user,
        platformIcon = UiIcon.Rss.asType(),
        sourceLanguages = sourceLanguages,
        translationDisplayState = translationDisplayState,
        content = UiTranslatableText(original = feedContent()),
        actions = persistentListOf(),
        poll = null,
        statusKey = statusKey,
        card = null,
        createdAt = actualCreatedAt ?: createdAt,
        clickEvent = clickEvent,
        mediaClickPolicy = UiTimelineV2.Post.MediaClickPolicy.OpenPostClickEvent,
        accountType = accountType,
        itemKey = itemKey,
        pluginId = pluginId,
        authorSubtitleInternal = subtitle,
    )
}

private fun UiTimelineV2.Feed.feedMedia(): ImmutableList<UiMedia> {
    val extracted = if (isSakamichiBlog) sakamichiBlogMedia() else instagramMedia()
    return extracted.ifEmpty { listOfNotNull(media).toPersistentList() }
}

private fun UiTimelineV2.Feed.feedContent(): UiRichText {
    val titleText = title?.takeIf { it.isNotBlank() }
    val descriptionText = description?.takeIf { it.isNotBlank() && it != title }
    val blocks =
        buildList<RenderContent> {
            titleText?.let {
                add(RenderContent.Text(runs = persistentListOf(RenderRun.Text(it, RenderTextStyle(bold = true)))))
            }
            descriptionText?.let {
                add(RenderContent.Text(runs = persistentListOf(RenderRun.Text(it))))
            }
        }
    val plain = listOfNotNull(titleText, descriptionText).joinToString(separator = "\n")
    return uiRichTextOf(
        renderRuns = blocks,
        raw = plain,
        innerText = plain,
        sourceLanguages = sourceLanguages,
    )
}

private fun feedPlainText(text: String): UiRichText =
    uiRichTextOf(
        renderRuns = listOf(RenderContent.Text(runs = persistentListOf(RenderRun.Text(text)))),
        raw = text,
        innerText = text,
    )

internal fun feedHost(url: String): String? =
    url
        .substringAfter("://", missingDelimiterValue = "")
        .substringBefore('/')
        .substringBefore('?')
        .substringBefore('#')
        .substringAfterLast('@')
        .substringBefore(':')
        .takeIf { it.isNotBlank() }
