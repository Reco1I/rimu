package com.osudroid.game.play.components

import com.osudroid.game.play.PlayerTree
import com.osudroid.ui.game.overlays.BreakOverlay
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.Color3
import com.osudroid.game.loading.LoadedPlay
import com.osudroid.math.Interpolation
import com.osudroid.settings.OsuSettings
import com.osudroid.ui.BeatmapBackground
import com.osudroid.storyboard.Storyboard
import com.osudroid.ui.storyboard.DrawableStoryboard
import com.reco1l.verktex.ui.Proxy
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Border
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.clearTransforms
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.data.ScaleType
import com.reco1l.verktex.data.Vec2
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Job

/**
 * What an attempt shows behind its playfield: the game's background, which shows the beatmap's, the beatmap's [video]
 * and its [storyboard] over it, dimmed by the background brightness and by the breaks, and the border of a playfield
 * made smaller.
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

    /**
     * The storyboard of the beatmap, null when it has none or it isn't shown.
     */
    var storyboard: DrawableStoryboard? = null
        private set

    // What the background brightness and the breaks dim: the game's background, the layer of the video and the
    // storyboard over it, or both.
    private var dimmed: List<Component> = listOf(BeatmapBackground.dimmedLayer)

    /**
     * Shows the beatmap's background and starts loading its video, as the attempt is prepared.
     */
    fun load() {
        removeBorder()
        video.release()
        applyFallbackColor()
        loadVideo()
        loadStoryboard()
    }

    /**
     * Makes the storyboard again, or takes it away, as the settings changed, and dims it as the rest.
     */
    fun reloadStoryboard() {
        if (showsStoryboard == (storyboard != null)) {
            return
        }
        loadStoryboard()
        apply()
    }

    /**
     * Whether the storyboard would be shown, as osu!lazer's DimmableStoryboard shows it: when it's enabled and drawn,
     * unless the background is fully dimmed and it has nothing over the playfield.
     */
    private val showsStoryboard: Boolean
        get() {
            val model = loaded.storyboard ?: return false
            if (loaded.storyboardResources?.isLoaded != true || !Settings[OsuSettings.EnableStoryboard] || !model.hasDrawable) {
                return false
            }
            return OsuSettings.backgroundBrightness > 0.02f || model.getLayer(Storyboard.OVERLAY).elements.any { it.isDrawable }
        }

    // Makes the storyboard of the beatmap, when it has one and it would be seen, as osu!lazer's DimmableStoryboard
    // shows it: unless the background is fully dimmed and it has nothing over the playfield.
    private fun loadStoryboard() {
        storyboard?.let {
            tree.storyboardLayer -= it
            tree.storyboardOverlayLayer.clearChildren()
        }
        storyboard = null

        if (!showsStoryboard) {
            return
        }
        val model = loaded.storyboard!!
        val textures = loaded.storyboardResources!!

        val storyboard = DrawableStoryboard(model, textures)
        storyboard.playfieldToScene = tree.objectPlayfield::toScene
        tree.storyboardLayer += storyboard
        tree.storyboardOverlayLayer += Proxy(storyboard.overlayLayer)
        this.storyboard = storyboard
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
                width = fill()
                height = fill()
            }

            tree.playfield.add(0, border)
            this.border = border
        }

        val videoLayer = tree.videoLayer
        videoLayer.clearChildren()

        // The beatmap's background is the game's, cropped to fill the window. A video and the storyboard are fit in the
        // window's height over it, so it shows at their sides in a wider window, as in osu!lazer. The storyboard hides
        // it when it shows the same image.
        val shownVideo = video.shown
        val storyboard = storyboard

        if (shownVideo != null) {
            val videoWidth = shownVideo.videoWidth.toFloat()
            val videoHeight = shownVideo.videoHeight.toFloat()

            if (videoWidth > 0f && videoHeight > 0f) {
                val window = tree.root.bounds
                val size = videoSize(videoWidth, videoHeight, window.width, window.height, loaded.storyboard?.isWidescreen != false)

                shownVideo.anchor = Anchor.Center
                shownVideo.origin = Anchor.Center
                shownVideo.scaleType = ScaleType.Crop
                shownVideo.setSize(size.x, size.y)
            }

            videoLayer += shownVideo
        }

        val replacesBackground = storyboard != null &&
            loaded.storyboard!!.replacesBackground(loaded.playableBeatmap.events.backgroundFilename)

        dimmed = when {
            replacesBackground -> {
                BeatmapBackground.setBrightness(0f)
                listOf(tree.backgroundLayer)
            }
            storyboard != null || shownVideo != null -> listOf(BeatmapBackground.dimmedLayer, tree.backgroundLayer)
            else -> listOf(BeatmapBackground.dimmedLayer)
        }

        BeatmapBackground.dimmedLayer.clearTransforms()
        dim(brightness)

        breakAnimator?.let {
            it.setDimBrightness(brightness)
            it.setDim(::dim)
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
            dim(brightness)
        }
    }

    // Dims what's shown to [brightness]. The game's background is faded over the black of the window rather than
    // covered with black, which costs a fullscreen layer to the GPU, and a fully dimmed background isn't drawn at all.
    // The video and the storyboard are darkened by their color instead, as osu!lazer dims them: faded, what they draw
    // opaque (a storyboard's black bars) would show what's under it.
    private fun dim(brightness: Float) {
        for (layer in dimmed) {
            if (layer === tree.backgroundLayer) {
                layer.color = Color3(brightness, brightness, brightness)
                layer.alpha = 1f
            } else {
                layer.alpha = brightness
            }
        }
    }

    /**
     * Takes the border of the playfield away, as the attempt ends.
     */
    fun removeBorder() {
        border?.removeSelf()
        border = null
    }

    companion object {

        /**
         * The size a video is shown at in a window, as osu!lazer sizes it: filling the storyboard's box, as tall as the
         * window and 16:9, or 4:3 under a storyboard that isn't widescreen ([isWidescreen]). What's out of the window is
         * cropped, the video keeping its proportions.
         */
        internal fun videoSize(videoWidth: Float, videoHeight: Float, windowWidth: Float, windowHeight: Float, isWidescreen: Boolean): Vec2 {
            val boxWidth = windowHeight * (if (isWidescreen) 16f / 9f else 4f / 3f)
            val factor = max(boxWidth / videoWidth, windowHeight / videoHeight)

            return Vec2(min(videoWidth * factor, windowWidth), min(videoHeight * factor, windowHeight))
        }
    }
}
