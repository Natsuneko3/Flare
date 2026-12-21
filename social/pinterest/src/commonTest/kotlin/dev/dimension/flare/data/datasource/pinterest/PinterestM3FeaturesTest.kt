package dev.dimension.flare.data.datasource.pinterest

import androidx.paging.PagingSource
import dev.dimension.flare.data.datasource.microblog.ActionMenu
import dev.dimension.flare.data.datasource.microblog.DatabaseUpdater
import dev.dimension.flare.data.datasource.microblog.PostActionFamily
import dev.dimension.flare.data.datasource.microblog.PostEvent
import dev.dimension.flare.data.datasource.microblog.ProfileTab
import dev.dimension.flare.data.datasource.microblog.SearchOperation
import dev.dimension.flare.data.datasource.microblog.SemanticPostAction
import dev.dimension.flare.data.datasource.microblog.paging.CacheableRemoteLoader
import dev.dimension.flare.data.datasource.microblog.paging.PagingRequest
import dev.dimension.flare.data.model.IconType
import dev.dimension.flare.data.model.TimelineDisplayMode
import dev.dimension.flare.data.model.appearance.AppearanceKeys
import dev.dimension.flare.data.model.tab.TimelineCandidate
import dev.dimension.flare.data.network.pinterest.PinterestService
import dev.dimension.flare.data.platform.PINTEREST_BOARD_TIMELINE_SPEC_ID
import dev.dimension.flare.data.platform.PINTEREST_FOLLOWING_TIMELINE_SPEC_ID
import dev.dimension.flare.data.platform.PINTEREST_HOME_TIMELINE_SPEC_ID
import dev.dimension.flare.data.platform.PINTEREST_HOST
import dev.dimension.flare.data.platform.extractPinterestCredentialFromHeader
import dev.dimension.flare.model.MicroBlogKey
import dev.dimension.flare.ui.model.UiIcon
import dev.dimension.flare.ui.model.UiNumber
import dev.dimension.flare.ui.model.UiProfile
import dev.dimension.flare.ui.model.UiTimelineV2
import dev.dimension.flare.ui.presenter.login.LoginContext
import dev.dimension.flare.ui.presenter.login.LoginMethodType
import dev.dimension.flare.ui.presenter.login.PinterestCookieImportLoginHandler
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.forms.FormDataContent
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PinterestM3FeaturesTest {
    private val accountKey = MicroBlogKey("84210987654321", PINTEREST_HOST)

    @Test
    fun fetchingOwnProfileByNumericAccountIdResolvesUsernameAndMatchesAccountKey() =
        runTest {
            // Regression test for Accounts screen skeleton bug:
            // 1) Manual Cookie login without pre-saved username in credential
            // 2) UserHandler.userById(accountKey.id) queries by numeric accountKey.id
            // 3) Returned UiProfile.key MUST equal accountKey (numeric ID), while exposing avatar, display name, and @handle
            val initialCredential =
                requireNotNull(
                    extractPinterestCredentialFromHeader(
                        rawCookieHeader = "_auth=1; _pinterest_sess=\"manual_sess\"; csrftoken=csrf_manual",
                    ),
                )
            assertNull(initialCredential.username)
            val credentialState = MutableStateFlow(initialCredential)
            val userResourceQueries = mutableListOf<String>()

            val engine =
                MockEngine { request ->
                    when (request.url.encodedPath) {
                        "/resource/UserSettingsResource/get/" -> {
                            // Simulates UserSettingsResource returning numeric id + username in client_context/data without avatar
                            respond(
                                content =
                                    """
                                    {
                                      "resource_response": {
                                        "status": "success",
                                        "data": {
                                          "id": "84210987654321",
                                          "first_name": "Sakura",
                                          "last_name": "Kawasaki"
                                        }
                                      },
                                      "client_context": {
                                        "app_version": "m3-v1",
                                        "is_authenticated": true,
                                        "user": {
                                          "id": "84210987654321",
                                          "username": "sakura_figure_skating"
                                        }
                                      }
                                    }
                                    """.trimIndent(),
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                            )
                        }

                        "/resource/UserResource/get/" -> {
                            val rawData = assertNotNull(request.url.parameters["data"])
                            val options = Json.parseToJsonElement(rawData).jsonObject["options"]!!.jsonObject
                            assertNull(options["user_id"], "UserResource must be queried by username, not numeric user_id")
                            val username = options["username"]!!.jsonPrimitive.content
                            userResourceQueries += username
                            respond(
                                content =
                                    """
                                    {
                                      "resource_response": {
                                        "status": "success",
                                        "data": {
                                          "id": "84210987654321",
                                          "username": "sakura_figure_skating",
                                          "full_name": "Sakura Kawasaki",
                                          "about": "Figure skating & outfits",
                                          "image_xlarge_url": "https://i.pinimg.com/280x280_RS/aa/bb/cc/sakura_hd.jpg",
                                          "follower_count": 4600,
                                          "following_count": 128,
                                          "pin_count": 315
                                        }
                                      }
                                    }
                                    """.trimIndent(),
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                            )
                        }

                        else -> {
                            error("Unexpected request: ${request.url.encodedPath}")
                        }
                    }
                }

            // Verify manual cookie import immediately seeds UiProfile keyed by numeric accountKey
            var seededProfile: UiProfile? = null
            val importHandler =
                PinterestCookieImportLoginHandler(
                    context =
                        LoginContext(
                            host = PINTEREST_HOST,
                            methodType = LoginMethodType.CredentialImport,
                            onSuccess = {},
                        ),
                    accountSaver = { _, savedCred -> credentialState.value = savedCred },
                    profileSeeder = { key, profile, _ ->
                        assertEquals(accountKey, key)
                        seededProfile = profile
                    },
                    engine = engine,
                )
            importHandler.updateField("_pinterest_sess", "manual_sess")
            importHandler.updateField("csrftoken", "csrf_manual")
            importHandler.perform("login")

            val seeded = assertNotNull(seededProfile)
            assertEquals(accountKey, seeded.key)
            assertEquals("sakura_figure_skating", seeded.handle.raw)
            assertEquals("Sakura Kawasaki", seeded.name.raw)
            assertEquals("https://i.pinimg.com/280x280_RS/aa/bb/cc/sakura_hd.jpg", seeded.avatar?.url)
            assertEquals("sakura_figure_skating", credentialState.value.username)

            // Verify AccountsPresenter -> UserHandler.userById(accountKey.id) path (both with and without saved username)
            val dataSourceWithSavedUsername =
                PinterestDataSource(
                    accountKey = accountKey,
                    service =
                        PinterestService(
                            credentialFlow = credentialState,
                            accountKey = accountKey,
                            onCredentialRefreshed = { prev, next -> credentialState.compareAndSet(prev, next) },
                            engine = engine,
                        ),
                )
            val profileFromSavedUsername = dataSourceWithSavedUsername.userById(accountKey.id)
            assertEquals(accountKey, profileFromSavedUsername.key)
            assertEquals("sakura_figure_skating", profileFromSavedUsername.handle.raw)
            assertEquals("Sakura Kawasaki", profileFromSavedUsername.name.raw)
            assertEquals("https://i.pinimg.com/280x280_RS/aa/bb/cc/sakura_hd.jpg", profileFromSavedUsername.avatar?.url)
            assertEquals(4600L, profileFromSavedUsername.matrices.fansCount)

            // Simulate legacy persisted credential missing `username`: still resolves cleanly via UserSettingsResource + UserResource
            val legacyState = MutableStateFlow(initialCredential.copy(username = null))
            val dataSourceLegacy =
                PinterestDataSource(
                    accountKey = accountKey,
                    service =
                        PinterestService(
                            credentialFlow = legacyState,
                            accountKey = accountKey,
                            onCredentialRefreshed = { prev, next -> legacyState.compareAndSet(prev, next) },
                            engine = engine,
                        ),
                )
            val profileFromLegacy = dataSourceLegacy.userById(accountKey.id)
            assertEquals(accountKey, profileFromLegacy.key)
            assertEquals("sakura_figure_skating", profileFromLegacy.handle.raw)
            assertEquals("Sakura Kawasaki", profileFromLegacy.name.raw)
            assertEquals("https://i.pinimg.com/280x280_RS/aa/bb/cc/sakura_hd.jpg", profileFromLegacy.avatar?.url)
            assertTrue(userResourceQueries.all { it == "sakura_figure_skating" })
        }

    @Test
    fun supportsFollowingFeedBoardsPinnableTabsAndBoardFeedPagination() =
        runTest {
            val credential =
                requireNotNull(
                    extractPinterestCredentialFromHeader(
                        rawCookieHeader = "_auth=1; _pinterest_sess=\"m3_sess\"; csrftoken=csrf_m3",
                    ),
                ).copy(username = "nagi_art")

            val engine =
                MockEngine { request ->
                    when (request.url.encodedPath) {
                        "/resource/UserFollowingFeedResource/get/" -> {
                            assertEquals("/following/", request.headers["X-Pinterest-Source-Url"])
                            respond(
                                content =
                                    """
                                    {
                                      "resource_response": {
                                        "status": "success",
                                        "bookmark": "-end-",
                                        "data": [
                                          ${pinFixture("4001", "Followed Creator Pin", saves = 42)}
                                        ]
                                      }
                                    }
                                    """.trimIndent(),
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                            )
                        }

                        "/resource/BoardsResource/get/" -> {
                            assertEquals("/nagi_art/_saved/", request.headers["X-Pinterest-Source-Url"])
                            respond(
                                content =
                                    """
                                    {
                                      "resource_response": {
                                        "status": "success",
                                        "bookmark": "-end-",
                                        "data": [
                                          {
                                            "id": "550011",
                                            "type": "board",
                                            "name": "Anime Backgrounds",
                                            "url": "/nagi_art/anime-backgrounds/",
                                            "pin_count": 120,
                                            "image_cover_hd_url": "https://i.pinimg.com/474x/ab/cd/cover1.jpg"
                                          },
                                          {
                                            "id": "550022",
                                            "type": "board",
                                            "name": "Color Studies",
                                            "url": "/nagi_art/color-studies/",
                                            "pin_count": 64
                                          }
                                        ]
                                      }
                                    }
                                    """.trimIndent(),
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                            )
                        }

                        "/resource/BoardFeedResource/get/" -> {
                            val options =
                                Json
                                    .parseToJsonElement(assertNotNull(request.url.parameters["data"]))
                                    .jsonObject["options"]!!
                                    .jsonObject
                            assertEquals("550011", options["board_id"]?.jsonPrimitive?.content)
                            assertEquals("/nagi_art/anime-backgrounds/", request.headers["X-Pinterest-Source-Url"])
                            respond(
                                content =
                                    """
                                    {
                                      "resource_response": {
                                        "status": "success",
                                        "bookmark": "-end-",
                                        "data": [
                                          ${pinFixture("4002", "Sky Study in Board", saves = 88)}
                                        ]
                                      }
                                    }
                                    """.trimIndent(),
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                            )
                        }

                        else -> {
                            error("Unexpected path: ${request.url.encodedPath}")
                        }
                    }
                }

            val service = PinterestService(credentialFlow = flowOf(credential), accountKey = accountKey, engine = engine)
            val dataSource = PinterestDataSource(accountKey = accountKey, service = service)

            // Verify builtInTimelineTabs exposes Home + Following and defaults to Gallery mode
            assertEquals(
                listOf(PINTEREST_HOME_TIMELINE_SPEC_ID, PINTEREST_FOLLOWING_TIMELINE_SPEC_ID),
                dataSource.builtInTimelineTabs.map { it.target.spec.id },
            )
            assertTrue(
                dataSource.defaultTabs.all {
                    it.appearancePatch?.get(AppearanceKeys.TimelineDisplayMode) == TimelineDisplayMode.Gallery
                },
            )
            assertTrue(
                dataSource.builtInTimelineTabs.all {
                    it.appearancePatch?.get(AppearanceKeys.TimelineDisplayMode) == TimelineDisplayMode.Gallery
                },
            )

            // Verify Following Feed loads cleanly
            val followingLoader = dataSource.followingTimeline() as CacheableRemoteLoader<UiTimelineV2>
            val followingPage = followingLoader.load(20, PagingRequest.Refresh)
            assertEquals(listOf("4001"), followingPage.data.map { it.statusKey.id })
            assertNull(followingPage.nextKey)

            // Verify PinnableTimelineTabDataSource boards paging source
            assertEquals(1, dataSource.pinnableTimelineTabs.size)
            val boardsPagingSource = PinterestBoardsPagingSource(service = service, accountKey = accountKey)
            val loadResult =
                boardsPagingSource.load(
                    PagingSource.LoadParams.Refresh(
                        key = null,
                        loadSize = 20,
                        placeholdersEnabled = false,
                    ),
                )
            val boardsPage = assertIs<PagingSource.LoadResult.Page<String, TimelineCandidate<*>>>(loadResult)
            assertEquals(2, boardsPage.data.size)
            val firstCandidate = boardsPage.data[0]
            assertEquals(PINTEREST_BOARD_TIMELINE_SPEC_ID, firstCandidate.target.spec.id)
            assertIs<IconType.Url>(firstCandidate.icon)
            assertEquals(
                TimelineDisplayMode.Gallery,
                firstCandidate.appearancePatch?.get(AppearanceKeys.TimelineDisplayMode),
            )

            // Verify profileTabs includes Posts + each Board tab in Gallery mode
            val profileTabs = dataSource.profileTabs(accountKey)
            assertEquals(3, profileTabs.size)
            assertEquals("pinterest_board_550011", profileTabs[1].id)
            assertTrue(profileTabs.all { it.displayType == ProfileTab.DisplayType.Gallery && !it.showAllImagesInGallery })

            // Verify BoardFeedResource loads pins inside the selected board
            val boardLoader =
                dataSource.boardTimeline(
                    boardId = "550011",
                    boardUrl = "/nagi_art/anime-backgrounds/",
                ) as CacheableRemoteLoader<UiTimelineV2>
            val boardPins = boardLoader.load(20, PagingRequest.Refresh)
            assertEquals(listOf("4002"), boardPins.data.map { it.statusKey.id })
        }

    @Test
    fun supportsPinSearchPinDetailWithRelatedPinsAndSaveToBoardLifecycle() =
        runTest {
            val credential =
                requireNotNull(
                    extractPinterestCredentialFromHeader(
                        rawCookieHeader = "_auth=1; _pinterest_sess=\"m3_write_sess\"; csrftoken=csrf_write_1",
                    ),
                ).copy(username = "teresa_ikeda")

            var boardsEmpty = true
            val deletedPinIds = mutableListOf<String>()
            val repinRequests = mutableListOf<Pair<String, String>>()

            val engine =
                MockEngine { request ->
                    when (request.url.encodedPath) {
                        "/resource/BaseSearchResource/get/" -> {
                            val options =
                                Json
                                    .parseToJsonElement(assertNotNull(request.url.parameters["data"]))
                                    .jsonObject["options"]!!
                                    .jsonObject
                            assertEquals("pins", options["scope"]?.jsonPrimitive?.content)
                            assertEquals("mecha illustration", options["query"]?.jsonPrimitive?.content)
                            respond(
                                content =
                                    """
                                    {
                                      "resource_response": {
                                        "status": "success",
                                        "bookmark": "-end-",
                                        "data": {
                                          "results": [
                                            {"id": "9999", "type": "pin", "is_promoted": true, "images": {"orig": {"url": "https://i.pinimg.com/originals/ad/s.jpg", "width": 500, "height": 500}}},
                                            ${pinFixture("5001", "Mecha Concept Sheet", saves = 310)}
                                          ]
                                        }
                                      }
                                    }
                                    """.trimIndent(),
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                            )
                        }

                        "/resource/PinResource/get/" -> {
                            respond(
                                content =
                                    """
                                    {
                                      "resource_response": {
                                        "status": "success",
                                        "data": ${pinFixture("5001", "Mecha Concept Sheet", saves = 310)}
                                      }
                                    }
                                    """.trimIndent(),
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                            )
                        }

                        "/resource/RelatedModulesResource/get/" -> {
                            respond(
                                content =
                                    """
                                    {
                                      "resource_response": {
                                        "status": "success",
                                        "bookmark": "-end-",
                                        "data": [
                                          ${pinFixture("5001", "Focal Pin Should Be Filtered Out")},
                                          ${pinFixture("5002", "Similar Mecha Study 1", saves = 55)},
                                          ${pinFixture("5003", "Similar Mecha Study 2", saves = 29)}
                                        ]
                                      }
                                    }
                                    """.trimIndent(),
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                            )
                        }

                        "/resource/BoardsResource/get/" -> {
                            val listJson =
                                if (boardsEmpty) {
                                    "[]"
                                } else {
                                    """[{"id":"770088","type":"board","name":"Flare Saved"}]"""
                                }
                            respond(
                                content = """{"resource_response":{"status":"success","bookmark":"-end-","data":$listJson}}""",
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                            )
                        }

                        "/resource/BoardResource/create/" -> {
                            assertEquals(HttpMethod.Post, request.method)
                            assertEquals("https://www.pinterest.com", request.headers[HttpHeaders.Origin])
                            assertEquals("csrf_write_1", request.headers["X-CSRFToken"])
                            boardsEmpty = false
                            respond(
                                content = """{"resource_response":{"status":"success","data":{"id":"770088","name":"Flare Saved"}}}""",
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                            )
                        }

                        "/resource/RepinResource/create/" -> {
                            assertEquals(HttpMethod.Post, request.method)
                            assertEquals("https://www.pinterest.com", request.headers[HttpHeaders.Origin])
                            val form = assertIs<FormDataContent>(request.body)
                            val options =
                                Json
                                    .parseToJsonElement(assertNotNull(form.formData["data"]))
                                    .jsonObject["options"]!!
                                    .jsonObject
                            val boardId = options["board_id"]!!.jsonPrimitive.content
                            val pinId = options["pin_id"]!!.jsonPrimitive.content
                            repinRequests += boardId to pinId
                            respond(
                                content = """{"resource_response":{"status":"success","data":{"id":"888999000"}}}""",
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                            )
                        }

                        "/resource/PinResource/delete/" -> {
                            assertEquals(HttpMethod.Post, request.method)
                            val form = assertIs<FormDataContent>(request.body)
                            val options =
                                Json
                                    .parseToJsonElement(assertNotNull(form.formData["data"]))
                                    .jsonObject["options"]!!
                                    .jsonObject
                            deletedPinIds += options["id"]!!.jsonPrimitive.content
                            respond(
                                content = """{"resource_response":{"status":"success","data":{}}}""",
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                            )
                        }

                        else -> {
                            error("Unexpected path: ${request.url.encodedPath}")
                        }
                    }
                }

            val service = PinterestService(credentialFlow = flowOf(credential), accountKey = accountKey, engine = engine)
            val dataSource = PinterestDataSource(accountKey = accountKey, service = service)

            // 1) Pin Search (BaseSearchResource, scope = "pins")
            assertTrue(SearchOperation.Posts in dataSource.searchOperations)
            val searchLoader = dataSource.searchStatus("mecha illustration") as CacheableRemoteLoader<UiTimelineV2>
            val searchPage = searchLoader.load(20, PagingRequest.Refresh)
            assertEquals(listOf("5001"), searchPage.data.map { it.statusKey.id })

            // 2) Pin Detail + Related/Similar Pins (PinResource + RelatedModulesResource)
            val pinKey = MicroBlogKey("5001", PINTEREST_HOST)
            val detailPost = assertIs<UiTimelineV2.Post>(dataSource.status(pinKey))
            val initialBookmarkMenu =
                assertIs<ActionMenu.Item>(detailPost.actions.first { (it as? ActionMenu.Item)?.actionFamily == PostActionFamily.Bookmark })
            assertEquals(UiIcon.Bookmark, initialBookmarkMenu.icon)
            assertEquals(UiNumber(310L), initialBookmarkMenu.count)

            val detailTabs = dataSource.postDetailTabs(pinKey)
            assertEquals("related", detailTabs.tabs.single().id)
            val relatedTabLoader = detailTabs.tabs.single().loader(null) as CacheableRemoteLoader<UiTimelineV2>
            val relatedPage = relatedTabLoader.load(20, PagingRequest.Refresh)
            assertEquals(listOf("5002", "5003"), relatedPage.data.map { it.statusKey.id })

            val contextLoader = dataSource.context(pinKey) as CacheableRemoteLoader<UiTimelineV2>
            val contextFirst = contextLoader.load(20, PagingRequest.Refresh)
            assertEquals(listOf("5001"), contextFirst.data.map { it.statusKey.id })
            val contextRelated = contextLoader.load(20, PagingRequest.Append(assertNotNull(contextFirst.nextKey)))
            assertEquals(listOf("5002", "5003"), contextRelated.data.map { it.statusKey.id })

            // 3) Save to Board (auto-creates "Flare Saved" board when empty, calls RepinResource/create) & Unsave (PinResource/delete)
            val updatedMenus = mutableListOf<ActionMenu.Item>()
            val fakeUpdater =
                object : DatabaseUpdater {
                    override suspend fun deleteFromCache(postKey: MicroBlogKey) = Unit

                    override suspend fun updateCache(
                        postKey: MicroBlogKey,
                        update: suspend (UiTimelineV2) -> UiTimelineV2,
                    ) = Unit

                    override suspend fun updateActionMenu(
                        postKey: MicroBlogKey,
                        newActionMenu: ActionMenu.Item,
                    ) {
                        updatedMenus += newActionMenu
                    }
                }

            dataSource.handle(
                event =
                    PostEvent.Semantic(
                        postKey = pinKey,
                        action = SemanticPostAction.Bookmark,
                        actionToken = null,
                        count = 310L,
                        accountKey = accountKey,
                    ),
                updater = fakeUpdater,
            )
            assertEquals(listOf("770088" to "5001"), repinRequests)
            assertEquals(UiIcon.Unbookmark, updatedMenus.last().icon)
            assertEquals(UiNumber(311L), updatedMenus.last().count)

            dataSource.handle(
                event =
                    PostEvent.Semantic(
                        postKey = pinKey,
                        action = SemanticPostAction.Unbookmark,
                        actionToken = "888999000",
                        count = 311L,
                        accountKey = accountKey,
                    ),
                updater = fakeUpdater,
            )
            assertEquals(listOf("888999000"), deletedPinIds)
            assertEquals(UiIcon.Bookmark, updatedMenus.last().icon)
            assertEquals(UiNumber(310L), updatedMenus.last().count)
        }
}

private fun pinFixture(
    id: String,
    title: String,
    saves: Long = 10L,
): String =
    """
    {
      "id": "$id",
      "type": "pin",
      "is_promoted": false,
      "title": "$title",
      "description": "Detailed description for $title",
      "aggregated_pin_data": {
        "aggregated_stats": {
          "saves": $saves
        }
      },
      "pinner": {
        "id": "334455",
        "username": "creator_$id",
        "full_name": "Creator $id",
        "image_xlarge_url": "https://i.pinimg.com/280x280_RS/12/34/56/c.jpg"
      },
      "images": {
        "736x": { "url": "https://i.pinimg.com/736x/50/01/p_$id.jpg", "width": 736, "height": 1104 },
        "orig": { "url": "https://i.pinimg.com/originals/50/01/o_$id.jpg", "width": 1200, "height": 1800 }
      }
    }
    """.trimIndent()
