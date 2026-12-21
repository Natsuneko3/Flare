package dev.dimension.flare.data.network.pinterest

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock

internal open class PinterestRequestException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

internal class PinterestAuthenticationException(
    message: String = "Sign in to Pinterest again to continue.",
) : PinterestRequestException(message)

internal class PinterestRateLimitedException(
    val retryAfterEpochMillis: Long,
    val retryAfterSeconds: Long,
) : PinterestRequestException("Pinterest is rate-limiting requests. Try again in ${retryAfterSeconds}s.")

internal class PinterestCircuitBreaker(
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val gateLock = Mutex()
    private var rateLimitedUntilEpochMillis: Long = 0L

    suspend fun <T> execute(
        explicitLogin: Boolean = false,
        block: suspend () -> T,
    ): T {
        gateLock.withLock {
            if (!explicitLogin) {
                val current = now()
                val until = rateLimitedUntilEpochMillis
                if (current < until) {
                    val remainingSeconds = ((until - current + 999L) / 1_000L).coerceAtLeast(1L)
                    throw PinterestRateLimitedException(
                        retryAfterEpochMillis = until,
                        retryAfterSeconds = remainingSeconds,
                    )
                }
            } else {
                rateLimitedUntilEpochMillis = 0L
            }
        }
        return try {
            block()
        } catch (rateLimited: PinterestRateLimitedException) {
            gateLock.withLock {
                if (rateLimited.retryAfterEpochMillis > rateLimitedUntilEpochMillis) {
                    rateLimitedUntilEpochMillis = rateLimited.retryAfterEpochMillis
                }
            }
            throw rateLimited
        }
    }

    fun throwRateLimited(retryAfterHeader: String?): Nothing {
        val seconds = parseRetryAfterSeconds(retryAfterHeader)
        val until = now() + seconds * 1_000L
        throw PinterestRateLimitedException(
            retryAfterEpochMillis = until,
            retryAfterSeconds = seconds,
        )
    }

    companion object {
        private const val DEFAULT_COOLDOWN_SECONDS = 60L
        private const val MIN_COOLDOWN_SECONDS = 5L
        private const val MAX_COOLDOWN_SECONDS = 86_400L

        private val accountBreakers = MutableStateFlow(emptyMap<String, PinterestCircuitBreaker>())

        fun forAccount(accountId: String): PinterestCircuitBreaker =
            accountBreakers
                .updateAndGet { current ->
                    if (accountId in current) current else current + (accountId to PinterestCircuitBreaker())
                }.getValue(accountId)

        internal fun parseRetryAfterSeconds(retryAfterHeader: String?): Long =
            retryAfterHeader
                ?.trim()
                ?.toLongOrNull()
                ?.coerceIn(MIN_COOLDOWN_SECONDS, MAX_COOLDOWN_SECONDS)
                ?: DEFAULT_COOLDOWN_SECONDS
    }
}
