package com.osudroid.online

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * What a refused login's hint says to do, see "Login" in docs/online-api.md.
 */
enum class LoginRetryAction(val token: String) {
    /** Log in again. */
    Retry("RETRY"),

    /** Log in again with a key that isn't attested. */
    Fallback("FALLBACK_ALLOWED"),
}

/**
 * A refused login's hint: its [action], after how long, and until when retrying makes sense.
 */
class LoginRetryHint(val action: LoginRetryAction, val after: Duration = Duration.ZERO, val deadline: Duration? = null) {

    companion object {
        private const val MAX_SECONDS = 3600L

        /**
         * Reads a hint line, `<ACTION> [after=<s>] [deadline=<s>]`, or null when it isn't one.
         */
        fun parse(line: String?): LoginRetryHint? {
            val parts = line?.trim()?.split(Regex("\\s+"))?.filter { it.isNotEmpty() } ?: return null
            val action = LoginRetryAction.entries.firstOrNull { it.token == parts.firstOrNull() } ?: return null

            var after = Duration.ZERO
            var deadline: Duration? = null

            for (part in parts.drop(1)) {
                val seconds = part.substringAfter('=', "").toLongOrNull()?.takeIf { it >= 0 } ?: continue
                val value = seconds.coerceAtMost(MAX_SECONDS).seconds
                when (part.substringBefore('=')) {
                    "after" -> after = value
                    "deadline" -> deadline = value
                }
            }

            return LoginRetryHint(action, after, deadline)
        }
    }
}

/**
 * How long a login keeps retrying, as upstream's: the hints decide whether and when to try again, at least [minGap]
 * after the last attempt and until [deadline] (or the hint's) after the first. A `CHALLENGE_EXPIRED` without a hint is
 * retried once, as servers without hints answer it.
 *
 * @param now The time elapsed since some fixed point, given by the caller so that tests control it.
 */
class LoginRetryBudget(
    private val now: () -> Duration,
    private val deadline: Duration = 30.seconds,
    private val minGap: Duration = 1.seconds,
) {
    private var firstAttempt: Duration? = null
    private var lastAttempt = Duration.ZERO
    private var attempts = 0
    private var expiredRetried = false

    /**
     * Counts an attempt starting now, returning its number from 1.
     */
    fun startAttempt(): Int {
        val time = now()
        if (firstAttempt == null) firstAttempt = time
        lastAttempt = time
        return ++attempts
    }

    /**
     * What to do after a refusal with [message] and [hintLine]: the action and how long to wait first, or null to stop.
     */
    fun decideNext(hintLine: String?, message: String): Pair<LoginRetryAction, Duration>? {
        val hint = LoginRetryHint.parse(hintLine) ?: legacyHint(hintLine, message) ?: return null
        val time = now()
        val retryAt = maxOf(time + hint.after, lastAttempt + minGap)
        val limit = (firstAttempt ?: time) + (hint.deadline ?: deadline)

        if (retryAt > limit) return null
        return hint.action to (retryAt - time).coerceAtLeast(0.milliseconds)
    }

    private fun legacyHint(hintLine: String?, message: String): LoginRetryHint? {
        if (hintLine != null || message != "CHALLENGE_EXPIRED" || expiredRetried) return null
        expiredRetried = true
        return LoginRetryHint(LoginRetryAction.Retry)
    }
}
