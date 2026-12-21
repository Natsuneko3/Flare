package dev.dimension.flare.data.network.pinterest.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

@Serializable
internal data class PinterestResourceEnvelope<T>(
    @SerialName("resource_response")
    val resourceResponse: PinterestResourceResponse<T>? = null,
    val resource: PinterestResourceEcho? = null,
    @SerialName("client_context")
    val clientContext: PinterestClientContext? = null,
)

@Serializable
internal data class PinterestResourceResponse<T>(
    val status: String? = null,
    val code: Int? = null,
    val message: String? = null,
    val bookmark: String? = null,
    val data: T? = null,
    val error: JsonElement? = null,
)

@Serializable
internal data class PinterestResourceEcho(
    val name: String? = null,
    val options: PinterestResourceOptionsEcho? = null,
)

@Serializable
internal data class PinterestResourceOptionsEcho(
    val bookmarks: List<String>? = null,
)

@Serializable
internal data class PinterestClientContext(
    @SerialName("app_version")
    val appVersion: String? = null,
    @SerialName("is_authenticated")
    val isAuthenticated: Boolean? = null,
    val user: PinterestViewerUser? = null,
)

@Serializable
internal data class PinterestViewerUser(
    val id: String? = null,
    val username: String? = null,
    @SerialName("full_name")
    val fullName: String? = null,
    @SerialName("first_name")
    val firstName: String? = null,
    @SerialName("last_name")
    val lastName: String? = null,
    val about: String? = null,
    @SerialName("image_xlarge_url")
    val imageXlargeUrl: String? = null,
    @SerialName("image_large_url")
    val imageLargeUrl: String? = null,
    @SerialName("image_medium_url")
    val imageMediumUrl: String? = null,
    @SerialName("image_small_url")
    val imageSmallUrl: String? = null,
    @SerialName("profile_image")
    val profileImage: String? = null,
    @SerialName("follower_count")
    val followerCount: Long? = null,
    @SerialName("following_count")
    val followingCount: Long? = null,
    @SerialName("pin_count")
    val pinCount: Long? = null,
    @SerialName("is_verified_merchant")
    val isVerifiedMerchant: Boolean? = null,
    @SerialName("verified_identity")
    val verifiedIdentity: JsonElement? = null,
) {
    fun resolvedFullName(): String? {
        fullName?.trim()?.takeIf(String::isNotEmpty)?.let { return it }
        val combined =
            listOfNotNull(
                firstName?.trim()?.takeIf(String::isNotEmpty),
                lastName?.trim()?.takeIf(String::isNotEmpty),
            ).joinToString(" ").trim()
        return combined.takeIf(String::isNotEmpty)
    }

    fun mergedWith(fallback: PinterestViewerUser?): PinterestViewerUser {
        if (fallback == null) return this
        return PinterestViewerUser(
            id = id?.takeIf(String::isNotBlank) ?: fallback.id,
            username = username?.takeIf(String::isNotBlank) ?: fallback.username,
            fullName = resolvedFullName() ?: fallback.resolvedFullName(),
            firstName = firstName?.takeIf(String::isNotBlank) ?: fallback.firstName,
            lastName = lastName?.takeIf(String::isNotBlank) ?: fallback.lastName,
            about = about?.takeIf(String::isNotBlank) ?: fallback.about,
            imageXlargeUrl = imageXlargeUrl?.takeIf(String::isNotBlank) ?: fallback.imageXlargeUrl,
            imageLargeUrl = imageLargeUrl?.takeIf(String::isNotBlank) ?: fallback.imageLargeUrl,
            imageMediumUrl = imageMediumUrl?.takeIf(String::isNotBlank) ?: fallback.imageMediumUrl,
            imageSmallUrl = imageSmallUrl?.takeIf(String::isNotBlank) ?: fallback.imageSmallUrl,
            profileImage = profileImage?.takeIf(String::isNotBlank) ?: fallback.profileImage,
            followerCount = followerCount ?: fallback.followerCount,
            followingCount = followingCount ?: fallback.followingCount,
            pinCount = pinCount ?: fallback.pinCount,
            isVerifiedMerchant = isVerifiedMerchant ?: fallback.isVerifiedMerchant,
            verifiedIdentity = verifiedIdentity ?: fallback.verifiedIdentity,
        )
    }
}

@Serializable
internal data class PinterestPin(
    val id: String? = null,
    val type: String? = null,
    @SerialName("is_promoted")
    val isPromoted: Boolean? = null,
    @SerialName("promoted_is_lead_ad")
    val promotedIsLeadAd: Boolean? = null,
    @SerialName("is_downstream_promotion")
    val isDownstreamPromotion: Boolean? = null,
    val promoter: JsonElement? = null,
    @SerialName("sponsorship")
    val sponsorship: JsonElement? = null,
    val title: String? = null,
    @SerialName("grid_title")
    val gridTitle: String? = null,
    val description: String? = null,
    @SerialName("description_html")
    val descriptionHtml: String? = null,
    @SerialName("closeup_unified_description")
    val closeupUnifiedDescription: String? = null,
    @SerialName("alt_text")
    val altText: String? = null,
    @SerialName("auto_alt_text")
    val autoAltText: String? = null,
    @SerialName("created_at")
    val createdAt: String? = null,
    val link: String? = null,
    val domain: String? = null,
    @SerialName("dominant_color")
    val dominantColor: String? = null,
    val images: Map<String, PinterestImageSpec>? = null,
    val embed: PinterestEmbed? = null,
    val videos: PinterestVideos? = null,
    @SerialName("story_pin_data")
    val storyPinData: PinterestStoryPinData? = null,
    @SerialName("carousel_data")
    val carouselData: PinterestCarouselData? = null,
    val pinner: PinterestPinner? = null,
    @SerialName("native_creator")
    val nativeCreator: PinterestPinner? = null,
    @SerialName("origin_pinner")
    val originPinner: PinterestPinner? = null,
    val board: PinterestBoard? = null,
    @SerialName("rich_metadata")
    val richMetadata: PinterestRichMetadata? = null,
    @SerialName("rich_summary")
    val richSummary: PinterestRichMetadata? = null,
    @SerialName("repin_count")
    val repinCount: Long? = null,
    @SerialName("aggregated_pin_data")
    val aggregatedPinData: PinterestAggregatedPinData? = null,
    val attribution: PinterestAttribution? = null,
    @SerialName("is_video")
    val isVideo: Boolean? = null,
)

@Serializable
internal data class PinterestAggregatedPinData(
    val id: String? = null,
    @SerialName("aggregated_stats")
    val aggregatedStats: PinterestAggregatedStats? = null,
)

@Serializable
internal data class PinterestAggregatedStats(
    val saves: Long? = null,
    val done: Long? = null,
)

@Serializable
internal data class PinterestAttribution(
    val title: String? = null,
    val url: String? = null,
    @SerialName("author_name")
    val authorName: String? = null,
    @SerialName("provider_name")
    val providerName: String? = null,
)

@Serializable
internal data class PinterestImageSpec(
    val url: String? = null,
    val width: Int? = null,
    val height: Int? = null,
)

@Serializable
internal data class PinterestEmbed(
    val src: String? = null,
    val type: String? = null,
    val width: Int? = null,
    val height: Int? = null,
)

@Serializable
internal data class PinterestVideos(
    @SerialName("video_list")
    val videoList: Map<String, PinterestVideoVariant>? = null,
)

@Serializable
internal data class PinterestVideoVariant(
    val url: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val duration: Double? = null,
    val thumbnail: String? = null,
)

@Serializable
internal data class PinterestCarouselData(
    @SerialName("carousel_slots")
    val carouselSlots: List<PinterestCarouselSlot>? = null,
)

@Serializable
internal data class PinterestCarouselSlot(
    val id: String? = null,
    val images: Map<String, PinterestImageSpec>? = null,
    val title: String? = null,
    val details: String? = null,
    val link: String? = null,
)

@Serializable
internal data class PinterestStoryPinData(
    val id: String? = null,
    val pages: List<PinterestStoryPage>? = null,
)

@Serializable
internal data class PinterestStoryPage(
    val image: PinterestStoryImage? = null,
    val video: PinterestVideos? = null,
    val blocks: List<PinterestStoryBlock>? = null,
)

@Serializable
internal data class PinterestStoryImage(
    val images: Map<String, PinterestImageSpec>? = null,
)

@Serializable
internal data class PinterestStoryBlock(
    val type: String? = null,
    @SerialName("block_type")
    val blockType: Int? = null,
    val image: PinterestStoryImage? = null,
    val video: PinterestVideos? = null,
    val text: String? = null,
)

@Serializable
internal data class PinterestPinner(
    val id: String? = null,
    val username: String? = null,
    @SerialName("full_name")
    val fullName: String? = null,
    @SerialName("first_name")
    val firstName: String? = null,
    @SerialName("last_name")
    val lastName: String? = null,
    val about: String? = null,
    @SerialName("image_xlarge_url")
    val imageXlargeUrl: String? = null,
    @SerialName("image_large_url")
    val imageLargeUrl: String? = null,
    @SerialName("image_medium_url")
    val imageMediumUrl: String? = null,
    @SerialName("image_small_url")
    val imageSmallUrl: String? = null,
    @SerialName("profile_image")
    val profileImage: String? = null,
    @SerialName("follower_count")
    val followerCount: Long? = null,
    @SerialName("following_count")
    val followingCount: Long? = null,
    @SerialName("pin_count")
    val pinCount: Long? = null,
    @SerialName("is_verified_merchant")
    val isVerifiedMerchant: Boolean? = null,
    @SerialName("verified_identity")
    val verifiedIdentity: JsonElement? = null,
) {
    fun resolvedDisplayName(): String? {
        fullName?.trim()?.takeIf(String::isNotEmpty)?.let { return it }
        val combined =
            listOfNotNull(
                firstName?.trim()?.takeIf(String::isNotEmpty),
                lastName?.trim()?.takeIf(String::isNotEmpty),
            ).joinToString(" ").trim()
        return combined.takeIf(String::isNotEmpty)
    }
}

@Serializable
internal data class PinterestBoard(
    val id: String? = null,
    val name: String? = null,
    val url: String? = null,
    val description: String? = null,
    val privacy: String? = null,
    val type: String? = null,
    @SerialName("pin_count")
    val pinCount: Long? = null,
    @SerialName("image_cover_url")
    val imageCoverUrl: String? = null,
    @SerialName("image_cover_hd_url")
    val imageCoverHdUrl: String? = null,
    @SerialName("image_thumbnail_url")
    val imageThumbnailUrl: String? = null,
    val owner: PinterestPinner? = null,
) {
    fun bestCoverUrl(): String? =
        listOf(imageCoverHdUrl, imageCoverUrl, imageThumbnailUrl)
            .firstOrNull { !it.isNullOrBlank() }
}

@Serializable
internal data class PinterestRichMetadata(
    val title: String? = null,
    @SerialName("site_name")
    val siteName: String? = null,
    @SerialName("display_name")
    val displayName: String? = null,
    val description: String? = null,
    val url: String? = null,
)

internal data class PinterestFeedPage(
    val items: List<JsonObject>,
    val nextBookmark: String?,
)

internal data class PinterestBoardsPage(
    val boards: List<PinterestBoard>,
    val nextBookmark: String?,
)

internal data class PinterestRepinResult(
    val createdPinId: String?,
    val boardId: String,
)
