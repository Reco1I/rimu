package com.osudroid.game.session

import com.osudroid.game.Cursor
import com.osudroid.game.objects.GameplayPools
import com.osudroid.game.rules.HealthProcessor
import com.osudroid.game.rules.ScoreProcessor
import com.osudroid.ui.v2.game.GameplayPlayfield
import com.osudroid.ui.v2.hud.GameplayHUD
import com.reco1l.verktex.Platform
import ru.nsu.ccfit.zuev.osu.scoring.Replay

/**
 * Seeks a replay watched: puts the parts of the attempt where they are at another time. The scene seeks its clock,
 * its rate and its video.
 */
class ReplaySeeker(
    private val activeObjects: ActiveObjects,
    private val playfield: GameplayPlayfield,
    private val pools: GameplayPools,
    private val scoreProcessor: ScoreProcessor,
    private val healthProcessor: HealthProcessor,
    private val cursors: Array<Cursor?>,
    private val controlPoints: ControlPointTracker,
    private val scoreReconstruction: ScoreReconstruction,
    private val spawner: ObjectSpawner,
    private val breaks: BreakController,
    private val hud: GameplayHUD,
    private val replayInput: ReplayInputSource?,
    private val cursorPresenter: CursorPresenter,
    private val objectData: Array<Replay.ReplayObjectData?>?
) {

    /**
     * Seeks the parts to [time], in seconds.
     *
     * @return Whether health drains there: once the first object started, apart from the breaks.
     */
    fun seekTo(time: Float): Boolean {
        val targetMs = time * 1000

        // Every object is taken out of the playfield, given back to the pools.
        activeObjects.expireAll()

        // The judgements went with their objects, their particles are the playfield's.
        playfield.particles.clear()

        // Remove follow points spawned for objects before the seek point.
        pools.followPoints.clearAll(playfield.underlay)

        scoreProcessor.resetCombo()
        healthProcessor.reset()

        // Clear pending cursor events.
        for (cursor in cursors) {
            if (cursor != null) {
                cursor.reset(Platform.uptimeMillis, 0f)
                cursor.latestProcessedDownEventIndex = 0
                cursor.latestProcessedEventIndex = 0
            }
        }

        controlPoints.seekTo(targetMs)

        // Objects are spawned again from the first one not judged at the target.
        val reconstruction = scoreReconstruction.reconstruct(targetMs, objectData)
        spawner.seekTo(reconstruction.objectCount)

        // The break the target is in is shown from there.
        val isInBreak = breaks.seekTo(targetMs)

        hud.onBreakStateChange(isInBreak)
        hud.onNoteHit(scoreProcessor.statistic)
        hud.onSeek()

        // The presses up to the target are played again for the HUD elements that depend on them. A replay's cursor
        // movements are played back from the start again.
        replayInput?.seekTo(time)
        cursorPresenter.seekTo(time)

        return reconstruction.isStarted && !isInBreak
    }
}
