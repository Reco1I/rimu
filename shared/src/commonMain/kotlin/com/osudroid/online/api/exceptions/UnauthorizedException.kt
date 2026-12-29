package com.osudroid.online.api.exceptions

/**
 * The session a request was made with isn't valid anymore, so the player has to log in again.
 */
class UnauthorizedException(message: String, cause: Throwable? = null) : RequestRefusedException(message, CODE, cause) {

    companion object {
        /**
         * The code the server refuses these requests with. A login with a wrong password has another one.
         */
        const val CODE = "unauthorized"
    }
}
