package com.osudroid.online

import com.osudroid.BuildConfig
import com.osudroid.online.api.model.LeaderboardType

/**
 * The servers the game is online with: the game API, the web side (pages and images) and multiplayer, see
 * docs/online-api.md. They're osu!droid's unless the game was built for another, such as the mock server, which
 * serves the three from one address: `./gradlew … -PonlineServer=http://localhost:3000` (or the `ONLINE_SERVER`
 * environment variable, or in local.properties), see [BuildConfig].
 *
 * @param api The game API's address, ending with `/`.
 * @param web The website's address, ending with `/`.
 * @param multiplayer The multiplayer server's address, without a trailing `/`.
 */
class OnlineServer(val api: String, val web: String, val multiplayer: String) {

    /**
     * Whether this is osu!droid's own server.
     */
    val isOfficial
        get() = api == Official.api


    fun avatarUrl(userId: Long) = "${web}user/avatar/$userId.png"

    fun profileBannerUrl(userId: Long) = "${web}user/banner/$userId.png"

    /**
     * The profile page of [userId], opened with [PROFILE_USER_AGENT].
     */
    fun profileUrl(userId: Long) = "${web}game/profile.php?uid=$userId"

    val registerUrl get() = "${web}user/?action=register"

    /**
     * The replay of the score [scoreId] of a leaderboard ranked by [type].
     */
    fun replayUrl(scoreId: Long, type: LeaderboardType) =
        "${api}${if (type == LeaderboardType.Pp) "bestpp" else "upload"}/$scoreId.odr"


    companion object {

        /**
         * The user agent the profile pages are opened with, which shows them in the game's layout.
         */
        const val PROFILE_USER_AGENT = "osudroid"

        val Official = OnlineServer(
            api = "https://osudroid.moe/api/",
            web = "https://osudroid.moe/",
            multiplayer = "https://multi.osudroid.moe",
        )

        /**
         * A server serving everything from [baseUrl], as the mock does.
         */
        fun at(baseUrl: String): OnlineServer {
            val base = baseUrl.trim().trimEnd('/')
            return OnlineServer(api = "$base/api/", web = "$base/", multiplayer = base)
        }

        /**
         * The server the game was built for: osu!droid's unless another was given.
         */
        val current: OnlineServer = BuildConfig.ONLINE_SERVER_URL.takeIf { it.isNotBlank() }?.let(::at) ?: Official
    }
}
