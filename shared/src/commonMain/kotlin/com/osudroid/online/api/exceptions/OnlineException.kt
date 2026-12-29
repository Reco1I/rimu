package com.osudroid.online.api.exceptions

/**
 * Why a request to the server failed. Catch this one for any failure, or one of the exceptions that extend it.
 *
 * @param message What to show the player.
 */
sealed class OnlineException(override val message: String, cause: Throwable? = null) : Exception(message, cause)
