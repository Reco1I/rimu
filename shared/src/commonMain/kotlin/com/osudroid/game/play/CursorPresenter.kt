package com.osudroid.game.play

import com.reco1l.verktex.data.Vec2
import com.osudroid.game.Cursor
import com.osudroid.game.CursorEvent
import com.osudroid.game.GameplayContext
import com.osudroid.game.Playfield
import com.osudroid.settings.OsuSettings
import com.reco1l.verktex.Platform
import com.osudroid.replay.Replay
import com.osudroid.ui.game.CursorEntity
import com.osudroid.game.GameplayOverlay
import com.reco1l.verktex.ui.container.Container

/**
 * What a play shows of its [cursors]: their sprites, the cursor of a mod aiming for the player, and what the mods show
 * over the playfield ([overlays], Flashlight's area), which follows the main cursor.
 *
 * @param layer The layer the cursors and the overlays are added to, in the playfield.
 * @param showsCursors Whether the cursors of the player, or of the replay, are shown.
 * @param aimPath The movements of the cursor of a mod aiming for the player, shown instead of the player's cursors,
 * null for none (see [com.osudroid.mods.hooks.IModAutomatesAim]).
 */
class CursorPresenter(
    private val cursors: Array<Cursor?>,
    context: GameplayContext,
    layer: Container,
    showsCursors: Boolean,
    aimPath: Replay? = null
) {

    // The sprites of the cursors, null when they aren't shown.
    private val cursorSprites: Array<CursorEntity>? = if (showsCursors) Array(cursors.size) { CursorEntity() } else null

    // The cursor moved along the aim path, its sprite, and what plays the path into it.
    private val aimCursor = if (aimPath != null) Cursor() else null
    private val aimSprite = if (aimPath != null) CursorEntity() else null
    private val aimInput = aimPath?.let { ReplayInputSource(it, arrayOf(aimCursor), context.reflectsInput) {} }

    /**
     * What the mods show over the playfield, which follows the cursor, see [GameplayOverlay].
     */
    val overlays: List<GameplayOverlay>

    // The cursor the overlays follow, -1 for none.
    private var mainCursorId = -1


    init {
        // The player's cursors are smoothed as the setting asks, a replay's snap to its movements (update).
        cursorSprites?.forEach {
            it.smoothingHalfLife = OsuSettings.cursorSmoothingHalfLife
            it.attachToScene(layer)
        }

        aimSprite?.let {
            // From the center of the playfield.
            it.setPosition(Playfield.WIDTH / 2, Playfield.HEIGHT / 2)
            it.setShowing(true)
            it.attachToScene(layer)
        }

        // Below everything else of the layer.
        overlays = context.createOverlays()
        overlays.forEach { layer.add(0, it.component) }
    }


    /**
     * Updates the cursors and the overlays for a frame [deltaTime] seconds long, at [time] in seconds.
     *
     * @param replaying Whether a replay is played: its cursors are where it moves them.
     * @param combo The combo of the play, which sizes the light.
     */
    fun update(time: Float, deltaTime: Float, replaying: Boolean, combo: Int) {
        if (aimInput != null) {
            updateAimCursor(time, deltaTime)
        } else if (cursorSprites != null) {
            for (i in cursorSprites.indices) {
                val sprite = cursorSprites[i]
                sprite.update(deltaTime)

                val cursor = cursors[i]!!
                val latestEvent = cursor.latestEvent

                if (replaying && latestEvent != null) {
                    // A replay's movements are moved between already, they aren't smoothed.
                    sprite.moveTo(latestEvent.playfieldPosition.x, latestEvent.playfieldPosition.y, snaps = true)
                    sprite.setShowing(!latestEvent.isActionUp)
                }

                sprite.setPressed(cursor.getLatestNonUpEvent() != null)
            }
        }

        if (overlays.isNotEmpty()) {
            if (aimInput == null) {
                // Check if the main cursor is still valid.
                if (mainCursorId >= 0 && !cursors[mainCursorId]!!.mouseDown) {
                    mainCursorId = -1
                }

                // If no cursor is valid, check for the latest pressed cursor.
                if (mainCursorId < 0) {
                    var index = -1
                    var latestDownEvent: CursorEvent? = null

                    for (i in cursors.indices) {
                        val c = cursors[i]!!
                        val latestCursorDownEvent = c.getLatestDownEvent() ?: continue

                        if (latestDownEvent == null || latestDownEvent.systemTime < latestCursorDownEvent.systemTime) {
                            latestDownEvent = latestCursorDownEvent
                            index = i
                        }
                    }

                    if (latestDownEvent != null) {
                        mainCursorId = index
                    }
                }

                if (mainCursorId != -1) {
                    followLatestEvent()
                }
            }

            for (i in overlays.indices) {
                overlays[i].onCombo(combo)
            }
        }
    }

    // Moves the aim cursor along its path, and the overlays with it.
    private fun updateAimCursor(time: Float, deltaTime: Float) {
        val cursor = aimCursor!!
        val sprite = aimSprite!!

        aimInput!!.update(time, deltaTime)

        val latestEvent = cursor.latestEvent
        if (latestEvent != null) {
            val position = latestEvent.playfieldPosition
            sprite.setPosition(position.x, position.y)
            moveOverlays(position.x, position.y)
        }

        sprite.setPressed(cursor.getLatestNonUpEvent() != null)
        sprite.update(deltaTime)

        // Its events are read: only the latest is kept, as the play's cursors are each frame.
        cursor.reset(Platform.uptimeMillis, time * 1000)
    }

    /**
     * Moves the aim cursor to [time], in seconds, as a seek does.
     */
    fun seekTo(time: Float) {
        aimInput?.seekTo(time)
    }

    /**
     * The sprite of the cursor [id], null when the cursors aren't shown.
     */
    fun sprite(id: Int): CursorEntity? = cursorSprites?.get(id)

    /**
     * The cursor pressed nearest to [x] and [y], in the playfield, -1 for none.
     */
    fun nearestCursor(x: Float, y: Float): Int {
        var nearestDistance = Float.POSITIVE_INFINITY
        var id = -1

        for (i in cursors.indices) {
            val latestEvent = cursors[i]!!.getLatestNonUpEvent()

            if (latestEvent != null) {
                val distance = Vec2.distanceSquared(x, y, latestEvent.playfieldPosition.x, latestEvent.playfieldPosition.y)

                if (distance < nearestDistance) {
                    id = i
                    nearestDistance = distance
                }
            }
        }

        return id
    }

    /**
     * Makes the overlays follow the cursor [id], which hit an object.
     */
    fun followCursor(id: Int) {
        mainCursorId = id
        followLatestEvent()
    }

    private fun followLatestEvent() {
        val latestNonUpEvent = cursors[mainCursorId]!!.getLatestNonUpEvent()

        if (latestNonUpEvent != null) {
            moveOverlays(latestNonUpEvent.playfieldPosition.x, latestNonUpEvent.playfieldPosition.y)
        }
    }

    private fun moveOverlays(x: Float, y: Float) {
        for (i in overlays.indices) {
            overlays[i].onCursorMoved(x, y)
        }
    }

    /**
     * Tells the overlays a break starts or ends.
     */
    fun onBreak(isBreak: Boolean) {
        for (i in overlays.indices) {
            overlays[i].onBreak(isBreak)
        }
    }

    /**
     * Tells the overlays a slider starts or stops being followed.
     */
    fun onTrackingSliders(isTracking: Boolean) {
        for (i in overlays.indices) {
            overlays[i].onTrackingSliders(isTracking)
        }
    }
}
