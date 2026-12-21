package dev.dimension.flare.data.datasource.pinterest

import dev.dimension.flare.data.datasource.microblog.createMixedTimelinePageLoader
import dev.dimension.flare.data.datasource.microblog.paging.CacheableRemoteLoader
import dev.dimension.flare.data.datasource.microblog.paging.PagingRequest
import dev.dimension.flare.data.datasource.microblog.paging.PagingResult
import dev.dimension.flare.data.model.ProxyRef
import dev.dimension.flare.data.model.tab.TimelineMergePolicy
import dev.dimension.flare.data.network.pinterest.PinterestService
import dev.dimension.flare.data.network.pinterest.extractPinterestPinId
import dev.dimension.flare.data.network.pinterest.resolvePinterestShortLink
import dev.dimension.flare.data.platform.PINTEREST_HOST
import dev.dimension.flare.data.platform.PINTEREST_PLATFORM_ID
import dev.dimension.flare.data.platform.PinterestPlatformSpec
import dev.dimension.flare.data.platform.extractPinterestCredentialFromHeader
import dev.dimension.flare.model.AccountType
import dev.dimension.flare.model.MicroBlogKey
import dev.dimension.flare.ui.model.ClickEvent
import dev.dimension.flare.ui.model.UiIcon
import dev.dimension.flare.ui.model.UiMedia
import dev.dimension.flare.ui.model.UiTimelineV2
import dev.dimension.flare.ui.model.UiTranslatableText
import dev.dimension.flare.ui.model.asType
import dev.dimension.flare.ui.render.toUi
import dev.dimension.flare.ui.render.toUiPlainText
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class PinterestHomeFeedAndMixedTimelineTest {
    private val accountKey = MicroBlogKey("99001122", PINTEREST_HOST)
    private val credential =
        requireNotNull(
            extractPinterestCredentialFromHeader(
                rawCookieHeader = "_auth=1; _pinterest_sess=\"valid_home_sess\"; csrftoken=csrf_home_1",
            ),
        )

    @Test
    fun filtersAdsAndBoardModulesAdvancesAcrossAllAdPagesAndStopsOnEndSentinel() =
        runTest {
            val requestedBookmarks = mutableListOf<String?>()
            val engine =
                MockEngine { request ->
                    assertEquals("/resource/UserHomefeedResource/get/", request.url.encodedPath)
                    val dataJson = Json.parseToJsonElement(assertNotNull(request.url.parameters["data"])).jsonObject
                    val bookmarks =
                        dataJson["options"]
                            ?.jsonObject
                            ?.get("bookmarks")
                            ?.jsonArray
                            .orEmpty()
                    val bookmark = bookmarks.firstOrNull()?.jsonPrimitive?.content
                    requestedBookmarks += bookmark

                    val body =
                        when (bookmark) {
                            null -> {
                                """
                                {
                                  "resource_response": {
                                    "status": "success",
                                    "bookmark": "bm_page_2",
                                    "data": [
                                      ${sampleImagePinJson(id = "1001", title = "Anime Illustration", width = 1200, height = 1800)},
                                      {"id": "9001", "type": "pin", "is_promoted": true, "images": {"orig": {"url": "https://i.pinimg.com/originals/ad/1.jpg", "width": 800, "height": 800}}},
                                      {"id": "9002", "type": "board", "name": "Recommended Board"},
                                      {"id": "9003", "type": "pin", "promoter": {"id": "55"}, "images": {"orig": {"url": "https://i.pinimg.com/originals/ad/2.jpg", "width": 800, "height": 800}}},
                                      ${sampleImagePinJson(id = "1001", title = "Duplicate In Same Page", width = 1200, height = 1800)},
                                      ${sampleGifPinJson(id = "1002")}
                                    ]
                                  }
                                }
                                """.trimIndent()
                            }

                            // Entire page consists only of ads, but has a valid next bookmark
                            "bm_page_2" -> {
                                """
                                {
                                  "resource_response": {
                                    "status": "success",
                                    "bookmark": "bm_page_3",
                                    "data": [
                                      {"id": "9004", "type": "pin", "is_promoted": true, "images": {"orig": {"url": "https://i.pinimg.com/originals/ad/3.jpg", "width": 800, "height": 800}}},
                                      {"id": "9005", "type": "interest", "name": "Concept Art"}
                                    ]
                                  }
                                }
                                """.trimIndent()
                            }

                            // Final page terminates with "-end-"
                            "bm_page_3" -> {
                                """
                                {
                                  "resource_response": {
                                    "status": "success",
                                    "bookmark": "-end-",
                                    "data": [
                                      ${sampleVideoPinJson(id = "1003")},
                                      ${sampleCarouselPinJson(id = "1004")}
                                    ]
                                  }
                                }
                                """.trimIndent()
                            }

                            else -> {
                                error("Unexpected bookmark: $bookmark")
                            }
                        }

                    respond(
                        content = body,
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }

            val service = PinterestService(credentialFlow = flowOf(credential), accountKey = accountKey, engine = engine)
            val fixedAnchor = Instant.fromEpochSeconds(1_760_000_000L)
            val mediator = PinterestHomeFeedRemoteMediator(accountKey = accountKey, service = service, clockNow = { fixedAnchor })

            assertFalse(mediator.canJoinTimeline)
            assertTrue(mediator.refreshGapOncePerSession)

            // Page 1: Ads, boards, and intra-page duplicate filtered out; 1001 and 1002 retained
            val page1 = mediator.load(pageSize = 20, request = PagingRequest.Refresh)
            assertEquals(listOf("1001", "1002"), page1.data.map { it.statusKey.id })
            val nextKey1 = assertNotNull(page1.nextKey)

            // Verify image spec mapping, aspect ratio, board label, external card, and proxy binding
            val firstPost = assertIs<UiTimelineV2.Post>(page1.data[0])
            val firstImage = assertIs<UiMedia.Image>(firstPost.images.single())
            assertEquals("https://i.pinimg.com/originals/10/01/full.jpg", firstImage.url)
            assertEquals("https://i.pinimg.com/736x/10/01/preview.jpg", firstImage.previewUrl)
            assertEquals(1200f, firstImage.width)
            assertEquals(1800f, firstImage.height)
            assertEquals(ProxyRef.forAccount(accountKey), firstImage.proxy)
            assertEquals(mapOf(HttpHeaders.Referrer to "https://www.pinterest.com/"), firstImage.customHeaders?.toMap())
            assertFalse(firstImage.customHeaders.orEmpty().containsKey(HttpHeaders.Cookie))
            assertEquals("Character Design", firstPost.sourceChannel?.name)
            assertEquals("https://artstation.example/work/1001", firstPost.card?.url)
            assertNull(firstPost.card?.media)

            // Verify GIF mapping
            val gifPost = assertIs<UiTimelineV2.Post>(page1.data[1])
            val gifMedia = assertIs<UiMedia.Gif>(gifPost.images.single())
            assertEquals("https://i.pinimg.com/originals/10/02/anim.gif", gifMedia.url)
            assertEquals("https://i.pinimg.com/474x/10/02/static.jpg", gifMedia.previewUrl)

            // Verify monotonic synthetic timestamps preserve Pinterest recommendation rank order
            assertTrue(firstPost.createdAt.value > gifPost.createdAt.value)

            // Page 2: All-ad page returns empty data but advances nextKey
            val page2 = mediator.load(pageSize = 20, request = PagingRequest.Append(nextKey1))
            assertTrue(page2.data.isEmpty())
            val nextKey2 = assertNotNull(page2.nextKey)

            // Page 3: Video + Carousel mapped and "-end-" stops pagination
            val page3 = mediator.load(pageSize = 20, request = PagingRequest.Append(nextKey2))
            assertEquals(listOf("1003", "1004"), page3.data.map { it.statusKey.id })
            assertNull(page3.nextKey)

            val videoPost = assertIs<UiTimelineV2.Post>(page3.data[0])
            val videoMedia = assertIs<UiMedia.Video>(videoPost.images.single())
            assertEquals("https://v1.pinimg.com/videos/mc/720p/10/03/clip.mp4", videoMedia.url)
            assertEquals("https://v1.pinimg.com/videos/mc/720p/10/03/clip.mp4", videoMedia.downloadUrl)
            assertEquals("https://i.pinimg.com/736x/10/03/thumb.jpg", videoMedia.thumbnailUrl)

            val carouselPost = assertIs<UiTimelineV2.Post>(page3.data[1])
            assertEquals(2, carouselPost.images.size)

            assertEquals(listOf(null, "bm_page_2", "bm_page_3"), requestedBookmarks)
        }

    @Test
    fun terminatesOnDuplicateBookmarkLoopAndExcludesSeenPinsInRecommendationRefresh() =
        runTest {
            val engine =
                MockEngine { request ->
                    val dataJson = Json.parseToJsonElement(assertNotNull(request.url.parameters["data"])).jsonObject
                    val bookmark =
                        dataJson["options"]
                            ?.jsonObject
                            ?.get("bookmarks")
                            ?.jsonArray
                            ?.firstOrNull()
                            ?.jsonPrimitive
                            ?.content
                    val body =
                        when (bookmark) {
                            null -> {
                                """
                                {"resource_response":{"status":"success","bookmark":"cursor_a","data":[${sampleImagePinJson(
                                    "2001",
                                    "First",
                                )}]}}
                                """.trimIndent()
                            }

                            // Server loops back to an earlier cursor
                            "cursor_a" -> {
                                """
                                {"resource_response":{"status":"success","bookmark":"cursor_b","data":[${sampleImagePinJson(
                                    "2002",
                                    "Second",
                                )}]}}
                                """.trimIndent()
                            }

                            "cursor_b" -> {
                                """
                                {"resource_response":{"status":"success","bookmark":"cursor_a","data":[${sampleImagePinJson(
                                    "2003",
                                    "Third",
                                )}]}}
                                """.trimIndent()
                            }

                            else -> {
                                error("Unexpected cursor: $bookmark")
                            }
                        }
                    respond(
                        content = body,
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }

            val service = PinterestService(credentialFlow = flowOf(credential), accountKey = accountKey, engine = engine)
            val mediator = PinterestHomeFeedRemoteMediator(accountKey = accountKey, service = service)

            val first = mediator.load(10, PagingRequest.Refresh)
            val second = mediator.load(10, PagingRequest.Append(assertNotNull(first.nextKey)))
            val third = mediator.load(10, PagingRequest.Append(assertNotNull(second.nextKey)))

            assertEquals(listOf("2003"), third.data.map { it.statusKey.id })
            assertNull(third.nextKey)

            // loadRecommendations filters out seenPostIds / accessed items
            val fresh = mediator.loadRecommendations(pageSize = 10, cursor = "cursor_a", seenPostIds = listOf("2002"))
            assertTrue(fresh.data.isEmpty())
        }

    @Test
    fun interleavesWithXAndWeiboInMixedTimelineWithoutSinkingOrDuplicatingAcrossPolicies() =
        runTest {
            val baseInstant = Instant.fromEpochSeconds(1_765_000_000L)
            val engine =
                MockEngine { request ->
                    val dataJson = Json.parseToJsonElement(assertNotNull(request.url.parameters["data"])).jsonObject
                    val bookmark =
                        dataJson["options"]
                            ?.jsonObject
                            ?.get("bookmarks")
                            ?.jsonArray
                            ?.firstOrNull()
                            ?.jsonPrimitive
                            ?.content
                    // Raw created_at on recommended pins is years old (2021), testing synthetic batch timestamp interleaving
                    val body =
                        when (bookmark) {
                            null -> {
                                """
                                {
                                  "resource_response": {
                                    "status": "success",
                                    "bookmark": "pin_p2",
                                    "data": [
                                      ${sampleImagePinJson("3001", "Pin 1", createdAt = "Mon, 10 May 2021 08:00:00 +0000")},
                                      ${sampleImagePinJson("3002", "Pin 2", createdAt = "Tue, 11 May 2021 08:00:00 +0000")}
                                    ]
                                  }
                                }
                                """.trimIndent()
                            }

                            "pin_p2" -> {
                                """
                                {
                                  "resource_response": {
                                    "status": "success",
                                    "bookmark": "-end-",
                                    "data": [
                                      ${sampleImagePinJson("3002", "Duplicate From Page 1")},
                                      ${sampleImagePinJson("3003", "Pin 3", createdAt = "Wed, 12 May 2021 08:00:00 +0000")}
                                    ]
                                  }
                                }
                                """.trimIndent()
                            }

                            else -> {
                                error("Unexpected cursor $bookmark")
                            }
                        }
                    respond(
                        content = body,
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }

            for (policy in TimelineMergePolicy.entries) {
                val service = PinterestService(credentialFlow = flowOf(credential), accountKey = accountKey, engine = engine)
                val pinterestLoader =
                    PinterestHomeFeedRemoteMediator(
                        accountKey = accountKey,
                        service = service,
                        clockNow = { baseInstant },
                    )
                val xLoader =
                    fakeChronologicalSource(
                        key = "home_x@x.com",
                        platformId = "xQt",
                        host = "x.com",
                        pages =
                            listOf(
                                listOf(
                                    "x1" to (baseInstant + 2.seconds),
                                    "x2" to (baseInstant - 10.seconds),
                                ),
                                listOf(
                                    "x3" to (baseInstant - 30.seconds),
                                ),
                            ),
                    )
                val weiboLoader =
                    fakeChronologicalSource(
                        key = "home_weibo@m.weibo.cn",
                        platformId = "VVo",
                        host = "m.weibo.cn",
                        pages =
                            listOf(
                                listOf(
                                    "wb1" to (baseInstant - 0.seconds),
                                    "wb2" to (baseInstant - 20.seconds),
                                ),
                            ),
                    )

                val seenKeys = mutableSetOf<MicroBlogKey>()
                val mixedLoader =
                    createMixedTimelinePageLoader(
                        sources = listOf(pinterestLoader, xLoader, weiboLoader),
                        policy = policy,
                        exclude = { item -> item.statusKey in seenKeys },
                    )

                val refreshResult = mixedLoader.load(pageSize = 6, request = PagingRequest.Refresh)
                assertTrue(pinterestLoader.pagingKey in refreshResult.refreshedSources)
                if (policy == TimelineMergePolicy.Time) {
                    assertTrue(pinterestLoader.pagingKey in refreshResult.refreshedRecommendations)
                }
                assertTrue(refreshResult.data.any { it.statusKey.host == PINTEREST_HOST })
                assertTrue(refreshResult.data.any { it.statusKey.host == "x.com" })
                assertTrue(refreshResult.data.any { it.statusKey.host == "m.weibo.cn" })

                val allItems = mutableListOf<UiTimelineV2>()
                allItems += refreshResult.data
                seenKeys += refreshResult.data.map { it.statusKey }

                var nextCursor = refreshResult.nextKey
                var guard = 0
                while (nextCursor != null && guard < 10) {
                    guard++
                    val pageResult = mixedLoader.load(pageSize = 6, request = PagingRequest.Append(nextCursor))
                    allItems += pageResult.data
                    seenKeys += pageResult.data.map { it.statusKey }
                    nextCursor = pageResult.nextKey
                }

                // Under Time and TimePerPage, Pinterest pins must interleave above older X/Weibo posts (wb2)
                if (policy == TimelineMergePolicy.Time || policy == TimelineMergePolicy.TimePerPage) {
                    val firstPinIdx = allItems.indexOfFirst { it.statusKey.host == PINTEREST_HOST }
                    val olderWeiboIdx = allItems.indexOfFirst { it.statusKey.id == "wb2" }
                    assertTrue(
                        firstPinIdx in 0..<olderWeiboIdx,
                        "Expected Pinterest pin before older Weibo post under $policy",
                    )
                }

                val combinedKeys = allItems.map { it.statusKey }
                assertEquals(combinedKeys.distinct(), combinedKeys, "Duplicate statusKey found under $policy")
                assertTrue(combinedKeys.any { it.id == "3003" && it.host == PINTEREST_HOST })
            }
        }

    @Test
    fun resolvesPinDeepLinksAndShortLinksCleanly() =
        runTest {
            assertEquals("123456789012345", extractPinterestPinId("123456789012345"))
            assertEquals("123456789012345", extractPinterestPinId("anime-scenery-wallpaper--123456789012345"))
            assertNull(extractPinterestPinId("not-a-pin"))

            val rules = PinterestPlatformSpec.deepLinks(accountKey)
            assertTrue(rules.any { it.uriPattern == "https://www.pinterest.com/pin/{value}/" })
            assertTrue(rules.any { it.uriPattern == "https://pinterest.com/pin/{value}" })

            val shortLinkClient =
                HttpClient(
                    MockEngine { request ->
                        assertEquals("pin.it", request.url.host)
                        assertNull(request.headers[HttpHeaders.Cookie])
                        respond(
                            content = "",
                            status = HttpStatusCode.Found,
                            headers =
                                headersOf(
                                    HttpHeaders.Location,
                                    "https://jp.pinterest.com/pin/554433221100/sent/?invite_code=secret123&sfo=1",
                                ),
                        )
                    },
                ) {
                    followRedirects = false
                }
            try {
                val resolved = resolvePinterestShortLink("https://pin.it/3AbCdEf", client = shortLinkClient)
                assertEquals("https://www.pinterest.com/pin/554433221100/", resolved)
            } finally {
                shortLinkClient.close()
            }
        }

    private fun fakeChronologicalSource(
        key: String,
        platformId: String,
        host: String,
        pages: List<List<Pair<String, Instant>>>,
    ): CacheableRemoteLoader<UiTimelineV2> =
        object : CacheableRemoteLoader<UiTimelineV2> {
            override val pagingKey: String = key
            override val canJoinTimeline: Boolean = true

            override suspend fun load(
                pageSize: Int,
                request: PagingRequest,
            ): PagingResult<UiTimelineV2> {
                val pageIndex =
                    when (request) {
                        PagingRequest.Refresh -> 0
                        is PagingRequest.Append -> request.nextKey.toInt()
                        is PagingRequest.Prepend -> return PagingResult(endOfPaginationReached = true)
                    }
                val items =
                    pages.getOrNull(pageIndex).orEmpty().map { (id, timestamp) ->
                        val statusKey = MicroBlogKey(id, host)
                        val sourceAccount = MicroBlogKey("acct_$platformId", host)
                        UiTimelineV2.Post(
                            platformId = platformId,
                            platformIcon = UiIcon.World.asType(),
                            images = persistentListOf(),
                            sensitive = false,
                            contentWarning = null,
                            user = null,
                            content = UiTranslatableText(original = "Post $id".toUiPlainText()),
                            actions = persistentListOf(),
                            poll = null,
                            card = null,
                            statusKey = statusKey,
                            createdAt = timestamp.toUi(),
                            clickEvent = ClickEvent.Noop,
                            accountType = AccountType.Specific(sourceAccount),
                        )
                    }
                val nextIdx = (pageIndex + 1).takeIf { it < pages.size }?.toString()
                return PagingResult(
                    data = items,
                    nextKey = nextIdx,
                    endOfPaginationReached = nextIdx == null,
                )
            }
        }
}

private fun sampleImagePinJson(
    id: String,
    title: String,
    width: Int = 1000,
    height: Int = 1500,
    createdAt: String = "Sat, 14 Dec 2024 10:20:30 +0000",
): String =
    """
    {
      "id": "$id",
      "type": "pin",
      "is_promoted": false,
      "title": "$title",
      "description": "Detailed study for $title",
      "alt_text": "Alt for $id",
      "created_at": "$createdAt",
      "link": "https://artstation.example/work/$id",
      "domain": "artstation.example",
      "rich_metadata": {
        "title": "$title on ArtStation",
        "site_name": "ArtStation"
      },
      "board": {
        "id": "board_77",
        "name": "Character Design",
        "url": "/artist/character-design/"
      },
      "pinner": {
        "id": "445566",
        "username": "sakura_skate",
        "full_name": "Sakura Kawasaki",
        "image_xlarge_url": "https://i.pinimg.com/280x280_RS/11/22/33/sakura.jpg"
      },
      "images": {
        "474x": { "url": "https://i.pinimg.com/474x/10/01/small.jpg", "width": 474, "height": 711 },
        "736x": { "url": "https://i.pinimg.com/736x/10/01/preview.jpg", "width": 736, "height": 1104 },
        "orig": { "url": "https://i.pinimg.com/originals/10/01/full.jpg", "width": $width, "height": $height }
      }
    }
    """.trimIndent()

private fun sampleGifPinJson(id: String): String =
    """
    {
      "id": "$id",
      "type": "pin",
      "is_promoted": false,
      "title": "Animated Loop",
      "embed": {
        "src": "https://i.pinimg.com/originals/10/02/anim.gif",
        "type": "gif",
        "width": 600,
        "height": 600
      },
      "images": {
        "474x": { "url": "https://i.pinimg.com/474x/10/02/static.jpg", "width": 474, "height": 474 },
        "orig": { "url": "https://i.pinimg.com/originals/10/02/anim.gif", "width": 600, "height": 600 }
      }
    }
    """.trimIndent()

private fun sampleVideoPinJson(id: String): String =
    """
    {
      "id": "$id",
      "type": "pin",
      "is_promoted": false,
      "title": "Process Timelapse",
      "images": {
        "736x": { "url": "https://i.pinimg.com/736x/10/03/thumb.jpg", "width": 720, "height": 1280 }
      },
      "videos": {
        "video_list": {
          "V_HLSV4": { "url": "https://v1.pinimg.com/videos/mc/hls/10/03/master.m3u8", "width": 720, "height": 1280, "duration": 15200 },
          "V_720P": { "url": "https://v1.pinimg.com/videos/mc/720p/10/03/clip.mp4", "width": 720, "height": 1280, "duration": 15200 }
        }
      }
    }
    """.trimIndent()

private fun sampleCarouselPinJson(id: String): String =
    """
    {
      "id": "$id",
      "type": "pin",
      "is_promoted": false,
      "title": "Color Palette Sheets",
      "images": {
        "orig": { "url": "https://i.pinimg.com/originals/10/04/cover.jpg", "width": 1000, "height": 1000 }
      },
      "carousel_data": {
        "carousel_slots": [
          {
            "title": "Slide 1",
            "images": {
              "736x": { "url": "https://i.pinimg.com/736x/10/04/s1.jpg", "width": 736, "height": 736 },
              "orig": { "url": "https://i.pinimg.com/originals/10/04/s1_orig.jpg", "width": 1200, "height": 1200 }
            }
          },
          {
            "title": "Slide 2",
            "images": {
              "736x": { "url": "https://i.pinimg.com/736x/10/04/s2.jpg", "width": 736, "height": 736 },
              "orig": { "url": "https://i.pinimg.com/originals/10/04/s2_orig.jpg", "width": 1200, "height": 1200 }
            }
          }
        ]
      }
    }
    """.trimIndent()
