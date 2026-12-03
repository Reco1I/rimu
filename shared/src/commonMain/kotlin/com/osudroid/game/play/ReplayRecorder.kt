package com.osudroid.game.play

import com.osudroid.game.loading.LoadedPlay
import com.osudroid.math.Vector2
import com.osudroid.scoring.ScoreInfo
import ru.nsu.ccfit.zuev.osu.scoring.Replay

/**
 * Records the replay of an attempt as it's played, as osu!lazer's `ReplayRecorder`: the player's presses, moves and
 * releases, from [PlayerInput], frames alone, which the objects judge again as it's watched. A replay played rather
 * than the player's input has none.
 */
class ReplayRecorder(loaded: LoadedPlay) {

    /**
     * The replay recorded.
     */
    val replay = Replay(true).apply {
        val beatmap = loaded.playableBeatmap
        val beatmapInfo = loaded.beatmapInfo

        setBeatmap(beatmapInfo.fullBeatmapsetName, beatmapInfo.fullBeatmapName, beatmap.md5)
    }

    fun addPress(timeMs: Int, position: Vector2, pointerId: Int) = replay.addPress(timeMs, position, pointerId)

    fun addMove(timeMs: Int, position: Vector2, pointerId: Int) = replay.addMove(timeMs, position, pointerId)

    fun addUp(timeMs: Int, pointerId: Int) = replay.addUp(timeMs, pointerId)

    /**
     * Saves the replay with [score] to [path].
     */
    fun save(score: ScoreInfo, path: String) {
        replay.score = score
        replay.save(path)
    }
}
