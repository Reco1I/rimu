package com.osudroid.online

import com.osudroid.BuildConfig

/**
 * The server the game is online with (rimu-server, see docs/online-api.md), at [address] without a trailing `/`:
 * `./gradlew … -PonlineServerUrl=http://localhost:3000`, or `ONLINE_SERVER_URL` as an environment variable or in
 * local.properties, see [BuildConfig]. A game built without one is always offline.
 */
class OnlineServer private constructor(val address: String) {

    /**
     * Whether the game was built for a server.
     */
    val isAvailable get() = address.isNotEmpty()

    /**
     * The API's address, ending with `/`.
     */
    val api get() = "$address/api/v1/"

    fun avatarUrl(userId: Long) = "${api}users/$userId/avatar"

    fun replayUrl(scoreId: Long) = "${api}scores/$scoreId/replay"

    /**
     * The profile page of [userId].
     */
    fun profileUrl(userId: Long) = "$address/users/$userId"

    val registerUrl get() = "$address/register"


    companion object {

        fun at(address: String) = OnlineServer(address.trim().trimEnd('/'))

        /**
         * The server the game was built for.
         */
        val current: OnlineServer = at(BuildConfig.ONLINE_SERVER_URL)
    }
}
