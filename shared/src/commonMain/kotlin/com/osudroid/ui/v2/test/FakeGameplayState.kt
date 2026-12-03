package com.osudroid.ui.v2.test

import com.osudroid.beatmaps.DroidPlayableBeatmap
import com.osudroid.beatmaps.hitwindows.HitWindow
import com.osudroid.game.GameplayContext
import com.osudroid.ui.v2.game.ReplayControls
import com.osudroid.beatmaps.hitwindows.DroidHitWindow
import com.osudroid.game.rules.HealthProcessor
import com.osudroid.game.rules.ScoreProcessor
import com.reco1l.verktex.bindables.BindableDouble
import com.osudroid.ui.v2.hud.GameplayState
import com.reco1l.verktex.ui.Scene
import com.osudroid.online.ScoreBoardItem

/**
 * A play that isn't playing, for HUD elements to be tried without one: [FakeGameplayDriver] makes it up.
 */
class FakeGameplayState : GameplayState {
    override var hitWindow: HitWindow? = DroidHitWindow(8f)
    override val healthProcessor = HealthProcessor(drainRate = 5f)
    override val scoreProcessor = ScoreProcessor(hitWindow = hitWindow, health = healthProcessor)
    override val performancePoints = BindableDouble(0.0)
    override val playerName = "Player"
    override val context = GameplayContext()
    override var elapsedTime = 0f
    override val initialStartTime = 0f
    override var firstObjectStartTime = 0f
    override var lastObjectEndTime = 0f
    override val playableBeatmap: DroidPlayableBeatmap? = null
    override val replayControls: ReplayControls? = null
    override val replayId = -1
    override val leaderboardItems: () -> List<ScoreBoardItem> = { emptyList() }
    override val isLeaderboardOnline = false
    override val hasLiveLeaderboard = false
    override var scene: Scene? = null

    override fun pause() = Unit
}
