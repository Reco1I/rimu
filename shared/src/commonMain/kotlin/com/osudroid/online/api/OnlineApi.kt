package com.osudroid.online.api

import com.osudroid.online.api.exceptions.OnlineException
import com.osudroid.online.api.model.Banner
import com.osudroid.online.api.model.Leaderboard
import com.osudroid.online.api.model.LeaderboardSort
import com.osudroid.online.api.model.LoginResponse
import com.osudroid.online.api.model.OnlineProfile
import com.osudroid.online.api.model.OnlineScore
import com.osudroid.online.api.model.ScoreSubmission
import com.osudroid.online.api.model.SubmittedScore
import okio.Path

/**
 * The server's API, see docs/online-api.md. Requests are made once: retrying is for whoever calls them. The ones made
 * as a player take the token of their session.
 *
 * Every request throws an [OnlineException] when it fails, and nothing else but the cancellation of its coroutine:
 * catch that one, as an uncaught failure ends as an error of the game.
 */
interface OnlineApi {

    suspend fun login(username: String, password: String): LoginResponse

    suspend fun logout(token: String)

    /**
     * The player of the session.
     */
    suspend fun profile(token: String): OnlineProfile

    suspend fun submitScore(token: String, score: ScoreSubmission, replay: Path): SubmittedScore

    /**
     * The leaderboard of the beatmap of [md5].
     */
    suspend fun leaderboard(token: String, md5: String, sort: LeaderboardSort): Leaderboard

    suspend fun score(id: Long): OnlineScore

    suspend fun banners(): List<Banner>
}
