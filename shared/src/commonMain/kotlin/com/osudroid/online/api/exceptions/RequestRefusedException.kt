package com.osudroid.online.api.exceptions

/**
 * The request was refused, by the server with a [code] or by the game itself, without one, before sending it.
 */
open class RequestRefusedException(message: String, val code: String? = null, cause: Throwable? = null) : OnlineException(message, cause)
