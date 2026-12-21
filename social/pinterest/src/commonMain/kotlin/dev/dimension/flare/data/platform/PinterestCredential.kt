package dev.dimension.flare.data.platform

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.native.HiddenFromObjC
import kotlin.time.Clock

@HiddenFromObjC
public const val PINTEREST_PLATFORM_ID: String = "Pinterest"

@HiddenFromObjC
public const val PINTEREST_HOST: String = "www.pinterest.com"

@HiddenFromObjC
public const val PINTEREST_APEX_HOST: String = "pinterest.com"

@HiddenFromObjC
public const val PINTEREST_SHORT_LINK_HOST: String = "pin.it"

@Immutable
@Serializable
public data class PinterestStoredCookie(
    val name: String,
    val value: String,
    val domain: String = PINTEREST_APEX_HOST,
    val hostOnly: Boolean = false,
    val path: String = "/",
    val expiresAtEpochMillis: Long? = null,
    val secure: Boolean = true,
    val httpOnly: Boolean = false,
) {
    override fun toString(): String = "PinterestStoredCookie(name=$name, domain=$domain, redacted)"
}

@Immutable
@Serializable
@SerialName("PinterestCredential")
public data class PinterestCredential(
    val cookies: List<PinterestStoredCookie>,
    val csrfToken: String,
    val userAgent: String? = null,
    val appVersion: String? = null,
    val username: String? = null,
    val lastRefreshEpochMillis: Long? = null,
) {
    override fun toString(): String = "PinterestCredential(redacted)"
}

internal fun validPinterestCookieName(raw: String): Boolean =
    raw.length in 1..128 &&
        raw.all { ch ->
            ch.code in 33..126 && ch !in "()<>@,;:\\\"/[]?={}"
        }

internal fun validPinterestCookieValue(raw: String): Boolean =
    raw.length in 1..8192 &&
        raw.none { ch ->
            ch.code < 32 || ch.code == 127 || ch == ';'
        }

internal fun cleanPinterestToken(raw: String): String = raw.trim().removeSurrounding("\"").trim()

internal fun extractPinterestCredentialFromHeader(
    rawCookieHeader: String,
    userAgent: String? = null,
    allowMissingAuthFlag: Boolean = false,
    nowEpochMillis: Long = Clock.System.now().toEpochMilliseconds(),
): PinterestCredential? {
    if (rawCookieHeader.length > 32_768) return null
    val trimmed = rawCookieHeader.trim()
    if (trimmed.isEmpty() || trimmed.any { it.code < 32 && it != '\t' }) return null
    val body = if (trimmed.startsWith("Cookie:", ignoreCase = true)) trimmed.substringAfter(':').trim() else trimmed
    val parsed = linkedMapOf<String, String>()
    for (segment in body.split(';')) {
        val part = segment.trim()
        if (part.isEmpty()) continue
        val eqIdx = part.indexOf('=')
        if (eqIdx <= 0) return null
        val name = part.substring(0, eqIdx).trim()
        val value = part.substring(eqIdx + 1).trim()
        if (!validPinterestCookieName(name) || !validPinterestCookieValue(value)) return null
        parsed[name] = value
    }

    val rawSess = parsed["_pinterest_sess"] ?: return null
    val rawCsrf = parsed["csrftoken"] ?: return null
    if (cleanPinterestToken(rawSess).isEmpty()) return null
    val csrf = cleanPinterestToken(rawCsrf)
    if (csrf.isEmpty() || !validPinterestCookieValue(csrf)) return null

    val authValue = parsed["_auth"]?.let(::cleanPinterestToken)
    if (authValue != null) {
        if (authValue != "1") return null
    } else if (!allowMissingAuthFlag) {
        return null
    }

    if ("_auth" !in parsed) {
        parsed["_auth"] = "1"
    }

    val storedCookies =
        parsed.map { (name, value) ->
            PinterestStoredCookie(
                name = name,
                value = value,
                domain = PINTEREST_APEX_HOST,
                hostOnly = false,
                path = "/",
                secure = true,
                httpOnly = name == "_pinterest_sess",
            )
        }
    return PinterestCredential(
        cookies = storedCookies,
        csrfToken = csrf,
        userAgent = userAgent?.trim()?.takeIf(String::isNotEmpty),
        lastRefreshEpochMillis = nowEpochMillis,
    )
}
