package com.osudroid.game.loading

import com.osudroid.mods.implementations.ModAutoplay
import com.osudroid.mods.ModHashMap
import com.osudroid.scoring.ScoreBoardItem
import com.osudroid.scoring.ScoreInfo

import com.osudroid.beatmaps.Beatmap
import com.osudroid.data.BeatmapInfo

/**
 * What to play: a beatmap with mods, played or watched.
 */
data class PlayRequest(
    val beatmap: BeatmapInfo,

    /**
     * The mods of the play. Loading it removes the ones that aren't relevant to it.
     */
    val mods: ModHashMap,

    /**
     * The replay to watch: a file, or the `https://` address of an online replay, which is downloaded first.
     * Null to play the beatmap.
     */
    val replay: String? = null,

    /**
     * The score of the [replay] watched, which its results show once it ends. Null when it's read from the replay.
     */
    val replayScore: ScoreInfo? = null,

    /**
     * The id of the leaderboard's score whose [replay] is watched, which the leaderboard shown during gameplay leaves
     * out, -1 for none.
     */
    val replayId: Int = -1,

    /**
     * Whether the play is the HUD editor's, played by autoplay in a loop while the HUD is edited.
     */
    val isHUDEditor: Boolean = false,

    /**
     * The beatmap to play in place of the file of [beatmap]: as the beatmap editor has it, to test it. The play saves no
     * score.
     */
    val testedBeatmap: Beatmap? = null,

    /**
     * The scores of the leaderboard shown during gameplay.
     */
    val leaderboardItems: () -> List<ScoreBoardItem> = { emptyList() },

    /**
     * Whether [leaderboardItems] are online scores.
     */
    val isLeaderboardOnline: Boolean = false
) {

    companion object {

        /**
         * The play of the HUD editor on [beatmap].
         */
        fun hudEditor(beatmap: BeatmapInfo) = PlayRequest(
            beatmap = beatmap,
            mods = ModHashMap().apply { put(ModAutoplay::class) },
            isHUDEditor = true
        )

        /**
         * The play of the beatmap editor testing [tested], the beatmap edited from [beatmap].
         */
        fun editorTest(beatmap: BeatmapInfo, tested: Beatmap) = PlayRequest(
            beatmap = beatmap,
            mods = ModHashMap(),
            testedBeatmap = tested
        )
    }
}
