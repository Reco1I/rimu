package com.osudroid.debug

import com.osudroid.BeatmapSelection
import com.osudroid.OsuGame
import com.osudroid.UpdateDispatcher
import com.osudroid.game.play.Player
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.osudroid.game.play.PlayerLoader
import com.osudroid.game.loading.PlayRequest
import com.osudroid.mods.ModAutoplay
import com.osudroid.utils.ModHashMap
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import kotlin.jvm.JvmStatic
import com.osudroid.library.LibraryManager

/**
 * TEMPORARY: starts a beatmap right after the game loads, skipping the menus, to test gameplay
 * without navigating the UI. Only in debug builds. Remove once gameplay on Verktex is stable.
 *
 * Each host passes it what it was started with:
 *
 * ```
 * adb shell am start -S -n com.reco1l.rimu.debug/com.osudroid.android.MainActivity \
 *     --es quickplay "abracadabra normal" [--ez autoplay false]
 *
 * ./gradlew :desktopApp:run --args="--quickplay 'abracadabra normal' [--no-autoplay] [--seek 60,30,60]"
 * ```
 *
 * With seeks, the replay (Autoplay's) is paused once it starts, then seeked to each time in turn, in seconds, the
 * state of its rules logged once each seek ends: a seek back should leave what playing forward left.
 */
object QuickPlay {

    private const val TAG = "QuickPlay"


    /**
     * Starts the beatmap that matches [query]: every word of it against "artist - title [version]",
     * ignoring case. Empty, it plays the selected beatmap or the first one of the library.
     *
     * @param autoplay Whether it's played with autoplay.
     * @param seeks The times to seek the replay to in turn, in seconds, once it starts.
     * @return Whether a beatmap was started.
     */
    @JvmStatic
    @JvmOverloads
    fun start(query: String, autoplay: Boolean, seeks: List<Float> = emptyList()): Boolean {
        if (!Platform.application.isDebug) {
            return false
        }

        val beatmaps = LibraryManager.getLibrary().flatMap { it.beatmaps }
        val words = query.lowercase().split(' ').filter { it.isNotBlank() }

        val beatmap = if (words.isEmpty()) {
            BeatmapSelection.beatmap ?: beatmaps.firstOrNull()
        } else {
            beatmaps.firstOrNull { beatmap ->
                val name = "${beatmap.artist} - ${beatmap.title} [${beatmap.version}]".lowercase()
                words.all { it in name }
            }
        }

        if (beatmap == null) {
            Logger.w(TAG, "No beatmap matches \"$query\"")
            return false
        }

        val mods = ModHashMap()
        if (autoplay) {
            mods.put(ModAutoplay::class)
        }

        Logger.i(TAG, "Playing ${beatmap.artist} - ${beatmap.title} [${beatmap.version}] with ${mods.values}")

        BeatmapSelection.beatmap = beatmap
        val loader = PlayerLoader()
        loader.start(PlayRequest(beatmap, mods))

        if (seeks.isNotEmpty()) {
            seekInTurn(loader, seeks)
        }
        return true
    }

    private fun seekInTurn(loader: PlayerLoader, seeks: List<Float>) = OsuGame.scope.launch {
        suspend fun <T> onUpdate(block: () -> T) = withContext(UpdateDispatcher) { block() }

        var player: Player? = null
        while (player == null) {
            delay(100)
            player = onUpdate { loader.player?.takeIf { it.isRunning && it.elapsedTime > 0f } }
        }

        onUpdate { player.replayControls?.pausePlayback() }

        for (time in seeks) {
            onUpdate { player.seekTo(time) }

            while (onUpdate { player.isSeeking }) {
                delay(50)
            }

            onUpdate { Logger.i(TAG, "Seeked to $time: ${player.describeRules()}") }
        }
    }
}
