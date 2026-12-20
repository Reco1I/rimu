package com.osudroid.ui

import com.osudroid.BeatmapSelection
import com.osudroid.data.BeatmapInfo
import com.osudroid.settings.OsuSettings
import com.osudroid.skinning.SkinTextures
import com.reco1l.verktex.Platform
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.data.ScaleType
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.px
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.texture.Textures
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.CrossfadeSprite
import com.reco1l.verktex.ui.Transform
import com.reco1l.verktex.ui.animatableFloat
import com.reco1l.verktex.ui.animate
import com.reco1l.verktex.ui.transitionSlot
import com.reco1l.verktex.ui.clearTransforms
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.fadeTo
import com.reco1l.verktex.ui.shape.Box
import com.reco1l.verktex.time.FrameClock
import com.osudroid.OsuGame
import com.osudroid.ui.scenes.mainmenu.MainScene
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * The background of the whole game, the engine's ([Verktex.background]): the background of the
 * selected beatmap ([BeatmapSelection]), or the skin's `menu-background` without one or with safe
 * backgrounds, crossfading as the selection changes whatever scene is shown. Scenes don't draw
 * their own, they set how bright it is ([fadeBrightness]) and draw over it. The ones where the
 * selection changes keep it at full brightness and dim it with a box of their own, as song select
 * does: [CrossfadeSprite] multiplies the alpha into each of its sprites, so a crossfade under a
 * lowered brightness shows the old texture through the new one, brightening while it runs.
 *
 * It's dimmed by the alpha of [dimmedLayer], over the black of the window, rather than covered with
 * black, which would cost a fullscreen layer, and a fully dimmed background isn't drawn at all.
 *
 * It's blurred by the background blur setting ([OsuSettings.BackgroundBlur]) in every scene but the
 * main menu, by a layer over the dimmed one with a static [Background.Blur]: what's under it is
 * captured and blurred once, and again only while it changes (a crossfade, a change of brightness),
 * so a still blurred background costs one fullscreen texture more. The blur fades in and out with
 * the layer's alpha as scenes change, which doesn't capture it again.
 */
object BeatmapBackground : Container() {

    /**
     * How long the fade to another background takes by default, in seconds, see [crossfadeDuration].
     */
    const val CROSSFADE_DURATION = 0.35f

    /**
     * How long [fadeBrightness] takes by default, in seconds.
     */
    const val BRIGHTNESS_DURATION = 0.3f

    /**
     * How long the blur takes to fade in or out as scenes change, in seconds.
     */
    const val BLUR_DURATION = 0.3f

    /**
     * The blur radius of the full setting, as a fraction of the window's height.
     */
    private const val MAX_BLUR_RADIUS = 0.03f

    // Shown where there's no texture, or around one that doesn't fill the window. Black is what the
    // window is cleared to, it isn't drawn then: it would fill the whole window for nothing.
    private val fallback = Box().apply {
        width = fill()
        height = fill()
        color = Colors.Black
        isVisible = false
    }

    private val sprite = CrossfadeSprite().apply {
        width = fill()
        height = fill()
        scaleType = ScaleType.Crop
    }

    // What the brightness dims: the blur captures it dimmed, so the blur isn't dimmed again.
    private val content = Container().apply {
        width = fill()
        height = fill()
        +fallback
        +sprite
    }

    // Draws the content blurred over it, see the class's documentation.
    private val blurLayer = Container().apply {
        width = fill()
        height = fill()
        alpha = 0f
    }

    // The color the window shows where there's no texture, black by default, see fallbackColor.
    private var baseFallbackColor: Color3 = Colors.Black

    // The dim over the background, see fadeDim.
    private var dimColor: Color3 = Colors.Black
    private var dimAlpha = 0f
    private val dimFade = transitionSlot()
    private val dimAlphaProperty = animatableFloat({ dimAlpha }) {
        dimAlpha = it
        applyDim()
    }

    // The dim the blur was captured with, it's captured again when it changes.
    private var capturedDim: Color4? = null

    // The radius of the blur shown, in pixels, zero for none.
    private var blurRadius = 0f
    private var blur: Background.Blur? = null

    // Whether the blur is fading in or shown, as opposed to fading out or hidden.
    private var isBlurred = false

    // The brightness the blur was captured with, it's captured again when it changes.
    private var capturedBrightness = -1f

    // The capture is taken again until this time passes, while the content crossfades.
    private var changingUntil = TimeSource.Monotonic.markNow()

    // The background path shown or being loaded, null for the skin's.
    private var shownPath: String? = null
    private var isShown = false
    private var loadJob: Job? = null

    // The texture key the next background is loaded under. It alternates as the crossfade sprite
    // does, so the background still shown while fading isn't released.
    private var keyIndex = 0


    /**
     * How long the fade to the background of another selection takes, in seconds. The main menu
     * fades slower while it's shown.
     */
    var crossfadeDuration = CROSSFADE_DURATION

    /**
     * The color shown where there's no texture, or around one that doesn't fill the window, e.g.
     * the one of a beatmap's events. Black by default.
     */
    var fallbackColor: Color3
        get() = baseFallbackColor
        set(value) {
            baseFallbackColor = value
            applyDim()
            invalidateBlur()
        }

    /**
     * How much the background is dimmed, see [fadeDim].
     */
    val dim: Float
        get() = dimAlpha

    /**
     * What the background brightness dims, see [fadeBrightness]. Gameplay dims it through breaks.
     */
    val dimmedLayer: Component
        get() = content

    /**
     * How bright the background is, from 0 (black) to 1.
     */
    val brightness: Float
        get() = content.alpha


    init {
        width = fill()
        height = fill()
        +content
        +blurLayer
    }


    /**
     * Makes this the engine's background, which [com.osudroid.OsuGame.start] does: it shows the
     * selected beatmap's background, and follows the selection from then on.
     */
    fun install() {
        loadJob?.cancel()
        isShown = false
        shownPath = null

        // Its textures don't outlive the engine, the sprite may still have the ones of a previous start.
        sprite.crossfadeTo(null, 0f)
        content.alpha = 1f

        Verktex.background = Background.Component(this)

        BeatmapSelection.addListener(this) { show(it) }
        show(BeatmapSelection.beatmap, 0f)
    }

    /**
     * Fades to the background of [beatmap], or the skin's without it or with safe backgrounds, in
     * [duration] seconds. Nothing changes if it's the one shown. The texture is decoded off the
     * update thread, so a selection doesn't freeze the game.
     */
    fun show(beatmap: BeatmapInfo?, duration: Float = crossfadeDuration) {
        val path = beatmap?.backgroundPath?.takeUnless { Settings[OsuSettings.SafeBeatmapBackground] }

        if (isShown && path == shownPath) {
            return
        }
        isShown = true
        shownPath = path

        loadJob?.cancel()

        if (path == null) {
            Verktex.scheduleOnDraw { crossfadeTo(SkinTextures["menu-background"], duration) }
            return
        }

        loadJob = OsuGame.scope.launch {
            // Decoded at most as wide as the window: sampling a larger texture smaller misses the GPU's texture cache on
            // every pixel, without mipmaps. In a square box, so that an image narrower than the window, as most are, is
            // scaled to its width and still covers its height.
            val windowWidth = Verktex.graphics.window.windowWidth
            val source = Platform.provider.createTextureSource(path, true, windowWidth, windowWidth)

            Verktex.scheduleOnDraw {
                // A later selection may have been shown meanwhile.
                if (shownPath != path) {
                    return@scheduleOnDraw
                }
                val region = source?.let { Textures.store("backgrounds").load("background-$keyIndex", it) }
                crossfadeTo(region ?: SkinTextures["menu-background"], duration)
            }
        }
    }

    /**
     * Shows the background of the selection again, e.g. after the safe backgrounds setting or the
     * skin changed.
     */
    fun refresh() {
        isShown = false
        show(BeatmapSelection.beatmap)
    }

    private fun crossfadeTo(region: Texture.Region?, duration: Float) {
        sprite.crossfadeTo(region, duration)
        keyIndex = 1 - keyIndex
        applyDim()

        // A frame more than the fade, so its last frame is captured.
        changingUntil = TimeSource.Monotonic.markNow() + (duration + 0.05).toDouble().seconds
        invalidateBlur()
    }

    private fun invalidateBlur() {
        capturedBrightness = -1f
    }

    override fun onUpdate(clock: FrameClock) {
        super.onUpdate(clock)
        updateBlur()
    }

    private fun updateBlur() {
        val windowHeight = Verktex.graphics.window.windowHeight
        val radius = Settings[OsuSettings.BackgroundBlur] / 100f * MAX_BLUR_RADIUS * windowHeight

        // The radius of a blur can't change, one is made for another.
        if (radius != blurRadius) {
            blurRadius = radius
            blur = if (radius > 0f) Background.Blur(radius.px) else null
            blurLayer.background = blur ?: Background.None
        }

        val shouldBlur = radius > 0f && Verktex.scene !is MainScene

        if (shouldBlur != isBlurred) {
            isBlurred = shouldBlur
            blurLayer.clearTransforms()
            blurLayer.fadeTo(if (shouldBlur) 1f else 0f, BLUR_DURATION)
        }

        val blur = blur ?: return

        // A hidden layer isn't drawn and doesn't capture, it's captured again once it shows.
        if (blurLayer.alpha <= 0f || content.alpha <= 0f) {
            invalidateBlur()
            return
        }

        if (content.alpha != capturedBrightness || sprite.overlay != capturedDim || !changingUntil.hasPassedNow()) {
            capturedBrightness = content.alpha
            capturedDim = sprite.overlay
            blur.invalidate()
        }
    }

    /**
     * Fades a dim of [color] over the background to [alpha], from 0 (none) to 1 (the color alone), in
     * [duration] seconds: it looks as a box of that color over the background, e.g. song select's behind
     * its lists, but it's mixed into the background's own pixels instead of filling the window again. Unlike
     * [fadeBrightness] it's the same through a crossfade, and it's under the blur. A scene that dims it takes
     * the dim away as it's left, see [setDim].
     */
    fun fadeDim(color: Color3, alpha: Float, duration: Float = BRIGHTNESS_DURATION) {
        dimColor = color
        dimFade.run { animate(dimAlphaProperty, alpha, duration) }
    }

    /**
     * Sets how much the background is dimmed at once, stopping a [fadeDim].
     */
    fun setDim(alpha: Float) {
        dimFade.cancel()
        dimAlphaProperty.value = alpha
    }

    private fun applyDim() {
        sprite.overlay = if (dimAlpha > 0f) dimColor.alpha(dimAlpha) else Color4.Transparent

        // Without a texture the dim is over the fallback, which black stands for unless dimmed: the window is
        // cleared to black.
        val base = baseFallbackColor
        val dim = if (sprite.textureRegion == null) dimAlpha else 0f
        fallback.color = Color3(
            base.red + (dimColor.red - base.red) * dim,
            base.green + (dimColor.green - base.green) * dim,
            base.blue + (dimColor.blue - base.blue) * dim,
        )
        fallback.isVisible = fallback.color != Colors.Black
    }

    /**
     * Fades how bright the background is to [brightness], from 0 (black) to 1, in [duration]
     * seconds. Each scene sets the one it's drawn over when it's entered.
     */
    fun fadeBrightness(brightness: Float, duration: Float = BRIGHTNESS_DURATION): Transform {
        content.clearTransforms()
        return content.fadeTo(brightness, duration)
    }

    /**
     * Sets how bright the background is at once, stopping a [fadeBrightness], e.g. as gameplay
     * dims it every frame through a break.
     */
    fun setBrightness(brightness: Float) {
        content.clearTransforms()
        content.alpha = brightness
    }

    /**
     * The texture shown, or being faded to, null for none.
     */
    val textureRegion: Texture.Region?
        get() = sprite.textureRegion
}
