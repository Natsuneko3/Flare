package dev.dimension.flare.data.network.pinterest

import dev.dimension.flare.data.platform.PINTEREST_APEX_HOST
import dev.dimension.flare.data.platform.PINTEREST_HOST
import dev.dimension.flare.data.platform.PinterestCredential
import dev.dimension.flare.data.platform.PinterestStoredCookie
import dev.dimension.flare.data.platform.cleanPinterestToken
import dev.dimension.flare.data.platform.extractPinterestCredentialFromHeader
import dev.dimension.flare.data.platform.validPinterestCookieName
import dev.dimension.flare.data.platform.validPinterestCookieValue
import dev.dimension.flare.ui.presenter.login.LoginCookieProbe
import dev.dimension.flare.ui.presenter.login.LoginCookieSnapshot
import dev.dimension.flare.ui.presenter.login.LoginCookieValue
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.encodedPath
import kotlin.time.Clock

internal val PINTEREST_COOKIE_PROBES: List<LoginCookieProbe> =
    listOf(
        LoginCookieProbe(url = "https://$PINTEREST_HOST/", captureAll = true),
        LoginCookieProbe(url = "https://$PINTEREST_APEX_HOST/", captureAll = true),
    )

internal val pinterestRootUrl: Url = Url("https://$PINTEREST_HOST/")

internal fun isTrustedPinterestCookieDomain(domain: String): Boolean {
    val normalized = domain.trim().trimStart('.').lowercase()
    return normalized == PINTEREST_APEX_HOST || normalized.endsWith(".$PINTEREST_APEX_HOST")
}

internal fun isPinterestWebHost(host: String): Boolean {
    val normalized = host.trim().trimEnd('.').lowercase()
    return normalized == PINTEREST_APEX_HOST || normalized.endsWith(".$PINTEREST_APEX_HOST")
}

/**
 * Pinterest sets anonymous `_pinterest_sess` and `csrftoken` cookies on `/login/` with `_auth=0`.
 * Require `_auth == "1"` together with non-blank `_pinterest_sess` and `csrftoken`.
 */
internal fun hasValidPinterestLoginCookies(cookies: Map<String, String>): Boolean {
    val auth = cookies["_auth"]?.let(::cleanPinterestToken)
    val rawSession = cookies["_pinterest_sess"] ?: return false
    val rawCsrf = cookies["csrftoken"] ?: return false
    val session = cleanPinterestToken(rawSession)
    val csrf = cleanPinterestToken(rawCsrf)
    return auth == "1" &&
        session.isNotEmpty() &&
        csrf.isNotEmpty() &&
        validPinterestCookieValue(rawSession) &&
        validPinterestCookieValue(csrf)
}

internal data class PinterestCookieRotationResult(
    val credential: PinterestCredential,
    val changed: Boolean,
    val authRevoked: Boolean,
)

internal class PinterestCookieJar(
    cookies: List<PinterestStoredCookie> = emptyList(),
) {
    private val entries = mutableListOf<PinterestStoredCookie>()

    init {
        cookies.forEach { cookie ->
            val normalizedDomain =
                cookie.domain
                    .trim()
                    .trimStart('.')
                    .lowercase()
            val normalizedName = cookie.name.trim()
            if (
                validPinterestCookieName(normalizedName) &&
                validPinterestCookieValue(cookie.value) &&
                isTrustedPinterestCookieDomain(normalizedDomain)
            ) {
                upsertExact(
                    cookie.copy(
                        name = normalizedName,
                        domain = normalizedDomain,
                        path = normalizeCookiePath(cookie.path),
                    ),
                )
            }
        }
    }

    fun cookieMapFor(
        url: Url,
        nowEpochMillis: Long = Clock.System.now().toEpochMilliseconds(),
    ): Map<String, String> {
        if (url.protocol != URLProtocol.HTTPS || !isTrustedPinterestCookieDomain(url.host)) {
            return emptyMap()
        }
        val matched = matchingCookies(url, nowEpochMillis)
        if (matched.isEmpty()) return emptyMap()
        val result = linkedMapOf<String, String>()
        for (cookie in matched) {
            if (!result.containsKey(cookie.name)) {
                result[cookie.name] = cookie.value
            }
        }
        return result
    }

    fun cookieHeaderFor(
        url: Url,
        nowEpochMillis: Long = Clock.System.now().toEpochMilliseconds(),
    ): String? {
        val map = cookieMapFor(url, nowEpochMillis)
        if (map.isEmpty()) return null
        return map.entries.joinToString("; ") { (name, value) -> "$name=$value" }
    }

    fun toStoredCookies(nowEpochMillis: Long = Clock.System.now().toEpochMilliseconds()): List<PinterestStoredCookie> =
        entries.filter { cookie ->
            cookie.expiresAtEpochMillis == null || cookie.expiresAtEpochMillis > nowEpochMillis
        }

    fun applySetCookies(
        requestUrl: Url,
        setCookieHeaders: List<String>,
        nowEpochMillis: Long = Clock.System.now().toEpochMilliseconds(),
    ): Pair<Boolean, Boolean> {
        if (setCookieHeaders.isEmpty()) return false to false
        if (requestUrl.protocol != URLProtocol.HTTPS || !isTrustedPinterestCookieDomain(requestUrl.host)) {
            return false to false
        }

        var changed = false
        var authRevoked = false
        for (rawHeader in setCookieHeaders) {
            val parsed = parseSetCookieHeader(rawHeader, requestUrl, nowEpochMillis) ?: continue
            val name = parsed.cookie.name
            val cleanedValue = cleanPinterestToken(parsed.cookie.value)
            if (parsed.expired || cleanedValue.isEmpty()) {
                changed = entries.removeAll { it.hasSameKeyAs(parsed.cookie) } || changed
                if (name == "_pinterest_sess" || name == "_auth") {
                    authRevoked = true
                }
            } else {
                if (name == "_auth" && cleanedValue != "1") {
                    authRevoked = true
                }
                changed = upsertExact(parsed.cookie) || changed
            }
        }

        if (authRevoked) {
            val currentMap = cookieMapFor(pinterestRootUrl, nowEpochMillis)
            if (hasValidPinterestLoginCookies(currentMap)) {
                authRevoked = false
            }
        }
        return changed to authRevoked
    }

    fun toCredentialOrNull(
        base: PinterestCredential? = null,
        userAgent: String? = base?.userAgent,
        appVersion: String? = base?.appVersion,
        username: String? = base?.username,
        nowEpochMillis: Long = Clock.System.now().toEpochMilliseconds(),
    ): PinterestCredential? {
        val activeCookies = cookieMapFor(pinterestRootUrl, nowEpochMillis)
        if (!hasValidPinterestLoginCookies(activeCookies)) return null
        val csrf = cleanPinterestToken(activeCookies.getValue("csrftoken"))
        if (csrf.isEmpty() || !validPinterestCookieValue(csrf)) return null
        return PinterestCredential(
            cookies = toStoredCookies(nowEpochMillis),
            csrfToken = csrf,
            userAgent = userAgent?.trim()?.takeIf(String::isNotEmpty),
            appVersion = appVersion?.trim()?.takeIf(String::isNotEmpty),
            username = username?.trim()?.takeIf(String::isNotEmpty),
            lastRefreshEpochMillis = nowEpochMillis,
        )
    }

    private fun matchingCookies(
        url: Url,
        nowEpochMillis: Long,
    ): List<PinterestStoredCookie> {
        val host = url.host.lowercase()
        val path = url.encodedPath.ifEmpty { "/" }
        val isHttps = url.protocol == URLProtocol.HTTPS
        return entries
            .filter { cookie ->
                (cookie.expiresAtEpochMillis == null || cookie.expiresAtEpochMillis > nowEpochMillis) &&
                    (!cookie.secure || isHttps) &&
                    domainMatches(host, cookie.domain, cookie.hostOnly) &&
                    pathMatches(path, cookie.path)
            }.sortedWith(
                compareByDescending<PinterestStoredCookie> { it.path.length }
                    .thenByDescending { it.hostOnly }
                    .thenByDescending { it.domain.length },
            )
    }

    private fun upsertExact(cookie: PinterestStoredCookie): Boolean {
        val index = entries.indexOfFirst { it.hasSameKeyAs(cookie) }
        return if (index >= 0) {
            val previous = entries[index]
            entries[index] = cookie
            previous != cookie
        } else {
            entries += cookie
            true
        }
    }

    companion object {
        fun fromCredential(credential: PinterestCredential): PinterestCookieJar = PinterestCookieJar(credential.cookies)

        fun fromLoginSnapshot(
            snapshot: LoginCookieSnapshot,
            nowEpochMillis: Long = Clock.System.now().toEpochMilliseconds(),
        ): PinterestCookieJar {
            if (snapshot.values.isEmpty()) {
                val parsed =
                    extractPinterestCredentialFromHeader(
                        rawCookieHeader = snapshot.rawHeader.orEmpty(),
                        userAgent = snapshot.userAgent,
                        allowMissingAuthFlag = false,
                        nowEpochMillis = nowEpochMillis,
                    )
                return PinterestCookieJar(parsed?.cookies.orEmpty())
            }
            val stored =
                deduplicateAttributeLessValues(snapshot.values)
                    .mapNotNull { it.toStoredCookieOrNull(nowEpochMillis) }
            return PinterestCookieJar(stored)
        }
    }
}

internal fun PinterestCredential.rotatedWithSetCookies(
    requestUrl: Url,
    setCookieHeaders: List<String>,
    nowEpochMillis: Long = Clock.System.now().toEpochMilliseconds(),
): PinterestCookieRotationResult {
    if (setCookieHeaders.isEmpty()) {
        return PinterestCookieRotationResult(credential = this, changed = false, authRevoked = false)
    }
    val jar = PinterestCookieJar.fromCredential(this)
    val (changed, authRevoked) = jar.applySetCookies(requestUrl, setCookieHeaders, nowEpochMillis)
    if (authRevoked) {
        return PinterestCookieRotationResult(credential = this, changed = changed, authRevoked = true)
    }
    if (!changed) {
        return PinterestCookieRotationResult(credential = this, changed = false, authRevoked = false)
    }
    val updated =
        jar.toCredentialOrNull(
            base = this,
            nowEpochMillis = nowEpochMillis,
        )
    return if (updated == null) {
        PinterestCookieRotationResult(credential = this, changed = true, authRevoked = true)
    } else {
        PinterestCookieRotationResult(
            credential = updated,
            changed = updated != this,
            authRevoked = false,
        )
    }
}

private fun PinterestStoredCookie.hasSameKeyAs(other: PinterestStoredCookie): Boolean =
    name == other.name && domain == other.domain && path == other.path && hostOnly == other.hostOnly

private fun deduplicateAttributeLessValues(values: List<LoginCookieValue>): List<LoginCookieValue> {
    val lastAttrLessIndexByKey = HashMap<Pair<String, String>, Int>()
    values.forEachIndexed { index, item ->
        if (item.attributes == null) {
            lastAttrLessIndexByKey[item.sourceUrl to item.name.trim()] = index
        }
    }
    return values.filterIndexed { index, item ->
        item.attributes != null || lastAttrLessIndexByKey[item.sourceUrl to item.name.trim()] == index
    }
}

private fun LoginCookieValue.toStoredCookieOrNull(nowEpochMillis: Long): PinterestStoredCookie? {
    val cleanName = name.trim()
    val cleanVal = value.trim()
    if (!validPinterestCookieName(cleanName) || !validPinterestCookieValue(cleanVal)) return null
    val attrs = attributes
    val expiresAt = attrs?.expiresAt
    if (expiresAt != null && expiresAt <= nowEpochMillis) return null

    val rawAttrDomain = attrs?.domain?.trim()?.takeIf(String::isNotEmpty)
    val domain: String
    val hostOnly: Boolean
    if (rawAttrDomain != null) {
        val normalized = rawAttrDomain.trimStart('.').lowercase()
        if (!isTrustedPinterestCookieDomain(normalized)) return null
        domain = normalized
        hostOnly = attrs.hostOnly ?: (!rawAttrDomain.startsWith('.') && normalized != PINTEREST_APEX_HOST)
    } else {
        val sourceHost =
            runCatching { Url(sourceUrl) }
                .getOrNull()
                ?.takeIf {
                    it.protocol == URLProtocol.HTTPS &&
                        (it.port == URLProtocol.HTTPS.defaultPort || it.port == 0) &&
                        it.user == null &&
                        it.password == null
                }?.host
                ?.lowercase()
                ?: return null
        if (!isTrustedPinterestCookieDomain(sourceHost)) return null
        domain = PINTEREST_APEX_HOST
        hostOnly = false
    }

    return PinterestStoredCookie(
        name = cleanName,
        value = cleanVal,
        domain = domain,
        hostOnly = hostOnly,
        path = normalizeCookiePath(attrs?.path),
        expiresAtEpochMillis = expiresAt,
        secure = attrs?.secure ?: true,
        httpOnly = attrs?.httpOnly ?: (cleanName == "_pinterest_sess"),
    )
}

private data class ParsedSetCookie(
    val cookie: PinterestStoredCookie,
    val expired: Boolean,
)

private fun parseSetCookieHeader(
    rawHeader: String,
    requestUrl: Url,
    nowEpochMillis: Long,
): ParsedSetCookie? {
    val parts = rawHeader.split(';')
    val first = parts.firstOrNull() ?: return null
    val eqIndex = first.indexOf('=')
    if (eqIndex <= 0) return null
    val name = first.substring(0, eqIndex).trim()
    val value = first.substring(eqIndex + 1).trim()
    if (!validPinterestCookieName(name)) return null
    if (value.isNotEmpty() && !validPinterestCookieValue(value)) return null

    val requestHost = requestUrl.host.lowercase()
    var domainAttr: String? = null
    var pathAttr: String? = null
    var maxAgeSeconds: Long? = null
    var expiresEpochSeconds: Long? = null
    var secure = true
    var httpOnly = false

    for (rawAttr in parts.drop(1)) {
        val trimmed = rawAttr.trim()
        if (trimmed.isEmpty()) continue
        val attrEq = trimmed.indexOf('=')
        val attrName = (if (attrEq >= 0) trimmed.substring(0, attrEq) else trimmed).trim().lowercase()
        val attrVal = if (attrEq >= 0) trimmed.substring(attrEq + 1).trim() else ""
        when (attrName) {
            "domain" -> if (attrVal.isNotEmpty()) domainAttr = attrVal
            "path" -> if (attrVal.isNotEmpty()) pathAttr = attrVal
            "max-age" -> maxAgeSeconds = attrVal.toLongOrNull()
            "expires" -> expiresEpochSeconds = parseCookieExpiresEpochSeconds(attrVal)
            "secure" -> secure = true
            "httponly" -> httpOnly = true
        }
    }

    val domain: String
    val hostOnly: Boolean
    if (domainAttr != null) {
        val normalized = domainAttr.trimStart('.').lowercase()
        if (!isTrustedPinterestCookieDomain(normalized)) return null
        if (!domainMatches(requestHost, normalized, hostOnly = false)) return null
        domain = normalized
        hostOnly = false
    } else {
        if (!isTrustedPinterestCookieDomain(requestHost)) return null
        domain = requestHost
        hostOnly = true
    }

    val normalizedPath = normalizeCookiePath(pathAttr ?: defaultCookiePath(requestUrl.encodedPath))
    val expiresAtEpochMillis: Long? =
        when {
            maxAgeSeconds != null -> {
                if (maxAgeSeconds <= 0L) {
                    return ParsedSetCookie(
                        cookie =
                            PinterestStoredCookie(
                                name = name,
                                value = value,
                                domain = domain,
                                hostOnly = hostOnly,
                                path = normalizedPath,
                                secure = secure,
                                httpOnly = httpOnly,
                            ),
                        expired = true,
                    )
                }
                val maxAllowedSeconds = (Long.MAX_VALUE - nowEpochMillis) / 1_000L
                if (maxAgeSeconds >= maxAllowedSeconds) Long.MAX_VALUE else nowEpochMillis + maxAgeSeconds * 1_000L
            }

            expiresEpochSeconds != null -> {
                val millis =
                    when {
                        expiresEpochSeconds >= Long.MAX_VALUE / 1_000L -> Long.MAX_VALUE
                        expiresEpochSeconds <= Long.MIN_VALUE / 1_000L -> Long.MIN_VALUE
                        else -> expiresEpochSeconds * 1_000L
                    }
                if (millis <= nowEpochMillis) {
                    return ParsedSetCookie(
                        cookie =
                            PinterestStoredCookie(
                                name = name,
                                value = value,
                                domain = domain,
                                hostOnly = hostOnly,
                                path = normalizedPath,
                                secure = secure,
                                httpOnly = httpOnly,
                            ),
                        expired = true,
                    )
                }
                millis
            }

            else -> {
                null
            }
        }

    return ParsedSetCookie(
        cookie =
            PinterestStoredCookie(
                name = name,
                value = value,
                domain = domain,
                hostOnly = hostOnly,
                path = normalizedPath,
                expiresAtEpochMillis = expiresAtEpochMillis,
                secure = secure,
                httpOnly = httpOnly,
            ),
        expired = value.isEmpty(),
    )
}

private fun domainMatches(
    requestHost: String,
    cookieDomain: String,
    hostOnly: Boolean,
): Boolean =
    if (hostOnly) {
        requestHost == cookieDomain
    } else {
        requestHost == cookieDomain || requestHost.endsWith(".$cookieDomain")
    }

private fun pathMatches(
    requestPath: String,
    cookiePath: String,
): Boolean {
    if (requestPath == cookiePath) return true
    if (!requestPath.startsWith(cookiePath)) return false
    return cookiePath.endsWith('/') || requestPath.getOrNull(cookiePath.length) == '/'
}

private fun normalizeCookiePath(path: String?): String {
    val trimmed = path?.trim().orEmpty()
    return if (trimmed.startsWith('/')) trimmed else "/"
}

private fun defaultCookiePath(requestPath: String): String {
    if (requestPath.isEmpty() || !requestPath.startsWith('/')) return "/"
    val lastSlash = requestPath.lastIndexOf('/')
    return if (lastSlash <= 0) "/" else requestPath.substring(0, lastSlash)
}

private val cookieExpiresRegex =
    Regex("""(?i)(?:[a-z]{3},\s*)?(\d{1,2})[-\s]([a-z]{3})[-\s](\d{2,4})\s+(\d{1,2}):(\d{2}):(\d{2})\s*(?:gmt|utc)?""")

private fun parseCookieExpiresEpochSeconds(value: String): Long? {
    val match = cookieExpiresRegex.find(value.trim()) ?: return null
    val day = match.groupValues[1].toIntOrNull() ?: return null
    val month =
        when (match.groupValues[2].lowercase()) {
            "jan" -> 1
            "feb" -> 2
            "mar" -> 3
            "apr" -> 4
            "may" -> 5
            "jun" -> 6
            "jul" -> 7
            "aug" -> 8
            "sep" -> 9
            "oct" -> 10
            "nov" -> 11
            "dec" -> 12
            else -> null
        } ?: return null
    val year =
        match.groupValues[3]
            .toIntOrNull()
            ?.let { rawYear ->
                when (rawYear) {
                    in 0..69 -> 2000 + rawYear
                    in 70..99 -> 1900 + rawYear
                    else -> rawYear
                }
            } ?: return null
    val hour = match.groupValues[4].toIntOrNull() ?: return null
    val minute = match.groupValues[5].toIntOrNull() ?: return null
    val second = match.groupValues[6].toIntOrNull() ?: return null
    if (day !in 1..31 || hour !in 0..23 || minute !in 0..59 || second !in 0..59) return null

    val adjustedYear = year - if (month <= 2) 1 else 0
    val era = adjustedYear / 400
    val yearOfEra = adjustedYear - era * 400
    val monthPrime = month + if (month > 2) -3 else 9
    val dayOfYear = (153 * monthPrime + 2) / 5 + day - 1
    val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
    val days = era * 146_097L + dayOfEra - 719_468L
    return days * 86_400L + hour * 3_600L + minute * 60L + second
}
