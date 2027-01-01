package com.osudroid.ui.scenes.editor

import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.ui.Canvas
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The icon of a [tool] that adds a hit object, drawn as the object looks in the game: a numbered circle, a slider's body
 * with its head, and a spinner's spiral.
 */
class ToolIcon(private val tool: EditorTool) : Canvas() {

    init {
        width = SIZE.dip
        height = SIZE.dip
    }

    override fun onDraw(renderer: Renderer) {
        val palette = theme.resolved.palette
        val color = palette.accent.alpha(1f)
        // Opaque, so that the lines of the body don't show where they overlap.
        val inside = palette.inset.alpha(1f)
        val size = bounds.width
        val line = size * 0.075f

        when (tool) {
            // Font Awesome's, they aren't a hit object.
            EditorTool.Select, EditorTool.Polygon -> Unit

            EditorTool.Circle -> {
                renderer.drawRing(Vec2(size / 2, size / 2), size * 0.46f, line, color, inside)
                // Its number.
                renderer.drawLine(size * 0.5f, size * 0.32f, size * 0.5f, size * 0.68f, line, color)
                renderer.drawLine(size * 0.5f, size * 0.33f, size * 0.41f, size * 0.41f, line, color)
            }

            EditorTool.Slider -> {
                val path = List(PATH_POINTS) { i ->
                    val progress = i / (PATH_POINTS - 1f)
                    Vec2(size * (0.2f + 0.6f * progress), size * (0.66f - 0.34f * sin(progress * PI.toFloat() * 0.85f)))
                }
                val radius = size * 0.2f
                drawBody(renderer, path, radius, color)
                drawBody(renderer, path, radius - line, inside)
                renderer.drawRing(path.first(), radius, line, color, color.alpha(0.45f))
            }

            EditorTool.Spinner -> {
                renderer.drawRing(Vec2(size / 2, size / 2), size * 0.48f, line * 0.7f, color)
                // Of dots, as short lines show gaps where they turn.
                for (i in 0..SPIRAL_POINTS) {
                    // Closer to each other towards the outside, for them to be evenly spaced.
                    val progress = sqrt(i / SPIRAL_POINTS.toFloat())
                    val angle = progress * SPIRAL_TURNS * 2 * PI.toFloat()
                    val radius = size * 0.34f * progress
                    renderer.drawRing(Vec2(size / 2 + cos(angle) * radius, size / 2 + sin(angle) * radius), line / 2, 0f, color, color)
                }
            }
        }
    }

    private fun drawBody(renderer: Renderer, path: List<Vec2>, radius: Float, color: Color4) {
        for (i in path.indices) {
            renderer.drawRing(path[i], radius, 0f, color, color)
            if (i > 0) renderer.drawLine(path[i - 1].x, path[i - 1].y, path[i].x, path[i].y, radius * 2, color)
        }
    }

    companion object {
        /**
         * How wide and high it is, in dips.
         */
        const val SIZE = 28f

        private const val PATH_POINTS = 14
        private const val SPIRAL_POINTS = 90
        private const val SPIRAL_TURNS = 2f
    }
}
