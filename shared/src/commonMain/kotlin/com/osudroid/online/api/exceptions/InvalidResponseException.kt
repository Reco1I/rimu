package com.osudroid.online.api.exceptions

/**
 * The server's answer can't be read.
 */
class InvalidResponseException(message: String, cause: Throwable? = null) : OnlineException(message, cause)
