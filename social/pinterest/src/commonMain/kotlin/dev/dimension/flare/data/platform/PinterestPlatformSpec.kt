package dev.dimension.flare.data.platform

import dev.dimension.flare.data.datasource.microblog.MicroblogDataSource
import dev.dimension.flare.data.datasource.pinterest.PinterestDataSource
import dev.dimension.flare.data.model.ProxyRef
import dev.dimension.flare.data.model.tab.TimelineSpec
import dev.dimension.flare.data.model.tab.accountLoader
import dev.dimension.flare.data.network.pinterest.PinterestService
import dev.dimension.flare.data.network.pinterest.extractPinterestPinId
import dev.dimension.flare.data.network.pinterest.pinterestShortLink
import dev.dimension.flare.model.AccountType
import dev.dimension.flare.model.MicroBlogKey
import dev.dimension.flare.model.PlatformDataSourceContext
import dev.dimension.flare.model.PlatformDeepLink
import dev.dimension.flare.model.PlatformMetadata
import dev.dimension.flare.model.PlatformShortLink
import dev.dimension.flare.model.PlatformSpec
import dev.dimension.flare.ui.model.UiIcon
import dev.dimension.flare.ui.model.UiStrings
import dev.dimension.flare.ui.model.asType
import dev.dimension.flare.ui.presenter.login.LoginPlatformProvider
import dev.dimension.flare.ui.presenter.login.PinterestLoginProvider
import dev.dimension.flare.ui.route.DeeplinkRoute
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.serialization.Serializable
import kotlin.native.HiddenFromObjC

internal const val PINTEREST_HOME_TIMELINE_SPEC_ID: String = "pinterest.home"
internal const val PINTEREST_FOLLOWING_TIMELINE_SPEC_ID: String = "pinterest.following"
internal const val PINTEREST_BOARD_TIMELINE_SPEC_ID: String = "pinterest.board"

@Serializable
internal data class PinterestBoardTimelineData(
    override val accountKey: MicroBlogKey,
    val boardId: String,
    val boardName: String = "",
    val boardUrl: String? = null,
) : TimelineSpec.AccountData

@HiddenFromObjC
public data object PinterestPlatformSpec :
    PlatformSpec,
    LoginPlatformProvider by PinterestLoginProvider {
    override val platformId: String = PINTEREST_PLATFORM_ID
    override val metadata: PlatformMetadata =
        PlatformMetadata(
            displayName = "Pinterest",
            icon = UiIcon.Pinterest.asType(),
            agentAliases = listOf("pinterest", "pinterest.com", "www.pinterest.com", "pin.it"),
        )
    override val order: Int = 45

    internal val homeFeedTimelineSpec: TimelineSpec<TimelineSpec.AccountBasedData> =
        TimelineSpec(
            id = PINTEREST_HOME_TIMELINE_SPEC_ID,
            title = UiStrings.Home,
            icon = UiIcon.Pinterest.asType(),
            serializer = TimelineSpec.AccountBasedData.serializer(),
            targetId = { it.accountKey.toString() },
            loaderFactory =
                accountLoader<PinterestDataSource, TimelineSpec.AccountBasedData> {
                    homeTimeline()
                },
        )

    internal val followingTimelineSpec: TimelineSpec<TimelineSpec.AccountBasedData> =
        TimelineSpec(
            id = PINTEREST_FOLLOWING_TIMELINE_SPEC_ID,
            title = UiStrings.Following,
            icon = UiIcon.Follow.asType(),
            serializer = TimelineSpec.AccountBasedData.serializer(),
            targetId = { it.accountKey.toString() },
            loaderFactory =
                accountLoader<PinterestDataSource, TimelineSpec.AccountBasedData> {
                    followingTimeline()
                },
        )

    internal val boardTimelineSpec: TimelineSpec<PinterestBoardTimelineData> =
        TimelineSpec(
            id = PINTEREST_BOARD_TIMELINE_SPEC_ID,
            title = UiStrings.List,
            icon = UiIcon.Pin.asType(),
            serializer = PinterestBoardTimelineData.serializer(),
            targetId = { "${it.accountKey}:${it.boardId}" },
            loaderFactory =
                accountLoader<PinterestDataSource, PinterestBoardTimelineData> { specData ->
                    boardTimeline(
                        boardId = specData.boardId,
                        boardUrl = specData.boardUrl,
                    )
                },
        )

    override val timelineSpecs: ImmutableList<TimelineSpec<out TimelineSpec.Data>> =
        persistentListOf(
            CommonTimelineSpecs.home,
            homeFeedTimelineSpec,
            followingTimelineSpec,
            boardTimelineSpec,
        )

    override val shortLink: PlatformShortLink = pinterestShortLink

    override fun createDataSource(context: PlatformDataSourceContext): MicroblogDataSource =
        PinterestDataSource(
            accountKey = context.accountKey,
            service =
                PinterestService(
                    credentialFlow = context.credentialFlow(PinterestCredential.serializer()),
                    accountKey = context.accountKey,
                    onCredentialRefreshed = { previous, refreshed ->
                        context.mutateCredential(PinterestCredential.serializer()) { current ->
                            refreshed.takeIf { current == previous }
                        }
                    },
                    proxy = ProxyRef.forAccount(context.accountKey),
                ),
        )

    override fun guestDataSource(
        host: String,
        locale: String,
    ): MicroblogDataSource = throw UnsupportedOperationException("Pinterest requires a signed-in account")

    override fun deepLinks(accountKey: MicroBlogKey): ImmutableList<PlatformDeepLink<*>> {
        val accountType = AccountType.Specific(accountKey)
        return buildList {
            for (host in listOf(PINTEREST_HOST, PINTEREST_APEX_HOST)) {
                for (suffix in listOf("", "/")) {
                    add(
                        PlatformDeepLink(
                            uriPattern = "https://$host/pin/{value}$suffix",
                            serializer = PinterestDeepLinkSegment.serializer(),
                            matcher = { extractPinterestPinId(it.value) != null },
                            callback = { segment ->
                                val pinId = requireNotNull(extractPinterestPinId(segment.value))
                                DeeplinkRoute.Status.Detail(
                                    statusKey = MicroBlogKey(id = pinId, host = PINTEREST_HOST),
                                    accountType = accountType,
                                )
                            },
                        ),
                    )
                    add(
                        PlatformDeepLink(
                            uriPattern = "https://$host/pin/{value}/sent$suffix",
                            serializer = PinterestDeepLinkSegment.serializer(),
                            matcher = { extractPinterestPinId(it.value) != null },
                            callback = { segment ->
                                val pinId = requireNotNull(extractPinterestPinId(segment.value))
                                DeeplinkRoute.Status.Detail(
                                    statusKey = MicroBlogKey(id = pinId, host = PINTEREST_HOST),
                                    accountType = accountType,
                                )
                            },
                        ),
                    )
                    add(
                        PlatformDeepLink(
                            uriPattern = "https://$host/{value}$suffix",
                            serializer = PinterestDeepLinkSegment.serializer(),
                            matcher = { segment ->
                                segment.value.matches(pinterestProfileHandleRegex) &&
                                    segment.value.lowercase() !in reservedPinterestPaths
                            },
                            callback = { segment ->
                                DeeplinkRoute.Profile.UserNameWithHost(
                                    accountType = accountType,
                                    userName = segment.value,
                                    host = PINTEREST_HOST,
                                )
                            },
                        ),
                    )
                }
            }
        }.toImmutableList()
    }
}

@Serializable
private data class PinterestDeepLinkSegment(
    val value: String,
)

private val pinterestProfileHandleRegex = Regex("[A-Za-z0-9_.-]{2,64}")
private val reservedPinterestPaths =
    setOf(
        "_",
        "about",
        "business",
        "categories",
        "explore",
        "following",
        "ideas",
        "login",
        "news_hub",
        "password",
        "pin",
        "pin-builder",
        "resource",
        "search",
        "settings",
        "today",
        "videos",
    )
