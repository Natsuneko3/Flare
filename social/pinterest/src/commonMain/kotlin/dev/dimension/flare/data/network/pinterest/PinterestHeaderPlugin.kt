package dev.dimension.flare.data.network.pinterest

import dev.dimension.flare.data.platform.PINTEREST_HOST
import dev.dimension.flare.data.platform.PinterestCredential
import dev.dimension.flare.data.platform.validPinterestCookieValue
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.URLProtocol
import io.ktor.http.buildUrl
import io.ktor.http.encodedPath
import io.ktor.util.AttributeKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlin.time.Clock

internal val pinterestRequestCredentialAttr = AttributeKey<PinterestCredential>("PinterestRequestCredential")
internal val pinterestSourceUrlAttr = AttributeKey<String>("PinterestSourceUrl")
internal val pinterestPwsHandlerAttr = AttributeKey<String>("PinterestPwsHandler")
internal val pinterestHtmlDocumentAttr = AttributeKey<Boolean>("PinterestHtmlDocument")

internal const val DEFAULT_PINTEREST_USER_AGENT: String =
    "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Safari/537.36"

internal class PinterestHeaderConfig {
    lateinit var credentials: Flow<PinterestCredential>
    var now: () -> Long = { Clock.System.now().toEpochMilliseconds() }
}

internal val PinterestHeaderPlugin =
    createClientPlugin("PinterestHeaders", ::PinterestHeaderConfig) {
        val credentials = pluginConfig.credentials
        val now = pluginConfig.now

        onRequest { request, _ ->
            require(
                request.url.protocol == URLProtocol.HTTPS &&
                    request.url.host.equals(PINTEREST_HOST, ignoreCase = true) &&
                    (request.url.port == URLProtocol.HTTPS.defaultPort || request.url.port == 0),
            ) {
                "Pinterest session headers are restricted to https://$PINTEREST_HOST:443"
            }

            val credential = credentials.first()
            require(validPinterestCookieValue(credential.csrfToken)) { "Invalid Pinterest CSRF token" }

            val targetUrl =
                buildUrl {
                    protocol = URLProtocol.HTTPS
                    host = PINTEREST_HOST
                    encodedPath = request.url.encodedPath.ifEmpty { "/" }
                }
            val jar = PinterestCookieJar.fromCredential(credential)
            val cookieHeader = jar.cookieHeaderFor(targetUrl, now())
            require(!cookieHeader.isNullOrBlank()) { "Missing Pinterest session cookies" }

            request.attributes.put(pinterestRequestCredentialAttr, credential)
            val isHtmlDocument = request.attributes.getOrNull(pinterestHtmlDocumentAttr) == true
            val sourceUrl = request.attributes.getOrNull(pinterestSourceUrlAttr) ?: "/"
            val pwsHandler = request.attributes.getOrNull(pinterestPwsHandlerAttr) ?: "www/index.js"

            request.headers.apply {
                remove(HttpHeaders.Cookie)
                append(HttpHeaders.Cookie, cookieHeader)
                remove(HttpHeaders.UserAgent)
                append(
                    HttpHeaders.UserAgent,
                    credential.userAgent?.takeIf { it.isNotBlank() && it.none { ch -> ch.code < 32 } }
                        ?: DEFAULT_PINTEREST_USER_AGENT,
                )
                if (!contains(HttpHeaders.Referrer)) {
                    append(HttpHeaders.Referrer, "https://$PINTEREST_HOST/")
                }
                if (!contains(HttpHeaders.AcceptLanguage)) {
                    append(HttpHeaders.AcceptLanguage, "en-US,en;q=0.9")
                }

                if (isHtmlDocument) {
                    if (!contains(HttpHeaders.Accept)) {
                        append(HttpHeaders.Accept, "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    }
                } else {
                    remove("X-CSRFToken")
                    append("X-CSRFToken", credential.csrfToken)
                    append("X-Requested-With", "XMLHttpRequest")
                    append("X-Pinterest-AppState", "active")
                    append("X-Pinterest-Source-Url", sourceUrl)
                    append("X-Pinterest-PWS-Handler", pwsHandler)
                    credential.appVersion
                        ?.takeIf { it.isNotBlank() && it.none { ch -> ch.code < 32 } }
                        ?.let { version -> append("X-APP-VERSION", version) }
                    if (!contains(HttpHeaders.Accept)) {
                        append(HttpHeaders.Accept, "application/json, text/javascript, */*, q=0.01")
                    }
                    if (request.method != HttpMethod.Get && request.method != HttpMethod.Head) {
                        append(HttpHeaders.Origin, "https://$PINTEREST_HOST")
                    }
                }
            }
        }
    }
