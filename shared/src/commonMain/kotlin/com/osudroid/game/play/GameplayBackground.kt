package com.osudroid.game.play

import com.osudroid.game.loading.LoadedPlay
import com.osudroid.math.Interpolation
import com.osudroid.settings.OsuSettings
import com.osudroid.ui.BeatmapBackground
import com.osudroid.ui.game.BreakOverlay
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Border
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.clearTransforms
import com.reco1l.verktex.ui.container.Container
import kotlinx.coroutines.Job

/**
 * What an attempt shows behind its playfield: the game's background, which shows the beatmap's, or the beatmap's
 * [video] over it, dimmed by the background brightness and by the breaks, and the border of a playfield made smaller.
 *
 * @param tree The scene of the attempt, whose background layer shows the video.
 */
class GameplayBackground(private val loaded: LoadedPlay, private val tree: PlayerTree) {

    /**
     * The video of the beatmap, shown over the game's background once it's loaded.
     */
    val video = VideoController(onReady = ::apply)

    /**
     * The break animator, which dims what's shown here during breaks. Null before the scene is built.
     */
    var breakAnimator: BreakOverlay? = null

    // The border of the playfield, shown when it's made smaller.
    private var border: Container? = null

    // What the background brightness and the breaks dim: the game's background, or the layer of the video over it.
    private var dimmed: Component = BeatmapBackground.dimmedLayer

    /**
     * Shows the beatmap's background and starts loading its video, as the attempt is prepared.
     */
    fun load() {
        removeBorder()
        video.release()
        applyFallbackColor()
        loadVideo()
    }

    /**
     * Loads the video of the beatmap, or releases it, as the settings changed.
     */
    fun loadVideo() {
        video.load(loaded.beatmapInfo, loaded.playableBeatmap)
    }

    /**
     * Takes the job loading the video, to stop it with the loading of the play.
     */
    fun takeVideoLoadingJob(): Job? = video.takeLoadingJob()

    /**
     * Shows the game's background in the color of the beatmap's events where it has no texture, as the attempt's
     * scene shows.
     */
    fun applyFallbackColor() {
        BeatmapBackground.fallbackColor = loaded.playableBeatmap.events.backgroundColor?.rgb ?: Colors.Black
    }

    /**
     * Shows the game's background as everywhere else, as the attempt's scene is left.
     */
    fun resetFallbackColor() {
        BeatmapBackground.fallbackColor = Colors.Black
    }

    /**
     * Lays out what's shown, the video once it knows its size, and dims it by the background brightness. Called as
     * the attempt starts, as the window is resized and as the video is ready.
     */
    fun apply() {
        // The video exists but doesn't know its size yet: it calls this again once it does.
        val loadedVideo = video.video

        if (loadedVideo != null && (loadedVideo.videoWidth == 0 || loadedVideo.videoHeight == 0)) {
            return
        }

        // Read from the settings rather than the scene, to follow the brightness slider.
        val brightness = OsuSettings.backgroundBrightness

        if (border == null && Settings[OsuSettings.DisplayPlayfieldBorder] && OsuSettings.playfieldSize < 1f) {
            val border = Container().apply {
                anchor = Anchor.Center
                origin = Anchor.Center
                this.border = Border(Dimension.Fixed.Pixels(5f), Color4.White)
                alpha = Interpolation.linear(0.2f, 0.8f, brightness)
                width = Dimension.FillAvailable
                height = Dimension.FillAvailable
            }

            tree.playfield.add(0, border)
            this.border = border
        }

        val backgroundLayer = tree.backgroundLayer
        backgroundLayer.clearChildren()

        // The beatmap's background is the game's, a video is shown over it, which hides it.
        val shownVideo = video.shown

        if (shownVideo != null) {
            val videoWidth = shownVideo.videoWidth.toFloat()
            val videoHeight = shownVideo.videoHeight.toFloat()

            if (videoWidth > 0f && videoHeight > 0f) {
                // Fit in the window through the size instead of the scale, the size is relative to its parent.
                val factor = tree.root.bounds.width / videoWidth

                shownVideo.anchor = Anchor.Center
                shownVideo.origin = Anchor.Center
                shownVideo.setSize(videoWidth * factor, videoHeight * factor)
            }

            backgroundLayer += shownVideo
            BeatmapBackground.setBrightness(0f)
            dimmed = backgroundLayer
        } else {
            dimmed = BeatmapBackground.dimmedLayer
        }

        // Dimmed by fading it over the black of the window rather than covering it with black, which costs a
        // fullscreen layer to the GPU, and a fully dimmed background isn't drawn at all.
        BeatmapBackground.dimmedLayer.clearTransforms()
        dimmed.alpha = brightness

        breakAnimator?.let {
            it.setDimBrightness(brightness)
            it.setDimmedLayer(dimmed)
        }
    }

    /**
     * Dims the background to [brightness], as the replay controls change it, the breaks lighting it as they do.
     */
    fun setBrightness(brightness: Float) {
        val breakAnimator = breakAnimator
        breakAnimator?.setDimBrightness(brightness)

        // A break shows it brighter, it's dimmed to this once it ends.
        if (breakAnimator?.isBreak() != true) {
            dimmed.alpha = brightness
        }
    }

    /**
     * Takes the border of the playfield away, as the attempt ends.
     */
    fun removeBorder() {
        border?.removeSelf()
        border = null
    }
}
