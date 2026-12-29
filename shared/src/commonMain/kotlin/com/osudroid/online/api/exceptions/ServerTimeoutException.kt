package com.osudroid.online.api.exceptions

/**
 * The server didn't answer in time.
 */
class ServerTimeoutException(cause: Throwable? = null) : OnlineException("Timed out waiting for a response", cause)
