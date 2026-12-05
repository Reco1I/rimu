package com.osudroid.online

import com.reco1l.verktex.Logger
import kotlin.jvm.JvmStatic
import com.osudroid.scoring.ScoreInfo
import kotlin.time.Duration.Companion.seconds
import com.reco1l.verktex.Platform
import com.osudroid.data.BeatmapInfo
import com.osudroid.ui.scenes.results.ScoreSubmissionCard
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.reco1l.verktex.ui.toast.Toasts
import com.osudroid.notifications.Notifications
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch
import com.osudroid.OsuGame

private const val TAG = "OnlineScoring"

class OnlineScoring {
    private val onlineMutex = Mutex()
    var isAvatarLoaded = false
        private set

    private var loginJob: Job? = null
    private var profileAssetsJob: Job? = null

    fun login() {
        if (!OnlineManager.getInstance().isStayOnline)
            return
        isAvatarLoaded = false

        loginJob?.cancel(CancellationException("Login cancelled"))

        loginJob = OsuGame.scope.launch {
            onlineMutex.withLock {
                var success = false

                //Trying to send request
                for (i in 0 until 3) {

                    try {
                        ensureActive()
                        success = OnlineManager.getInstance().logIn()
                    } catch (e: OnlineManager.OnlineManagerException) {
                        Logger.e(TAG, "Login error: " + e.message)
                        delay(3.seconds)
                        continue
                    }
                    break
                }
                if (success) {
                    OnlineManager.getInstance().isStayOnline = true
                    loadProfileAssets(true)
                } else {
                    OnlineManager.getInstance().isStayOnline = false

                    if (OnlineManager.getInstance().failMessage == "Cannot connect to server") {
                        showConnectionFailure()
                    }
                }
            }
        }
    }

    fun sendRecord(beatmap: BeatmapInfo, record: ScoreInfo, panel: ScoreSubmissionCard, replayPath: String?) {
        if (!OnlineManager.getInstance().isStayOnline)
            return

        Logger.i(TAG, "Sending score")

        val recordData = record.compile()

        OsuGame.scope.launch {
            var success = false
            onlineMutex.withLock {
                var i = 0
                while (i < attemptCount) {
                    if (!record.isValid) {
                        Logger.e(TAG, "Detected illegal actions.")
                        break
                    }

                    try {
                        success = OnlineManager.getInstance().sendRecord(beatmap, recordData, replayPath!!)
                    } catch (e: OnlineManager.OnlineManagerException) {
                        Logger.e(TAG, "Login error: " + e.message)
                        success = false
                    }

                    if (OnlineManager.getInstance().failMessage.isNotEmpty()) {
                        Toasts.showLong(OnlineManager.getInstance().failMessage)
                        if (OnlineManager.getInstance().failMessage == "Invalid record data")
                            i = attemptCount
                    } else if (success) {
                        val mgr = OnlineManager.getInstance()
                        panel.show(mgr.mapRank.toLong(), mgr.rank, mgr.score, mgr.accuracy, mgr.pp)
                        break
                    }

                    delay(5.seconds)
                    i++
                }

                if (!success) {
                    panel.setFail()
                }
            }
        }
    }

    fun loadProfileAssets(both: Boolean) {
        if (!OnlineManager.getInstance().isStayOnline) return
        val avatarUrl = OnlineManager.getInstance().avatarURL
        val profileBannerUrl = OnlineManager.getInstance().profileBannerURL
        if (avatarUrl.isNullOrEmpty() && profileBannerUrl.isNullOrEmpty())
            return

        profileAssetsJob?.cancel(CancellationException("Profile asset loading cancelled"))

        profileAssetsJob = OsuGame.scope.launch {
            onlineMutex.withLock {
                isAvatarLoaded = !avatarUrl.isNullOrEmpty() && OnlineManager.getInstance().loadAvatarToTextureManager()
                if (!profileBannerUrl.isNullOrEmpty()) {
                    OnlineManager.getInstance().loadProfileBannerToTextureManager()
                }
                ensureActive()
            }
        }
    }

    companion object {
        private const val attemptCount = 5
        private var instance: OnlineScoring? = null

        @JvmStatic
        fun getInstance(): OnlineScoring {
            if (instance == null)
                instance = OnlineScoring()
            return instance!!
        }
    }
}


private const val LOGIN_FAIL_HELP_URL = "https://neroyuki.github.io/osudroid-guide/help/login_fail"

/**
 * Tells the player that the game couldn't connect to the server to log in, with a link to the
 * troubleshooting guide.
 */
private fun showConnectionFailure() {
    Notifications.post(
        title = "Online",
        text = "Cannot connect to server. Please check the troubleshooting article in the notifications.",
        isError = true,
        action = "Check",
        onAction = { Platform.openUrl(LOGIN_FAIL_HELP_URL) }
    )
}
