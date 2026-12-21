package dev.dimension.flare.data.network.pinterest

import dev.dimension.flare.data.platform.PINTEREST_HOST
import dev.dimension.flare.data.platform.PINTEREST_PLATFORM_ID
import dev.dimension.flare.data.platform.PinterestCredential
import dev.dimension.flare.data.platform.extractPinterestCredentialFromHeader
import dev.dimension.flare.data.repository.LoginExpiredException
import dev.dimension.flare.model.MicroBlogKey
import dev.dimension.flare.ui.model.UiAccount
import dev.dimension.flare.ui.presenter.login.LoginContext
import dev.dimension.flare.ui.presenter.login.LoginCookieAttributes
import dev.dimension.flare.ui.presenter.login.LoginCookieSnapshot
import dev.dimension.flare.ui.presenter.login.LoginCookieValue
import dev.dimension.flare.ui.presenter.login.LoginMethodType
import dev.dimension.flare.ui.presenter.login.PinterestAccountSaver
import dev.dimension.flare.ui.presenter.login.PinterestCookieImportLoginHandler
import dev.dimension.flare.ui.presenter.login.PinterestLoginProvider
import dev.dimension.flare.ui.presenter.login.PinterestWebCookieLoginHandler
import dev.dimension.flare.ui.presenter.login.ReloginTarget
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PinterestAuthAndSessionTest {
    @Test
    fun anonymousLoginPageCookiesWithAuthZeroAreRejectedWithoutNetworkCalls() =
        runTest {
            var networkCalls = 0
            val savedAccounts = mutableListOf<Pair<UiAccount, PinterestCredential>>()
            var succeeded = false
            val engine =
                MockEngine {
                    networkCalls++
                    error("Anonymous _auth=0 cookies must never trigger session verification")
                }

            val handler =
                PinterestWebCookieLoginHandler(
                    context =
                        LoginContext(
                            host = PINTEREST_HOST,
                            methodType = LoginMethodType.WebCookie,
                            onSuccess = { succeeded = true },
                        ),
                    accountSaver =
                        PinterestAccountSaver { account, credential ->
                            savedAccounts += account to credential
                        },
                    engine = engine,
                )

            val anonymousSnapshot =
                LoginCookieSnapshot(
                    values =
                        listOf(
                            LoginCookieValue(
                                sourceUrl = "https://www.pinterest.com/",
                                name = "_auth",
                                value = "0",
                                attributes = LoginCookieAttributes(domain = ".pinterest.com", path = "/"),
                            ),
                            LoginCookieValue(
                                sourceUrl = "https://www.pinterest.com/",
                                name = "_pinterest_sess",
                                value = "\"TWc9PSZhbm9ueW1vdXNfc2Vzc2lvbg==\"",
                                attributes = LoginCookieAttributes(domain = ".pinterest.com", path = "/", httpOnly = true),
                            ),
                            LoginCookieValue(
                                sourceUrl = "https://www.pinterest.com/",
                                name = "csrftoken",
                                value = "anon_csrf_token_123",
                                attributes = LoginCookieAttributes(domain = ".pinterest.com", path = "/"),
                            ),
                        ),
                    rawHeader = "_auth=0; _pinterest_sess=\"TWc9PSZhbm9ueW1vdXNfc2Vzc2lvbg==\"; csrftoken=anon_csrf_token_123",
                    userAgent = "FlareTestWebView/1.0",
                )

            val handled = handler.checkCookies(anonymousSnapshot)
            assertFalse(handled)
            assertFalse(succeeded)
            assertEquals(0, networkCalls)
            assertTrue(savedAccounts.isEmpty())
        }

    @Test
    fun authenticatedWebCookiesWithAuthOneVerifyViewerAndPersistAccount() =
        runTest {
            val savedAccounts = mutableListOf<Pair<UiAccount, PinterestCredential>>()
            var succeeded = false
            val engine =
                MockEngine { request ->
                    assertEquals("/resource/UserSettingsResource/get/", request.url.encodedPath)
                    assertEquals("csrf_live_token", request.headers["X-CSRFToken"])
                    assertEquals("XMLHttpRequest", request.headers["X-Requested-With"])
                    assertEquals("active", request.headers["X-Pinterest-AppState"])
                    assertEquals("/", request.headers["X-Pinterest-Source-Url"])
                    assertEquals("www/index.js", request.headers["X-Pinterest-PWS-Handler"])
                    assertEquals("FlareMobileWebView/2.0", request.headers[HttpHeaders.UserAgent])
                    val cookieHeader = assertNotNull(request.headers[HttpHeaders.Cookie])
                    assertTrue(cookieHeader.contains("_auth=1"))
                    assertTrue(cookieHeader.contains("_pinterest_sess=\"TWc9PSZhdXRoZW50aWNhdGVk\""))
                    respond(
                        content =
                            """
                            {
                              "resource_response": {
                                "status": "success",
                                "code": 0,
                                "data": {
                                  "id": "84210987654321",
                                  "username": "nagi_sketchbook",
                                  "full_name": "Nagi Inoue",
                                  "image_xlarge_url": "https://i.pinimg.com/280x280_RS/ab/cd/ef/avatar.jpg"
                                }
                              },
                              "client_context": {
                                "app_version": "f91c2a0",
                                "is_authenticated": true
                              }
                            }
                            """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }

            val handler =
                PinterestWebCookieLoginHandler(
                    context =
                        LoginContext(
                            host = PINTEREST_HOST,
                            methodType = LoginMethodType.WebCookie,
                            onSuccess = { succeeded = true },
                        ),
                    accountSaver =
                        PinterestAccountSaver { account, credential ->
                            savedAccounts += account to credential
                        },
                    engine = engine,
                )

            val authenticatedSnapshot =
                LoginCookieSnapshot(
                    values =
                        listOf(
                            LoginCookieValue(
                                sourceUrl = "https://www.pinterest.com/",
                                name = "_auth",
                                value = "1",
                                attributes = LoginCookieAttributes(domain = ".pinterest.com", path = "/"),
                            ),
                            LoginCookieValue(
                                sourceUrl = "https://www.pinterest.com/",
                                name = "_pinterest_sess",
                                value = "\"TWc9PSZhdXRoZW50aWNhdGVk\"",
                                attributes = LoginCookieAttributes(domain = ".pinterest.com", path = "/", httpOnly = true),
                            ),
                            LoginCookieValue(
                                sourceUrl = "https://www.pinterest.com/",
                                name = "csrftoken",
                                value = "csrf_live_token",
                                attributes = LoginCookieAttributes(domain = ".pinterest.com", path = "/"),
                            ),
                        ),
                    userAgent = "FlareMobileWebView/2.0",
                )

            assertTrue(handler.checkCookies(authenticatedSnapshot))
            assertTrue(succeeded)
            assertEquals(1, savedAccounts.size)
            val (account, credential) = savedAccounts.single()
            assertEquals(MicroBlogKey("84210987654321", PINTEREST_HOST), account.accountKey)
            assertEquals(PINTEREST_PLATFORM_ID, account.platformId)
            assertEquals("csrf_live_token", credential.csrfToken)
            assertEquals("nagi_sketchbook", credential.username)
            assertEquals("f91c2a0", credential.appVersion)
            assertEquals("FlareMobileWebView/2.0", credential.userAgent)
            assertEquals("PinterestCredential(redacted)", credential.toString())
        }

    @Test
    fun fallsBackToSsrInitialPropsWhenUserSettingsShapeDriftsAndGuardsReloginMismatch() =
        runTest {
            val savedAccounts = mutableListOf<UiAccount>()
            val engine =
                MockEngine { request ->
                    when (request.url.encodedPath) {
                        "/resource/UserSettingsResource/get/" -> {
                            respond(
                                content = """{"resource_response":{"status":"success","data":{}}}""",
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                            )
                        }

                        "/" -> {
                            assertNull(request.headers["X-Requested-With"])
                            respond(
                                content =
                                    """
                                    <!DOCTYPE html>
                                    <html><head>
                                    <script id="__PWS_INITIAL_PROPS__" type="application/json">
                                    {"initialReduxState":{"viewer":{"id":"777888999","username":"teresa_art","full_name":"Teresa Ikeda"}},"context":{"app_version":"ssr-2026"}}
                                    </script>
                                    </head><body></body></html>
                                    """.trimIndent(),
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, ContentType.Text.Html.toString()),
                            )
                        }

                        "/resource/UserResource/get/" -> {
                            respond(
                                content =
                                    """
                                    {
                                      "resource_response": {
                                        "status": "success",
                                        "data": {
                                          "id": "777888999",
                                          "username": "teresa_art",
                                          "full_name": "Teresa Ikeda",
                                          "image_xlarge_url": "https://i.pinimg.com/280x280_RS/te/re/sa/avatar.jpg"
                                        }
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

            val mismatchHandler =
                PinterestCookieImportLoginHandler(
                    context =
                        LoginContext(
                            host = PINTEREST_HOST,
                            methodType = LoginMethodType.CredentialImport,
                            onSuccess = {},
                            reloginTarget = ReloginTarget(MicroBlogKey("111111111", PINTEREST_HOST), PINTEREST_PLATFORM_ID),
                        ),
                    accountSaver = PinterestAccountSaver { account, _ -> savedAccounts += account },
                    engine = engine,
                )
            mismatchHandler.updateField("_pinterest_sess", "sess_value_abc")
            mismatchHandler.updateField("csrftoken", "csrf_value_abc")
            mismatchHandler.perform("login")
            assertTrue(savedAccounts.isEmpty())
            assertEquals("Sign in to the same Pinterest account to reconnect it.", mismatchHandler.state.value.error)

            var importSuccess = false
            val validHandler =
                PinterestCookieImportLoginHandler(
                    context =
                        LoginContext(
                            host = PINTEREST_HOST,
                            methodType = LoginMethodType.CredentialImport,
                            onSuccess = { importSuccess = true },
                        ),
                    accountSaver = PinterestAccountSaver { account, _ -> savedAccounts += account },
                    engine = engine,
                )
            validHandler.updateField("_pinterest_sess", "sess_value_abc")
            validHandler.updateField("csrftoken", "csrf_value_abc")
            validHandler.perform("login")
            assertTrue(importSuccess)
            assertEquals(MicroBlogKey("777888999", PINTEREST_HOST), savedAccounts.single().accountKey)
        }

    @Test
    fun setCookieSlidingRotationUpdatesCsrfAnd403RetriesOnceWhile401ThrowsLoginExpired() =
        runTest {
            val accountKey = MicroBlogKey("84210987654321", PINTEREST_HOST)
            val initial =
                requireNotNull(
                    extractPinterestCredentialFromHeader(
                        rawCookieHeader = "_auth=1; _pinterest_sess=\"sess_v1\"; csrftoken=csrf_v1",
                        nowEpochMillis = 1_700_000_000_000L,
                    ),
                )
            val credentialState = MutableStateFlow(initial)
            val seenCsrfHeaders = mutableListOf<String?>()
            var callStep = 0

            val engine =
                MockEngine { request ->
                    callStep++
                    when (callStep) {
                        // 1st call: HomeFeed succeeds and rotates csrftoken -> csrf_v2 & _pinterest_sess -> sess_v2
                        1 -> {
                            seenCsrfHeaders += request.headers["X-CSRFToken"]
                            respond(
                                content = """{"resource_response":{"status":"success","bookmark":"-end-","data":[]}}""",
                                status = HttpStatusCode.OK,
                                headers =
                                    headersOf(
                                        HttpHeaders.ContentType to listOf(ContentType.Application.Json.toString()),
                                        HttpHeaders.SetCookie to
                                            listOf(
                                                "csrftoken=csrf_v2; Domain=.pinterest.com; Path=/; Secure",
                                                "_pinterest_sess=\"sess_v2\"; Domain=.pinterest.com; Path=/; Secure; HttpOnly",
                                            ),
                                    ),
                            )
                        }

                        // 2nd call: HomeFeed gets 403 (stale csrf_v2) -> triggers single GET / refresh
                        2 -> {
                            seenCsrfHeaders += request.headers["X-CSRFToken"]
                            assertTrue(request.headers[HttpHeaders.Cookie].orEmpty().contains("sess_v2"))
                            respond(
                                content = """{"resource_response":{"status":"failure"}}""",
                                status = HttpStatusCode.Forbidden,
                            )
                        }

                        // 3rd call: Homepage CSRF refresh issues csrf_v3 while keeping _auth=1
                        3 -> {
                            assertEquals("/", request.url.encodedPath)
                            respond(
                                content = "<html></html>",
                                status = HttpStatusCode.OK,
                                headers =
                                    headersOf(
                                        HttpHeaders.SetCookie,
                                        "csrftoken=csrf_v3; Domain=.pinterest.com; Path=/; Secure",
                                    ),
                            )
                        }

                        // 4th call: Transparent retry of 2nd call succeeds with csrf_v3
                        4 -> {
                            seenCsrfHeaders += request.headers["X-CSRFToken"]
                            respond(
                                content = """{"resource_response":{"status":"success","bookmark":"-end-","data":[]}}""",
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                            )
                        }

                        // 5th call: Server returns 401 -> must throw LoginExpiredException
                        5 -> {
                            seenCsrfHeaders += request.headers["X-CSRFToken"]
                            respond(
                                content = """{"resource_response":{"status":"failure"}}""",
                                status = HttpStatusCode.Unauthorized,
                            )
                        }

                        // 6th call: Server revokes session via Set-Cookie _auth=0 -> must throw LoginExpiredException
                        6 -> {
                            respond(
                                content = """{"resource_response":{"status":"success","data":[]}}""",
                                status = HttpStatusCode.OK,
                                headers =
                                    headersOf(
                                        HttpHeaders.SetCookie,
                                        "_auth=0; Domain=.pinterest.com; Path=/; Secure",
                                    ),
                            )
                        }

                        else -> {
                            error("Unexpected step $callStep")
                        }
                    }
                }

            val service =
                PinterestService(
                    credentialFlow = credentialState,
                    accountKey = accountKey,
                    onCredentialRefreshed = { previous, refreshed ->
                        credentialState.compareAndSet(previous, refreshed)
                    },
                    now = { 1_700_000_005_000L },
                    engine = engine,
                )

            service.getHomeFeed(null)
            assertEquals("csrf_v2", credentialState.value.csrfToken)

            service.getHomeFeed(null)
            assertEquals("csrf_v3", credentialState.value.csrfToken)
            assertEquals<List<String?>>(listOf("csrf_v1", "csrf_v2", "csrf_v3"), seenCsrfHeaders)

            val expired401 =
                assertFailsWith<LoginExpiredException> {
                    service.getHomeFeed(null)
                }
            assertEquals(accountKey, expired401.accountKey)
            assertEquals(PINTEREST_PLATFORM_ID, expired401.platformId)

            val expiredAuthZero =
                assertFailsWith<LoginExpiredException> {
                    service.getHomeFeed(null)
                }
            assertEquals(accountKey, expiredAuthZero.accountKey)
        }

    @Test
    fun enforcesHostIsolationAgainstPinimgAndRespects429RetryAfterCircuitBreaker() =
        runTest {
            val credential =
                requireNotNull(
                    extractPinterestCredentialFromHeader(
                        rawCookieHeader = "_auth=1; _pinterest_sess=\"secret_sess\"; csrftoken=secret_csrf",
                    ),
                )
            val jar = PinterestCookieJar.fromCredential(credential)
            assertNull(jar.cookieHeaderFor(Url("https://i.pinimg.com/originals/12/34/56.jpg")))
            assertNull(jar.cookieHeaderFor(Url("https://v1.pinimg.com/videos/mc/720p/12/34.mp4")))
            assertNull(jar.cookieHeaderFor(Url("http://www.pinterest.com/")))

            val guardedClient =
                HttpClient(MockEngine { error("Must reject before reaching engine") }) {
                    install(PinterestHeaderPlugin) { credentials = flowOf(credential) }
                }
            try {
                assertFailsWith<IllegalArgumentException> {
                    guardedClient.get("https://i.pinimg.com/originals/12/34/56.jpg")
                    Unit
                }
            } finally {
                guardedClient.close()
            }

            var currentTimeMillis = 1_000_000L
            var networkHits = 0
            val breaker = PinterestCircuitBreaker(now = { currentTimeMillis })
            val rateLimitedService =
                PinterestService(
                    credentialFlow = flowOf(credential),
                    accountKey = MicroBlogKey("12345", PINTEREST_HOST),
                    circuitBreaker = breaker,
                    now = { currentTimeMillis },
                    engine =
                        MockEngine {
                            networkHits++
                            if (networkHits == 1) {
                                respond(
                                    content = "Too Many Requests",
                                    status = HttpStatusCode.TooManyRequests,
                                    headers = headersOf(HttpHeaders.RetryAfter, "90"),
                                )
                            } else {
                                respond(
                                    content = """{"resource_response":{"status":"success","bookmark":"-end-","data":[]}}""",
                                    status = HttpStatusCode.OK,
                                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                                )
                            }
                        },
                )

            val firstRateLimit =
                assertFailsWith<PinterestRateLimitedException> {
                    rateLimitedService.getHomeFeed(null)
                }
            assertEquals(90L, firstRateLimit.retryAfterSeconds)
            assertEquals(1, networkHits)

            // Still inside cooldown window -> blocked locally without hitting network
            currentTimeMillis += 30_000L
            assertFailsWith<PinterestRateLimitedException> {
                rateLimitedService.getHomeFeed(null)
            }
            assertEquals(1, networkHits)

            // Advance past 90s cooldown -> recovers cleanly
            currentTimeMillis += 61_000L
            val recoveredPage = rateLimitedService.getHomeFeed(null)
            assertTrue(recoveredPage.items.isEmpty())
            assertEquals(2, networkHits)

            // Detector normalizes regional domains & pin.it to www.pinterest.com
            assertEquals(PINTEREST_HOST, PinterestLoginProvider.detector.detect("jp.pinterest.com")?.host)
            assertEquals(PINTEREST_HOST, PinterestLoginProvider.detector.detect("pinterest.com")?.host)
            assertEquals(PINTEREST_HOST, PinterestLoginProvider.detector.detect("pin.it")?.host)
            assertNull(PinterestLoginProvider.detector.detect("example.com"))
        }
}
