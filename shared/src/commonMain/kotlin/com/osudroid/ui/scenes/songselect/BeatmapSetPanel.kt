package com.osudroid.ui.scenes.songselect

import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Border
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.ScaleType
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.Logger
import com.osudroid.OsuGame
import com.osudroid.UpdateDispatcher
import com.osudroid.beatmaplisting.BeatmapStatusChecker
import com.osudroid.data.BeatmapInfo
import com.osudroid.data.BeatmapSetStatus
import com.osudroid.ui.BeatmapSetStatusBadges
import com.osudroid.ui.OsuColors
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.data.Shadow
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.px
import com.reco1l.verktex.data.wrap
import com.reco1l.verktex.graphics.BlendMode
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.texture.TextureReference
import com.reco1l.verktex.ui.animatableFloat
import com.reco1l.verktex.ui.animate
import com.reco1l.verktex.ui.transitionSlot
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.InteractionState
import com.reco1l.verktex.ui.fadeTo
import com.reco1l.verktex.ui.clearTransforms
import com.reco1l.verktex.ui.Sprite
import com.reco1l.verktex.ui.container.RecyclableComponent
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.ClickableContainer
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.LinearContainer.Orientation
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.shape.Box
import com.reco1l.verktex.ui.shape.box
import com.reco1l.verktex.ui.sprite
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.text
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.tan
import kotlin.random.*
import com.reco1l.verktex.ui.themed


class BeatmapSetPanel(val beatmapCarrousel: BeatmapCarrousel) : RecyclableComponent<BeatmapSetModel>(), IPanelContainer<BeatmapPanel> {

    override val isRecyclable: Boolean
        get() = !button.isPressed && !isExpanded && !isTransitioning


    /**
     * The component the carrousel scrolls to: the selected beatmap panel, or the button while none.
     */
    val scrollTarget: Component
        get() = selectedPanel ?: button


    /**
     * The currently selected beatmap panel.
     */
    override var selectedPanel: BeatmapPanel? = null
        set(value) {
            if (field != value) {
                field = value
                panelsContainer.frontChild = value

                if (beatmapCarrousel.selectedPanel == this) {
                    beatmapCarrousel.onBeatmapSelected?.invoke(value?.beatmapInfo)
                }

                panelsContainer.forEach { panel ->
                    panel as BeatmapPanel
                    if (panel != value) {
                        panel.collapse()
                    } else {
                        panel.expand()
                    }
                }

                if (value != null) {
                    beatmapCarrousel.scrollToSelectedPanel(instant = false)
                }
            }
        }

    /**
     * Whether the panel is expanded or not.
     */
    var isExpanded = false
        private set(value) {
            if (field != value) {
                field = value
                animateExpansion(value)
            }
        }


    /**
     * The container for the beatmap panels.
     */
    lateinit var panelsContainer: LinearContainer

    /**
     * The button itself.
     */
    lateinit var button: ClickableContainer


    /**
     * The horizontal offset of the button given by the curve of the [beatmapCarrousel].
     */
    var curveOffset = 0f
        set(value) {
            field = value
            updateTranslation()
        }


    private var isTransitioning = false

    /**
     * Whether the panel is expanding or collapsing: the place of its difficulties still changes.
     */
    val isExpanding
        get() = isTransitioning

    private var buttonExtraWidth = 0f
    private var buttonGlow = 0f
    private var panelsExpansion = 0f

    private lateinit var content: LinearContainer
    private lateinit var cover: Sprite

    // What the cover hides once it's opaque, see setCoverOpaque.
    private lateinit var coverSurface: Component
    private lateinit var coverDim: Component
    private var isCoverOpaque = false

    // The background the cover shows, null without one.
    private var coverPath: String? = null
    private lateinit var titleText: Text
    private lateinit var artistText: Text
    private lateinit var statusBadges: BeatmapSetStatusBadges
    private var statusJob: Job? = null
    private lateinit var difficultyIndicators: LinearContainer


    init {
        width = fill()

        linearContainer {
            orientation = Orientation.Vertical
            width = fill()

            button = SetButton().apply {
                width = fill()
                anchor = Anchor.TopRight
                origin = Anchor.TopRight
                onActionLongPress = { beatmapCarrousel.onBeatmapSetLongPress?.invoke(this@BeatmapSetPanel) }
                onActionUp = { select() }
                radius = PANEL_RADIUS
                shadow = panelShadow(0f)
                skewX = BeatmapCarrousel.SHEAR

                // The cover is the button's background, laid out to its size: as a child, the texture's size would
                // count in the button's own. The surface shows without a cover, and under one fading in: it's opaque,
                // the panel covers the edge of the one above.
                background = Background.Component(Container().apply {
                    coverSurface = box {
                        width = fill()
                        height = fill()
                        color = themed { palette.surfaceRaised }
                    }

                    cover = sprite {
                        width = fill()
                        height = fill()
                        scaleType = ScaleType.Crop
                        // Upright, and larger so it still reaches the corners of the panel.
                        skewX = -BeatmapCarrousel.SHEAR
                        scaleX = COVER_SCALE
                        scaleY = COVER_SCALE
                    }

                    coverDim = box {
                        width = fill()
                        height = fill()
                        color = Colors.Black
                        alpha = COVER_DIM
                    }
                })

                // The highlight of a button, over the cover, which hides the button's own background.
                val highlight = box {
                    width = fill()
                    height = fill()
                    color = themed { palette.accent }
                    alpha = 0f
                    radius = PANEL_RADIUS
                }

                interaction.onStateChange = { state ->
                    val style = Verktex.theme.highlightStyle
                    val target = when (state) {
                        InteractionState.Hovered -> style.hoveredAlpha
                        InteractionState.Pressed -> style.pressedAlpha
                        else -> 0f
                    }
                    highlight.fadeTo(target, style.duration, Easing.OutQuint)
                }

                content = linearContainer {
                    orientation = Orientation.Vertical
                    width = fill()
                    padding = contentPadding(0f)
                    spacing = 2f.dip

                    linearContainer {
                        orientation = Orientation.Vertical
                        width = fill()

                        // Each line is skewed back around itself, so they start along the edge of the panel.
                        artistText = text {
                            skewX = -BeatmapCarrousel.SHEAR
                            text = "Unknown"
                            fontSettings = themed { typography.caption }
                            fontSize = themed { typography.caption.size }
                            color = themed { palette.contentSecondary }
                        }

                        titleText = text {
                            skewX = -BeatmapCarrousel.SHEAR
                            color = themed { palette.accent }
                            text = "Unknown"
                            fontSettings = themed { typography.h3 }
                            fontSize = themed { typography.body.size }
                        }
                    }

                    linearContainer {
                        orientation = Orientation.Horizontal
                        spacing = 6f.dip
                        skewX = -BeatmapCarrousel.SHEAR
                        padding = Padding(0f.dip, 2f.dip)

                        statusBadges = BeatmapSetStatusBadges(isCompact = true)
                        +statusBadges

                        // A line for each difficulty, from the easiest. As tall as the badges, so the panel's
                        // height doesn't change as they show.
                        difficultyIndicators = linearContainer {
                            height = BeatmapSetStatusBadges.COMPACT_HEIGHT
                            orientation = Orientation.Horizontal
                            spacing = 2f.dip
                        }
                    }
                }
            }
            +button

            panelsContainer = linearContainer {
                orientation = Orientation.Vertical
                width = fill()
                height = wrap(0f)
                alpha = 0f
                spacing = DIFFICULTY_SPACING.dip
                // The gap below the button, which grows with the expansion.
                padding = Padding(top = DIFFICULTY_SPACING.dip)
            }
        }
    }


    override fun onBind(data: BeatmapSetModel) {
        titleText.text = data.beatmapSetInfo.beatmaps.getOrNull(0)?.titleText ?: "Unknown"
        val firstBeatmap = data.beatmapSetInfo.beatmaps.getOrNull(0)
        val artist = firstBeatmap?.artistText ?: "Unknown"
        val creator = firstBeatmap?.creator ?: "Unknown"

        artistText.text = if (data.isDifficulty && firstBeatmap != null) "$artist · ${firstBeatmap.version} · ${firstBeatmap.creator}" else "$artist · $creator"
        acquireCover(data)
        acquireStatus()

        difficultyIndicators.clearChildren()
        data.beatmapSetInfo.beatmaps.sortedBy { it.getStarRating() }.forEach { beatmap ->
            difficultyIndicators += Box().apply {
                width = 4f.dip
                // Shorter than the badges: as tall, they look taller.
                height = 12f.dip
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft
                radius = CornerRadius(2f.dip)
                color = OsuColors.getStarRatingColorOnDark(beatmap.getStarRating().toDouble())
            }
        }

        beatmapCarrousel.entrance.onBind(this)
    }


    fun select(beatmapIndex: Int = 0) {
        beatmapCarrousel.selectedPanel = this
        selectedPanel = panelsContainer[beatmapIndex.coerceIn(0, panelsContainer.childCount - 1)] as BeatmapPanel
    }

    /**
     * Selects the panel of the given beatmap, or the first one if it isn't in this set.
     */
    fun select(beatmapInfo: BeatmapInfo) {
        beatmapCarrousel.selectedPanel = this
        selectedPanel = panelsContainer.firstOrNull { (it as BeatmapPanel).beatmapInfo.isSameFile(beatmapInfo) } as? BeatmapPanel
            ?: panelsContainer.firstOrNull() as? BeatmapPanel
    }

    fun selectRandom() {
        beatmapCarrousel.selectedPanel = this
        selectedPanel = panelsContainer[Random.nextInt(panelsContainer.childCount)] as BeatmapPanel
    }


    override fun onUpdate(clock: FrameClock) {
        // The overhang of the carrousel can change while scrolling.
        updateTranslation()
        super.onUpdate(clock)
    }

    private val expansion = transitionSlot()

    private val buttonExtraWidthProperty = animatableFloat({ buttonExtraWidth }, {
        buttonExtraWidth = it
        updateTranslation()
    })

    // The border and the shadow of the button, light added over what's behind, and the space that keeps it apart from
    // its neighbors.
    private val buttonGlowProperty = animatableFloat({ buttonGlow }, {
        buttonGlow = it
        button.border = glowBorder(it)
        button.shadow = panelShadow(it)
        content.padding = contentPadding(it)

        val margin = (it * (OVERLAP + EXPANDED_GAP)).dip
        padding = Padding(top = margin, bottom = margin)
    })

    // A fraction of the height of the content, measuring it with a fixed height would limit the panels to that height.
    private val panelsExpansionProperty = animatableFloat({ panelsExpansion }, {
        panelsExpansion = it
        panelsContainer.height = wrap(it)
    })

    private val panelsAlphaProperty = animatableFloat({ panelsContainer.alpha }, { panelsContainer.alpha = it })

    private fun animateExpansion(expanded: Boolean) {
        val target = if (expanded) 1f else 0f

        isTransitioning = true

        expansion.run {
            animate(buttonExtraWidthProperty, if (expanded) EXPANDED_EXTRA_WIDTH.dip.toPixels() else 0f, EXPANSION_DURATION, Easing.OutQuint)
            animate(buttonGlowProperty, target, EXPANSION_DURATION, Easing.OutQuint)
            animate(panelsAlphaProperty, target, EXPANSION_DURATION, Easing.OutQuint)
            animate(panelsExpansionProperty, target, EXPANSION_DURATION, Easing.OutQuint).after {
                isTransitioning = false

                if (!isExpanded) {
                    panelsContainer.clearChildren()
                }
            }
        }
    }

    fun expand() {
        val data = boundData

        if (data == null) {
            Logger.w("BeatmapSetPanel", "Cannot expand panel without bound data!")
            return
        }

        if (!isExpanded) {
            isExpanded = true

            // The difficulties of a collapse that didn't finish yet.
            panelsContainer.clearChildren()

            data.beatmapSetInfo.beatmaps.sortedBy { it.getStarRating() }.forEachIndexed { index, beatmap ->
                panelsContainer += BeatmapPanel(this@BeatmapSetPanel, beatmap).apply {
                    playEntrance(index * DIFFICULTY_STAGGER)
                }
            }
        }
    }

    fun collapse() {
        if (isExpanded) {
            isExpanded = false
            selectedPanel = null
        }
    }


    // Wider than the carrousel, so the panels popping out to the left still go past the screen.
    override fun adjustParentConstraints(constraints: LayoutConstraints): LayoutConstraints {
        val overflow = OVERFLOW.dip.toPixels()

        return constraints.copy(
            minWidth = constraints.minWidth + overflow,
            maxWidth = constraints.maxWidth + overflow
        )
    }

    private fun updateTranslation() {
        button.translationX = (curveOffset + beatmapCarrousel.panelOverhang - buttonExtraWidth).px
    }


    // The cover loaded after the panel was bound to it, faded in. A panel bound to another set meanwhile released it.
    private val onCoverLoaded: (TextureReference?) -> Unit = { texture ->
        if (texture != null) {
            cover.texture = texture
            cover.alpha = 0f
            setCoverOpaque(false)
            cover.fadeTo(1f, COVER_FADE_DURATION, Easing.OutQuad).after { setCoverOpaque(true) }
        }
    }

    private fun acquireCover(data: BeatmapSetModel) {
        val path = data.beatmapSetInfo.beatmaps.getOrNull(0)?.backgroundPath?.takeIf { SongSelectCovers.isEnabled } ?: return
        coverPath = path

        val texture = SongSelectCovers.acquire(path, onCoverLoaded)
        if (texture != null) {
            cover.texture = texture
            cover.alpha = 1f
            setCoverOpaque(true)
        }
    }

    // An opaque cover hides the surface under it, and is darkened by its own color rather than by the
    // black box over it: the same pixels, without filling the panel twice more.
    private fun setCoverOpaque(opaque: Boolean) {
        if (opaque == isCoverOpaque) return
        isCoverOpaque = opaque
        coverSurface.isVisible = !opaque
        coverDim.isVisible = !opaque
        cover.color = if (opaque) COVER_TINT else Colors.White
    }

    /**
     * Stops showing the cover, releasing it.
     */
    fun releaseCover() {
        coverPath?.let { SongSelectCovers.release(it, onCoverLoaded) }
        coverPath = null
        cover.texture = null
        cover.clearTransforms()
        cover.alpha = 0f
        setCoverOpaque(false)
    }

    /**
     * Shows the cover again, after it was released or the settings changed.
     */
    fun refreshCover() {
        releaseCover()
        boundData?.let(::acquireCover)
    }


    /**
     * Shows the ranked status of the set, once it's known.
     */
    fun acquireStatus() {
        releaseStatus()

        val beatmaps = boundData?.beatmapSetInfo?.beatmaps ?: return
        val checker = BeatmapStatusChecker.shared
        statusBadges.status = BeatmapSetStatus.of(beatmaps, checker.known(beatmaps))

        statusJob = OsuGame.scope.launch {
            checker.statusesOf(beatmaps).collect { statuses ->
                withContext(UpdateDispatcher) { statusBadges.status = BeatmapSetStatus.of(beatmaps, statuses) }
            }
        }
    }

    /**
     * Stops showing the status, nor waiting for it.
     */
    fun releaseStatus() {
        statusJob?.cancel()
        statusJob = null
        statusBadges.status = null
    }


    override fun onRecycle() {
        releaseCover()
        releaseStatus()
        isExpanded = false
        selectedPanel = null

        // Collapsed at once: the next beatmap set must not show the difficulties of this one, even for a frame.
        expansion.cancel()
        isTransitioning = false
        panelsContainer.clearChildren()
        panelsAlphaProperty.value = 0f
        panelsExpansionProperty.value = 0f
        buttonExtraWidthProperty.value = 0f
        buttonGlowProperty.value = 0f

        beatmapCarrousel.entrance.onRecycle(this)
    }


    // Whole pixels tall, so the panels below it are at whole pixels and their borders are sharp.
    private class SetButton : ClickableContainer() {
        override fun onMeasure(parentConstraints: LayoutConstraints, contentConstraints: LayoutConstraints): Vec2 {
            val size = super.onMeasure(parentConstraints, contentConstraints)
            return Vec2(size.x, ceil(size.y))
        }
    }

    companion object {

        /**
         * How much wider the panels are than the carrousel, more than the selected ones are moved
         * to the left.
         */
        const val OVERFLOW = 128f

        /**
         * The corners of the panels, of the sets and of their difficulties. The skew sharpens the bottom left and the
         * top right ones and softens the others, so those have a larger radius to look as round.
         */
        val PANEL_RADIUS = run {
            val skew = abs(BeatmapCarrousel.SHEAR)
            fun halfAngleTan(degrees: Float) = tan(degrees / 2f * PI.toFloat() / 180f)
            val sharpened = CORNER_RADIUS * halfAngleTan(90f + skew) / halfAngleTan(90f - skew)

            CornerRadius(topLeft = CORNER_RADIUS.dip, topRight = sharpened.dip, bottomRight = CORNER_RADIUS.dip, bottomLeft = sharpened.dip)
        }

        // The radius of the top left corner, in dip.
        private const val CORNER_RADIUS = 8f

        /**
         * How much the panel of each set covers the one above it, in dip.
         */
        const val OVERLAP = 10f

        /**
         * The space between the expanded set, which overlaps none, and its neighbors, in dip.
         */
        const val EXPANDED_GAP = 6f

        // The space between the difficulties of a set, which don't overlap, and above the first one.
        private const val DIFFICULTY_SPACING = 2f

        // The next panel covers the bottom of a collapsed one, whose content stays out of it.
        private fun contentPadding(progress: Float) =
            Padding(left = 10f.dip, top = 8f.dip, right = 10f.dip, bottom = (8f + COVERED_PADDING * (1f - progress)).dip)

        private const val COVERED_PADDING = 6f

        /**
         * The border of an expanded panel, shown as much as [progress].
         */
        fun glowBorder(progress: Float) =
            if (progress > 0f) Border(1f.dip, Verktex.theme.palette.accent.alpha(progress), BlendMode.Additive) else Border.None

        /**
         * The shadow of an expanded panel, shown as much as [progress].
         */
        fun glowShadow(progress: Float) =
            if (progress > 0f) Shadow(Verktex.theme.palette.accent.alpha(GLOW_ALPHA * progress), blur = GLOW_BLUR.dip, cutout = true, blendMode = BlendMode.Additive) else Shadow.None

        // The shadow of a set: while collapsed, a small dark one over the panel above, which tells them apart where they
        // overlap. It fades out before the glow fades in.
        private fun panelShadow(progress: Float): Shadow {
            if (progress >= GLOW_START) {
                return glowShadow((progress - GLOW_START) / (1f - GLOW_START))
            }
            val alpha = OVERLAP_SHADOW_ALPHA * (1f - progress / GLOW_START)
            return Shadow(Color4.Black.alpha(alpha), blur = OVERLAP_SHADOW_BLUR.dip, cutout = true)
        }

        private const val EXPANDED_EXTRA_WIDTH = 48f
        private const val GLOW_ALPHA = 0.25f
        private const val GLOW_BLUR = 24f
        private const val OVERLAP_SHADOW_ALPHA = 0.12f
        private const val OVERLAP_SHADOW_BLUR = 8f

        // How expanded a panel is when its dark shadow gives its place to the glow.
        private const val GLOW_START = 0.2f
        private const val EXPANSION_DURATION = 0.25f
        private const val COVER_FADE_DURATION = 0.2f

        // How much the black box over the cover darkens it, and the color an opaque cover takes instead.
        private const val COVER_DIM = 0.6f
        private const val COVER_SCALE = 1.06f
        private val COVER_TINT = Color3(1f - COVER_DIM, 1f - COVER_DIM, 1f - COVER_DIM)

        /**
         * The delay between the entrances of the difficulties as the set expands, in seconds.
         */
        private const val DIFFICULTY_STAGGER = 0.03f
    }
}
