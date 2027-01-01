package com.osudroid.ui.scenes.editor

import com.osudroid.beatmaps.constants.SampleBank
import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.EditorTimingPoint
import com.osudroid.resources.Res.string
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.localization.formatString
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.Icon
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.RecyclableComponent
import com.reco1l.verktex.ui.container.RecyclerContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.icon
import com.reco1l.verktex.ui.shape.Box
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.textButton
import com.reco1l.verktex.ui.themed

/**
 * The control points of the beatmap edited, as its file has them: the timing changes and the points that change the slider
 * velocity, both with the hit sounds and the kiai from them on. The one selected is changed from the top bar.
 */
class ControlPointList(private val state: EditorState) : LinearContainer() {

    private var shownDocument: BeatmapDocument? = null

    private val list = RecyclerContainer<EditorTimingPoint, Row>().apply {
        width = fill()
        height = fill()
        spacing = 4f.dip
        // Rows scrolled past stay a while before they're recycled, over the buttons above.
        clipping = ClipMode.Bounds
        onCreateComponent = { Row() }
    }

    /**
     * What sets the tempo and the offset, by ear.
     */
    val timingPanel = TimingPanel(state)

    init {
        width = fill()
        height = fill()
        orientation = Orientation.Vertical
        spacing = themed { gap.sm }
        padding = themed { Padding(gap.sm) }

        linearContainer {
            spacing = themed { gap.sm }

            for (isTimingChange in listOf(true, false)) {
                textButton {
                    text = if (isTimingChange) string.editor_add_timing else string.editor_add_velocity
                    leadingIcon = faSolidIcon(FAIcon.Plus)
                    variant = Button.Variant.Soft
                    density = Button.Density.Small
                    onActionUp = { add(isTimingChange) }
                }
            }
        }
        +list
        +timingPanel
    }

    override fun onUpdate(clock: FrameClock) {
        val document = state.editor.document

        if (isVisible && document !== shownDocument) {
            if (document.timingPoints != shownDocument?.timingPoints) {
                list.data = document.timingPoints
            }
            shownDocument = document
        }
        super.onUpdate(clock)
    }

    // Adds a point at the editor's time, with the hit sounds and the effects of the one it follows, and selects it.
    private fun add(isTimingChange: Boolean) {
        val editor = state.editor
        val time = state.placementTime
        val id = editor.document.nextId

        editor.edit {
            val previous = timingPointAt(time)
            val timing = timingChangeAt(time)
            withTimingPoint(
                EditorTimingPoint(
                    id, time,
                    beatLength = if (isTimingChange) timing?.beatLength ?: DEFAULT_BEAT_LENGTH else -100 / (previous?.sliderVelocity ?: 1.0),
                    meter = timing?.meter ?: 4,
                    sampleBank = previous?.sampleBank ?: SampleBank.Normal,
                    sampleIndex = previous?.sampleIndex ?: 0,
                    volume = previous?.volume ?: 100,
                    isTimingChange = isTimingChange,
                    effects = previous?.effects ?: 0
                )
            )
        }
        editor.timingPoint.value = id
    }

    private inner class Row : RecyclableComponent<EditorTimingPoint>() {

        override val isRecyclable
            get() = true

        private val mark = Box().apply {
            width = 4f.dip
            height = 24f.dip
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
        }
        private val time = cell(110f)
        private val value = cell(170f)
        private val sounds = cell(150f)

        private lateinit var kiai: Icon

        private val button = Button().apply {
            width = fill()
            variant = Button.Variant.Ghost
            onActionUp = { boundData?.let(::select) }

            linearContainer {
                width = fill()
                spacing = 12f.dip
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft
                +mark
                +time
                +value
                +sounds
                kiai = icon {
                    iconCode = FAIcon.Fire
                    anchor = Anchor.CenterLeft
                    origin = Anchor.CenterLeft
                    color = EditorTimeline.KIAI_COLOR.rgb
                }
            }
        }

        init {
            width = fill()
            +button
        }

        private fun cell(size: Float) = Text().apply {
            width = size.dip
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
            fontSettings = themed { typography.caption }
            color = themed { palette.accent }
        }

        override fun onBind(data: EditorTimingPoint) {
            mark.color = (if (data.isTimingChange) EditorTimeline.TIMING_COLOR else EditorTimeline.VELOCITY_COLOR).rgb
            time.text = EditorBottomBar.formatTime(data.time)
            value.text =
                if (data.isTimingChange) formatString("%.2f BPM · %d/4", data.bpm, data.meter)
                else formatString("%.2fx", data.sliderVelocity)
            sounds.text = "${EditorPropertiesPanel.bankName(data.sampleBank)}${if (data.sampleIndex > 0) " ${data.sampleIndex}" else ""} · ${data.volume}%"
            kiai.isVisible = data.isKiai
        }

        override fun onUpdate(clock: FrameClock) {
            button.isSelected = boundData?.id == state.editor.timingPoint.value
            super.onUpdate(clock)
        }

        private fun select(point: EditorTimingPoint) {
            state.editor.timingPoint.value = point.id
            if (!state.clock.isPlaying) {
                state.clock.seek(point.time)
            }
        }
    }

    private companion object {
        const val DEFAULT_BEAT_LENGTH = 500.0
    }
}
