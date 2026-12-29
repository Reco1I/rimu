package com.osudroid.online.api.exceptions

/**
 * The server couldn't be reached, or its host answered an HTTP error ([status]) in its place.
 */
class ServerUnreachableException(message: String, val status: Int? = null, cause: Throwable? = null) : OnlineException(message, cause)
