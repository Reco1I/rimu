package com.osudroid.game.play

import com.osudroid.ui.scenes.results.ReplayResultsScene
import com.osudroid.ui.scenes.results.ResultsScene

import com.osudroid.OsuGame
import com.osudroid.game.loading.LoadedPlay
import com.osudroid.game.loading.PlayRequest
import com.osudroid.mods.hooks.IModCreatesReplay
import com.osudroid.mods.hooks.IModReflectsInput
import com.osudroid.resources.Res
import com.osudroid.scoring.ScoreInfo
import com.reco1l.verktex.Logger
import com.reco1l.verktex.ui.toast.Toasts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import com.osudroid.replay.Replay

/**
 * A play of a replay rather than of the player's input, as osu!lazer's `ReplayPlayer`: one watched, from
 * [replayPath], or the one a mod generates ([IModCreatesReplay], Autoplay) when it's null. Its cursors are the
 * replay's, shown, and it has the replay's controls; nothing is recorded.
 *
 * A recording watched shows its own results, with the hit timing of the play as it's watched; a generated replay
 * finishes as a play, shown as its player's.
 *
 * @param replayPath The file of the replay watched, null to play the one a mod generates.
 */
open class ReplayPlayer(
    loader: PlayerLoader,
    loaded: LoadedPlay,
    private val request: PlayRequest,
    private val replayPath: String?
) : Player(loader, loaded, request) {

    // The score of the recording watched: the one it was opened with, otherwise the replay's own.
    private val watchedScore: ScoreInfo by lazy { request.replayScore ?: replay!!.score!! }

    // Whether the replay played was generated for the play.
    private val isGenerated: Boolean
        get() = replay?.isGenerated == true

    /**
     * Whether a recorded replay is watched, rather than one generated for the play: its results are the recording's.
     */
    internal val isWatchingRecording: Boolean
        get() = replay != null && !isGenerated

    override val showsCursors: Boolean
        get() = true

    internal override val hasPlayerInput: Boolean
        get() = false

    override val showsReplayControls: Boolean
        get() = true

    internal override val dispatchesHistoricalMoves: Boolean
        get() = false


    // Loads the replay to watch from replayPath, or the one a mod generates, as osu!lazer's ReplayPlayer prepares
    // it. A replay that can't be watched can't be played.
    override fun prepareReplay(scope: CoroutineScope?): Boolean {
        val beatmapInfo = loaded.beatmapInfo
        val playableBeatmap = loaded.playableBeatmap
        val mods = loaded.mods

        if (replayPath != null) {
            val watched = Replay(true)
            watched.setBeatmap(beatmapInfo.fullBeatmapsetName, beatmapInfo.fullBeatmapName, playableBeatmap.md5)

            // Replay decoding may be dependent on the used mods, so we must do this.
            watched.score = ScoreInfo(mods = mods)

            scope?.ensureActive()

            if (!watched.load(replayPath, true) || !hasModsOf(watched)) {
                Toasts.showLong(Res.string.replay_invalid)
                return false
            }

            replay = watched
            return true
        }

        val replayCreator = mods.values.firstNotNullOfOrNull { it as? IModCreatesReplay }

        if (replayCreator == null) {
            Logger.e(TAG, "No replay to watch nor mod generating one")
            return false
        }

        val generated = replayCreator.createReplay(loaded.objects.asList(), mods.values.any { it is IModReflectsInput })
        generated.setBeatmap(beatmapInfo.fullBeatmapsetName, beatmapInfo.fullBeatmapName, playableBeatmap.md5)
        generated.score = ScoreInfo(playerName = GENERATED_REPLAY_PLAYER, mods = mods)
        generated.replayVersion = Replay.ReplayFormatVersion

        replay = generated
        return true
    }

    // Whether [replay] was played with the mods of the attempt.
    //
    // In older versions, replay uploads are separated from scores, which means that they may not be uploaded for
    // reasons independent of score uploads (e.g., network failure). When this happens, replays may be very off such
    // that it causes gameplay to appear very wrong (e.g., a score has Hard Rock/Mirror mod while its replay does not).
    // While this can theoretically happen to any score data (not just mods), checking for mods for the time being is
    // enough to dislodge major inconsistencies in gameplay. Checking for mod existence (not equality) is enough for
    // this case since affected mods do not have customizations.
    private fun hasModsOf(replay: Replay): Boolean {
        val replayMods = replay.score!!.mods
        return loaded.mods.values.all { replayMods.containsKey(it::class) }
    }

    // The recording watched is shown as its player's, the generated one as its own.
    override fun playerName(): String =
        if (isWatchingRecording) watchedScore.playerName else replay!!.score!!.playerName

    // A recording watched shows its own results, so it can be watched again.
    override fun createResults(replayPath: String?): ResultsScene? {
        if (!isWatchingRecording) {
            return super.createResults(replayPath)
        }

        // The hit timing of the recording is the play's as it was watched.
        val played = score
        val watched = watchedScore.copy(
            unstableRate = played.unstableRate,
            averageHitOffset = played.averageHitOffset,
            negativeHitError = played.negativeHitError,
            positiveHitError = played.positiveHitError
        )

        return ReplayResultsScene(loader, watched, loaded.beatmapInfo, OsuGame.music, this.replayPath)
    }

    // A replay has no pause menu: back leaves it, as there's nothing to resume nor retry.
    internal override fun onBackPressed(): Boolean {
        loader.quit()
        return true
    }

    // In the background, its playback is paused as its controls pause it, to be resumed from them.
    internal override fun onDeactivated() {
        replayControls?.pausePlayback()
    }

    // A replay isn't watched again by retrying once left.
    internal override fun performExit() {
        loader.forgetReplay()
        super.performExit()
    }

    private companion object {
        const val TAG = "ReplayPlayer"

        // The player of a generated replay, as osu! names Autoplay.
        const val GENERATED_REPLAY_PLAYER = "osu!"
    }
}
