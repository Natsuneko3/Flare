package dev.dimension.flare.ui.model

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.internal.StringUtil
import com.fleeksoft.ksoup.nodes.Element
import dev.dimension.flare.data.model.ProxyRef
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toPersistentList

private val instagramPost = Regex(
    """^https?://(?:www\.|m\.)?instagram\.com/(?:[\w.]+/)?(?:p|reel|tv)/[\w-]+(?:/|[?#]|$)""",
    RegexOption.IGNORE_CASE,
)

private val nogizakaBlogPost = Regex(
    """^https://(?:www\.|blog\.)?nogizaka46\.com/s/n46/diary/detail/\d+(?:/)?(?:[?#]|$)""",
    RegexOption.IGNORE_CASE,
)

private val sakurazakaBlogPost = Regex(
    """^https://(?:www\.)?sakurazaka46\.com/s/s46/diary/detail/\d+/?(?:[?#]|$)""",
    RegexOption.IGNORE_CASE,
)

public val UiTimelineV2.Feed.isNogizakaBlog: Boolean
    get() = pluginId == null && nogizakaBlogPost.containsMatchIn(url)

public fun UiTimelineV2.Feed.nogizakaBlogMedia(): ImmutableList<UiMedia> =
    if (isNogizakaBlog) rssMedia("https://www.nogizaka46.com/") else persistentListOf()

private val UiTimelineV2.Feed.isSakurazakaBlog: Boolean
    get() = pluginId == null && sakurazakaBlogPost.containsMatchIn(url)

public val UiTimelineV2.Feed.isSakamichiBlog: Boolean
    get() = isNogizakaBlog || isSakurazakaBlog

public fun UiTimelineV2.Feed.sakamichiBlogMedia(): ImmutableList<UiMedia> =
    if (isSakurazakaBlog) rssMedia("https://sakurazaka46.com/") else nogizakaBlogMedia()

// Both the RSS thumbnail and the inline reader receive root-relative photo paths.
public fun Element.rssImageSrc(articleUrl: String = baseUri()): String? {
    val src = attr("src")
    if (src.isBlank() || !sakurazakaBlogPost.containsMatchIn(articleUrl)) return src
    return StringUtil.resolve(articleUrl, src.trim()).takeIf { it.startsWith("https://") || it.startsWith("http://") }
}

private fun Element.webUrl(attribute: String): String? =
    absUrl(attribute).takeIf { it.startsWith("https://") || it.startsWith("http://") }

private fun Element.dimension(attribute: String): Float =
    attr(attribute).toFloatOrNull()?.takeIf { it.isFinite() && it > 0f } ?: 0f

public fun Element.rssVideo(headers: ImmutableMap<String, String>?, proxy: ProxyRef): UiMedia.Video? {
    val src = webUrl("src") ?: select("source[src]").firstNotNullOfOrNull { it.webUrl("src") } ?: return null
    val width = dimension("width")
    val height = dimension("height")
    return UiMedia.Video(
        url = src,
        thumbnailUrl = webUrl("poster").orEmpty(),
        description = attr("aria-label").ifBlank { null },
        width = if (height > 0f) width else 0f,
        height = if (width > 0f) height else 0f,
        customHeaders = headers,
        proxy = proxy,
    )
}

// Read cached article bodies too. RSSHub preserves album order in the HTML.
public fun UiTimelineV2.Feed.instagramMedia(): ImmutableList<UiMedia> {
    if (pluginId != null || !instagramPost.containsMatchIn(url)) return persistentListOf()
    return rssMedia("https://www.instagram.com/")
}

private fun UiTimelineV2.Feed.rssMedia(referer: String): ImmutableList<UiMedia> {
    val headers = media?.customHeaders ?: persistentMapOf("Referer" to referer)
    val proxy = media?.proxy ?: source.proxy
    val items = descriptionHtml?.let { html ->
        Ksoup.parse(html, url).select("img[src], video").mapNotNull { element ->
            if (element.tagName() == "video") return@mapNotNull element.rssVideo(headers, proxy)
            if (element.parents().any { it.tagName() == "video" }) return@mapNotNull null
            val src = element.webUrl("src") ?: return@mapNotNull null
            UiMedia.Image(
                url = src,
                previewUrl = src,
                description = element.attr("alt").takeIf { it.isNotBlank() },
                width = element.dimension("width"),
                height = element.dimension("height"),
                sensitive = false,
                customHeaders = headers,
                proxy = proxy,
            )
        }.distinctBy { it.url }
    }.orEmpty()
    return items.ifEmpty { listOfNotNull(media) }.toPersistentList()
}
