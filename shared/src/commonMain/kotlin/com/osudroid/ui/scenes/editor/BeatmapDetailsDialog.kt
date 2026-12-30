package com.osudroid.ui.scenes.editor

import com.osudroid.editor.document.DocumentSection
import com.osudroid.editor.document.formatNumber
import com.osudroid.resources.Res.string
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.px
import com.reco1l.verktex.localization.formatString
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.ScrollableContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.dialog.Dialog
import com.reco1l.verktex.ui.form.FormInput
import com.reco1l.verktex.ui.form.FormSeekBar
import com.reco1l.verktex.ui.themed
import kotlin.math.roundToInt

/**
 * The metadata and the difficulty settings of the beatmap edited. Closing it keeps what was changed, as one change to undo.
 */
class BeatmapDetailsDialog(private val state: EditorState) : Dialog<ScrollableContainer>(
    ScrollableContainer().apply {
        width = fill()
        clipping = ClipMode.Bounds
        scrollAxes = Axis.Y
    }
) {

    private val editor
        get() = state.editor

    init {
        title = string.editor_details
        card.width = fill(0.7f)

        innerContent.linearContainer {
            orientation = LinearContainer.Orientation.Vertical
            width = fill()
            padding = themed { Padding(gap.lg) }
            spacing = themed { gap.md }

            input("Title", string.editor_title_romanized)
            input("TitleUnicode", string.editor_title)
            input("Artist", string.editor_artist_romanized)
            input("ArtistUnicode", string.editor_artist)
            input("Creator", string.editor_creator)
            input("Version", string.editor_difficulty_name)
            input("Source", string.editor_source)
            input("Tags", string.editor_tags)

            slider("CircleSize", string.editor_circle_size, 5f, 0f, 10f, 0.1f)
            // A beatmap without it takes the overall difficulty's.
            slider("ApproachRate", string.editor_approach_rate, difficulty("OverallDifficulty") ?: 5f, 0f, 10f, 0.1f)
            slider("OverallDifficulty", string.editor_overall_difficulty, 5f, 0f, 10f, 0.1f)
            slider("HPDrainRate", string.editor_hp_drain, 5f, 0f, 10f, 0.1f)
            slider("SliderMultiplier", string.editor_slider_multiplier, 1.4f, 0.4f, 3.6f, 0.1f)
            slider("SliderTickRate", string.editor_tick_rate, 1f, 0.5f, 4f, 0.5f)
        }

        addButton {
            text = string.editor_set_preview_time
            onActionUp = { editor.edit { with(DocumentSection.GENERAL, "PreviewTime", state.clock.time.toInt().toString()) } }
        }
        addButton {
            text = string.editor_done
            variant = Button.Variant.Solid
            onActionUp = { hide() }
        }
    }

    override fun onShow() {
        super.onShow()
        // What leaves room for the title and the buttons on a phone.
        innerContent.height = (Verktex.scene.bounds.height * CONTENT_HEIGHT).px
        editor.beginGesture()
    }

    override fun onHide() {
        super.onHide()
        editor.endGesture()
    }

    private fun difficulty(key: String) = editor.document[DocumentSection.DIFFICULTY, key]?.toFloatOrNull()

    private fun LinearContainer.input(key: String, name: CharSequence) {
        +FormInput(editor.document[DocumentSection.METADATA, key].orEmpty()).apply {
            label = name
            defaultValue = value
            onValueChanged = { text -> editor.edit { with(DocumentSection.METADATA, key, text) } }
        }
    }

    private fun LinearContainer.slider(key: String, name: CharSequence, default: Float, min: Float, max: Float, step: Float) {
        val current = difficulty(key) ?: default

        +FormSeekBar(current).apply {
            label = name
            // What the file has can be out of what's usual.
            control.min = minOf(min, current)
            control.max = maxOf(max, current)
            control.step = step
            valueFormatter = { formatString("%.1f", it) }
            value = current
            defaultValue = current
            onValueChanged = { value -> editor.edit { with(DocumentSection.DIFFICULTY, key, formatNumber((value * 100).roundToInt() / 100.0)) } }
        }
    }

    private companion object {
        const val CONTENT_HEIGHT = 0.5f
    }
}
