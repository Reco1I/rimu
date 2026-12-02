package com.osudroid.game.play

import com.osudroid.game.loading.LoadedPlay
import com.osudroid.math.Vector2
import com.osudroid.scoring.ScoreInfo
import com.osudroid.utils.BitSet
import ru.nsu.ccfit.zuev.osu.scoring.Replay
import ru.nsu.ccfit.zuev.osu.scoring.ResultType

/**
 * Records the replay of an attempt as it's played, as osu!lazer's `ReplayRecorder`: the player's presses, moves and
 * releases, from [PlayerInput], and, as osu!droid's replays keep them, the result of each object, from the
 * [Player]'s judgements. A replay played rather than the player's input has none.
 */
class ReplayRecorder(loaded: LoadedPlay) {

    /**
     * The replay recorded.
     */
    val replay = Replay(true).apply {
        val beatmap = loaded.playableBeatmap
        val beatmapInfo = loaded.beatmapInfo

        setObjectCount(beatmap.hitObjects.objects.size)
        setBeatmap(beatmapInfo.fullBeatmapsetName, beatmapInfo.fullBeatmapName, beatmap.md5)
    }

    fun addPress(timeMs: Int, position: Vector2, pointerId: Int) = replay.addPress(timeMs, position, pointerId)

    fun addMove(timeMs: Int, position: Vector2, pointerId: Int) = replay.addMove(timeMs, position, pointerId)

    fun addUp(timeMs: Int, pointerId: Int) = replay.addUp(timeMs, pointerId)

    /**
     * Records how an object was hit: the offset of a circle, the accuracy and the parts hit of a slider, the spins and
     * the result of a spinner.
     */
    fun addObjectResult(id: Int, accuracy: Short, ticks: BitSet?) = replay.addObjectResult(id, accuracy, ticks)

    /**
     * Records the result of an object.
     */
    fun addObjectScore(id: Int, result: ResultType) = replay.addObjectScore(id, result)

    /**
     * Saves the replay with [score] to [path].
     */
    fun save(score: ScoreInfo, path: String) {
        replay.score = score
        replay.save(path)
    }
}
