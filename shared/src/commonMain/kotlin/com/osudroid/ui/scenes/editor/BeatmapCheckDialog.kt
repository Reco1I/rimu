package com.osudroid.ui.scenes.editor

import com.osudroid.editor.BeatmapIssue
import com.osudroid.resources.Res.string
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.ScrollableContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.dialog.Dialog
import com.reco1l.verktex.ui.textButton
import com.reco1l.verktex.ui.themed
import kotlin.math.min

/**
 * What's likely to be a mistake in the beatmap edited, in a list. Pressing one closes it and calls [onSelect], to go there.
 *
 * @param onResnap Called to put everything on the beat, offered when something isn't.
 */
class BeatmapCheckDialog(issues: List<BeatmapIssue>, onSelect: (BeatmapIssue) -> Unit, onResnap: () -> Unit) : Dialog<ScrollableContainer>(
    innerContent = ScrollableContainer().apply {
        width = fill()
        height = (min(issues.size, VISIBLE_ROWS) * ROW_HEIGHT + PADDING * 2).dip
        scrollAxes = Axis.Y
        clipping = ClipMode.Bounds
    }
) {

    init {
        card.width = fill(0.65f)
        title = string.editor_check_title.format(issues.size)

        innerContent.linearContainer {
            width = fill()
            orientation = LinearContainer.Orientation.Vertical
            padding = Padding(PADDING.dip)

            // Of a beatmap without its timing there'd be one for each object: these are enough to go on.
            for (issue in issues.take(MAX_ROWS)) {
                textButton {
                    width = fill()
                    height = ROW_HEIGHT.dip
                    variant = Button.Variant.Ghost
                    density = Button.Density.Small
                    alignment = Anchor.CenterLeft
                    text = issue.time?.let { "${EditorBottomBar.formatTime(it)}   ${describe(issue.kind)}" } ?: describe(issue.kind)
                    onActionUp = {
                        this@BeatmapCheckDialog.hide()
                        onSelect(issue)
                    }
                }
            }
        }

        if (issues.any { it.kind == BeatmapIssue.Kind.UnsnappedStart || it.kind == BeatmapIssue.Kind.UnsnappedEnd }) {
            addButton {
                text = string.editor_check_resnap
                variant = Button.Variant.Solid
                onActionUp = {
                    hide()
                    onResnap()
                }
            }
        }
        addButton {
            text = string.editor_close
            onActionUp = { hide() }
        }
    }

    private fun describe(kind: BeatmapIssue.Kind): CharSequence = when (kind) {
        BeatmapIssue.Kind.NoTiming -> string.editor_issue_no_timing
        BeatmapIssue.Kind.NoObjects -> string.editor_issue_no_objects
        BeatmapIssue.Kind.NoAudio -> string.editor_issue_no_audio
        BeatmapIssue.Kind.NoBackground -> string.editor_issue_no_background
        BeatmapIssue.Kind.NoPreviewTime -> string.editor_issue_no_preview
        BeatmapIssue.Kind.MissingMetadata -> string.editor_issue_metadata
        BeatmapIssue.Kind.NotRomanized -> string.editor_issue_romanized
        BeatmapIssue.Kind.UnsnappedStart -> string.editor_issue_unsnapped
        BeatmapIssue.Kind.UnsnappedEnd -> string.editor_issue_unsnapped_end
        BeatmapIssue.Kind.Overlapping -> string.editor_issue_overlapping
        BeatmapIssue.Kind.OffScreen -> string.editor_issue_off_screen
    }

    private companion object {
        const val ROW_HEIGHT = 34f
        const val PADDING = 8f

        // What fits a phone's height with the title and the buttons.
        const val VISIBLE_ROWS = 5
        const val MAX_ROWS = 100
    }
}
