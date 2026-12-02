package com.osudroid.game.session

import com.osudroid.data.DatabaseManager
import com.osudroid.data.toScoreInfo
import com.osudroid.game.loading.LoadedPlay
import com.osudroid.mods.IModCreatesReplay
import com.osudroid.mods.IModReflectsInput
import com.osudroid.resources.Res
import com.osudroid.scoring.Statistic
import com.osudroid.settings.GameFolders
import com.osudroid.utils.async
import com.osudroid.utils.currentTimeMillis
import com.reco1l.verktex.Logger
import com.reco1l.verktex.ui.toast.Toasts
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import ru.nsu.ccfit.zuev.osu.helper.MD5Calculator
import ru.nsu.ccfit.zuev.osu.scoring.Replay
import ru.nsu.ccfit.zuev.osu.scoring.ResultType

/**
 * The replay of an attempt: the one recorded as it's played, the one watched, or the one a mod generates and plays.
 */
internal class SessionReplay(private val loaded: LoadedPlay) {

    /**
     * The replay recorded, or the one played when [isReplaying].
     */
    var replay: Replay? = null
        private set

    /**
     * Whether a replay is played rather than the player's input: a recorded one, or one a mod generated.
     */
    var isReplaying = false
        private set

    /**
     * The replay recorded as the attempt is played, null when one is played instead.
     */
    val recording: Replay?
        get() = if (isReplaying) null else replay

    /**
     * Whether the replay played was generated for the play (see [IModCreatesReplay]).
     */
    val isGenerated: Boolean
        get() = replay?.isGenerated == true

    /**
     * Loads the replay to watch from [replayPath], or the one a mod generates, otherwise starts recording one.
     *
     * @return Whether the attempt can be played: false for a replay that can't be watched.
     */
    fun prepare(scope: CoroutineScope?, replayPath: String?): Boolean {
        val playableBeatmap = loaded.playableBeatmap
        val beatmapInfo = loaded.beatmapInfo
        val mods = loaded.mods

        isReplaying = false
        val recording = Replay(true)
        recording.setObjectCount(playableBeatmap.hitObjects.objects.size)
        recording.setBeatmap(beatmapInfo.fullBeatmapsetName, beatmapInfo.fullBeatmapName, playableBeatmap.md5)
        replay = recording

        if (replayPath != null) {
            // Replay decoding may be dependent on the used mods, so we must do this.
            recording.setStat(Statistic().also { it.mod = mods })

            scope?.ensureActive()

            isReplaying = recording.load(replayPath, true)

            if (!isReplaying || !hasModsOf(recording)) {
                Toasts.showLong(Res.string.replay_invalid)
                return false
            }
            return true
        }

        // A mod playing the beatmap: the play is its replay, played as one.
        val replayCreator = mods.values.firstNotNullOfOrNull { it as? IModCreatesReplay } ?: return true

        val generated = replayCreator.createReplay(loaded.objects.asList(), mods.values.any { it is IModReflectsInput })
        generated.setBeatmap(beatmapInfo.fullBeatmapsetName, beatmapInfo.fullBeatmapName, playableBeatmap.md5)
        generated.setStat(Statistic().also { it.mod = mods; it.playerName = GENERATED_REPLAY_PLAYER })
        generated.replayVersion = Replay.ReplayFormatVersion

        replay = generated
        isReplaying = true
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
        val replayMods = replay.getStat()!!.mod
        return loaded.mods.values.all { replayMods.containsKey(it::class) }
    }

    /**
     * Saves the recording with [stat] in the scores folder.
     *
     * @return The file it was saved to, null when nothing was recorded.
     */
    fun saveRecording(stat: Statistic): String? {
        val recording = recording ?: return null
        val path = GameFolders.scorePath + newFilename()

        recording.setStat(stat)
        recording.save(path)
        return path
    }

    /**
     * Saves the recording of a failed attempt, the objects [forEachUnjudged] gives counted as misses, and its score
     * when it has one.
     *
     * @return Whether it was saved: a replay played isn't.
     */
    fun saveFailed(stat: Statistic, forEachUnjudged: ((id: Int) -> Unit) -> Unit): Boolean {
        stat.time = currentTimeMillis()

        val recording = recording

        if (recording == null) {
            Toasts.showLong(Res.string.message_save_replay_failed)
            return false
        }

        forEachUnjudged { id ->
            stat.registerHit(0, false, false)
            recording.addObjectScore(id, ResultType.MISS)
        }

        val filename = newFilename()

        recording.setStat(stat)
        recording.save(GameFolders.scorePath + filename)

        if (stat.totalScoreWithMultiplier > 0) {
            stat.replayFilename = filename
            stat.beatmapMD5 = loaded.beatmapInfo.md5

            val scoreInfo = stat.toScoreInfo()

            async {
                try {
                    DatabaseManager.scoreInfoTable.insertScore(scoreInfo)
                } catch (e: Exception) {
                    Logger.e(TAG, "Failed to save score to database", e)
                }
            }
        }

        Toasts.showLong(Res.string.message_save_replay_successful)
        return true
    }

    // The file name of a replay saved now.
    private fun newFilename(): String {
        val time = currentTimeMillis().toString()
        return MD5Calculator.getStringMD5(loaded.beatmapInfo.filename + time) +
            time.substring(0, min(3, time.length)) + Replay.FILE_EXTENSION
    }

    private companion object {
        const val TAG = "SessionReplay"

        // The player of a generated replay, as osu! names Autoplay.
        const val GENERATED_REPLAY_PLAYER = "osu!"
    }
}
