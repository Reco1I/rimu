package com.osudroid.ui.scenes.editor

import com.osudroid.beatmaps.hitobjects.Spinner
import com.osudroid.editor.curveLength
import com.osudroid.editor.document.EditorHitObject
import com.osudroid.editor.toPath
import com.osudroid.game.Playfield
import com.osudroid.ui.game.GameplayPlayfield
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.ui.Canvas
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// What a dip is in the playfield, whose space is in osu!pixels.
private fun GameplayPlayfield.dips(value: Float): Float {
    val scale = toScene(1f, 0f).x - toScene(0f, 0f).x
    return if (scale > 0f) value.dip.toPixels() / scale else value
}

internal fun Renderer.drawRing(center: Vec2, radius: Float, width: Float, color: Color4, fill: Color4 = Color4.Transparent) =
    drawRect(center.x - radius, center.y - radius, radius * 2, radius * 2, fill, width, color, radius)

/**
 * The placement grid, below the hit objects.
 */
class PlayfieldGrid(private val state: EditorState, private val playfield: GameplayPlayfield) : Canvas() {

    init {
        setSize(Playfield.WIDTH, Playfield.HEIGHT)
    }

    override fun onDraw(renderer: Renderer) {
        val line = playfield.dips(1f)
        val size = state.grid.size

        // The lines of the smallest grids would cover the playfield: only some of theirs are drawn.
        var step = size
        while (step < line * MIN_LINE_DISTANCE) {
            step *= 2
        }

        var x = step
        while (x < Playfield.WIDTH) {
            val color = if (x == Playfield.WIDTH.toInt() / 2) CENTER_COLOR else LINE_COLOR
            renderer.drawLine(x.toFloat(), 0f, x.toFloat(), Playfield.HEIGHT, line, color)
            x += step
        }
        var y = step
        while (y < Playfield.HEIGHT) {
            val color = if (y == Playfield.HEIGHT.toInt() / 2) CENTER_COLOR else LINE_COLOR
            renderer.drawLine(0f, y.toFloat(), Playfield.WIDTH, y.toFloat(), line, color)
            y += step
        }
        renderer.drawRect(0f, 0f, Playfield.WIDTH, Playfield.HEIGHT, Color4.Transparent, line, BORDER_COLOR)
    }

    private companion object {
        const val MIN_LINE_DISTANCE = 6

        val LINE_COLOR = Color4.White.alpha(0.08f)
        val CENTER_COLOR = Color4.White.alpha(0.25f)
        val BORDER_COLOR = Color4.White.alpha(0.4f)
    }
}

/**
 * What the editor draws over the hit objects: the outline of the selected ones, the anchors of the slider selected, the
 * selection box, and what's about to be placed. It also tells which anchor is under a point.
 */
class PlayfieldOverlay(
    private val state: EditorState,
    private val playfield: GameplayPlayfield,
    private val objects: EditorObjectRenderer
) : Canvas() {

    /**
     * Where the pointer is, in the playfield.
     */
    var pointer: Vec2? = null

    /**
     * Whether an object is being placed with a pointer pressed: shown for touch too then, which doesn't hover.
     */
    var isPlacing = false

    /**
     * Two opposite corners of the selection box, `null` for none.
     */
    var box: Pair<Vec2, Vec2>? = null

    init {
        setSize(Playfield.WIDTH, Playfield.HEIGHT)
    }

    /**
     * [value] dips in osu!pixels.
     */
    fun dips(value: Float) = playfield.dips(value)


    //region Anchors

    // The slider whose anchors are shown: the only object selected, while it's shown.
    private val editedSlider: EditorHitObject?
        get() = state.selectedObject?.takeIf { selected ->
            state.tool == EditorTool.Select && selected.shape is EditorHitObject.Slider && objects.visible.any { it.id == selected.id }
        }

    /**
     * The anchor at [point] of the slider selected: the id of the slider and the index of the anchor.
     */
    fun anchorAt(point: Vec2): Pair<Int, Int>? {
        val slider = editedSlider ?: return null
        val anchors = (slider.shape as EditorHitObject.Slider).anchors

        val index = closest(point, state.shownPositionOf(slider).let { head -> anchors.map { head + it } }) ?: return null
        return slider.id to index
    }

    /**
     * Where an anchor would be added by dragging from [point], halfway between two: the id of the slider and the index
     * of the anchor after it.
     */
    fun newAnchorAt(point: Vec2): Pair<Int, Int>? {
        val slider = editedSlider ?: return null
        val index = closest(point, midpoints(slider)) ?: return null
        return slider.id to index
    }

    private fun closest(point: Vec2, points: List<Vec2>): Int? {
        val index = points.indices.minByOrNull { points[it].distanceSquared(point) } ?: return null
        return index.takeIf { points[it].distance(point) <= dips(ANCHOR_PRESS_RADIUS) }
    }

    // Between each two anchors far enough for both and what's between them to be told apart.
    private fun midpoints(slider: EditorHitObject): List<Vec2> {
        val anchors = (slider.shape as EditorHitObject.Slider).anchors
        val head = state.shownPositionOf(slider)

        return anchors.indices.map { i ->
            val previous = if (i == 0) Vec2.Zero else anchors[i - 1]
            if (previous.distance(anchors[i]) < dips(MIN_MIDPOINT_DISTANCE)) FarAway else head + (previous + anchors[i]) / 2f
        }
    }

    //endregion

    //region Drawing

    override fun onDraw(renderer: Renderer) {
        val line = dips(2f)

        for (item in objects.visible) {
            if (item.id in state.editor.selection) {
                drawSelected(renderer, item, line)
            }
        }
        editedSlider?.let { drawAnchors(renderer, it, line) }

        if (state.sliderPoints.isNotEmpty()) {
            drawSliderPreview(renderer, line)
        } else if (state.tool == EditorTool.Circle || state.tool == EditorTool.Slider) {
            // Where the spacing puts what's placed, for a finger to aim at.
            state.placementRing?.let { (center, radius) -> renderer.drawRing(center, radius, dips(1.5f), EditorState.SelectionColor.alpha(0.6f)) }
            shownPointer()?.let { drawPlacement(renderer, it, line) }
        } else if (state.tool == EditorTool.Polygon) {
            aimedPoint()?.let { point ->
                val corners = state.polygonCorners(point)
                drawPolygon(renderer, corners + corners.first())
                corners.forEach { drawPlacement(renderer, it, line) }
            }
        }

        box?.let { (a, b) ->
            renderer.drawRect(
                min(a.x, b.x), min(a.y, b.y), abs(a.x - b.x), abs(a.y - b.y),
                EditorState.SelectionColor.alpha(0.15f), dips(1f), EditorState.SelectionColor
            )
        }
    }

    private fun drawPlacement(renderer: Renderer, position: Vec2, line: Float) =
        renderer.drawRing(position, placementRadius(), line, Color4.White.alpha(0.7f), Color4.White.alpha(0.15f))

    // Off the playfield nothing is about to be placed, unless it's pressed.
    private fun aimedPoint(): Vec2? = pointer?.takeIf {
        isPlacing || it.x in 0f..Playfield.WIDTH && it.y in 0f..Playfield.HEIGHT
    }

    // Where what's placed would be.
    private fun shownPointer(): Vec2? = aimedPoint()?.let { if (state.sliderPoints.isEmpty()) state.placementPosition(it) else state.grid.snap(it) }

    private fun placementRadius() = state.objects.objects.firstOrNull()?.radius ?: state.placementRadius

    private fun drawSelected(renderer: Renderer, item: EditorObject, line: Float) {
        val hitObject = state.editor.document.hitObject(item.id) ?: return
        val color = EditorState.SelectionColor

        if (item.hitObject is Spinner) {
            renderer.drawRing(Vec2(Playfield.WIDTH / 2, Playfield.HEIGHT / 2), SPINNER_RADIUS, line, color)
            return
        }

        val position = state.shownPositionOf(hitObject)
        renderer.drawRing(position, item.radius, line, color)

        val path = item.path ?: return
        for (i in 1 until path.anchorCount) {
            renderer.drawLine(
                position.x + path.getX(i - 1), position.y + path.getY(i - 1),
                position.x + path.getX(i), position.y + path.getY(i), dips(1f), color.alpha(0.6f)
            )
        }
        renderer.drawRing(position + path.positionAt(1f), item.radius, line, color)
    }

    private fun drawAnchors(renderer: Renderer, slider: EditorHitObject, line: Float) {
        val head = state.shownPositionOf(slider)
        val points = (slider.shape as EditorHitObject.Slider).anchors.map { head + it }

        drawPolygon(renderer, listOf(head) + points)

        for (midpoint in midpoints(slider)) {
            if (midpoint !== FarAway) {
                renderer.drawRing(midpoint, dips(4f), dips(1.5f), Color4.White.alpha(0.8f), Color4.Black.alpha(0.5f))
            }
        }
        points.forEachIndexed { i, point ->
            val size = dips(6f)
            // Two together split the curve.
            val color = if (points.getOrNull(i - 1) == point || points.getOrNull(i + 1) == point) CORNER_COLOR else Color4.White
            val border = if (i == state.selectedAnchor) EditorState.SelectionColor else Color4.Black.alpha(0.7f)
            renderer.drawRect(point.x - size, point.y - size, size * 2, size * 2, color, line, border, dips(2f))
        }
    }

    private fun drawPolygon(renderer: Renderer, points: List<Vec2>) {
        for (i in 1 until points.size) {
            renderer.drawLine(points[i - 1].x, points[i - 1].y, points[i].x, points[i].y, dips(1f), Color4.White.alpha(0.5f))
        }
    }

    // The curve through the points placed and the one the pointer would add.
    private fun drawSliderPreview(renderer: Renderer, line: Float) {
        val placed = state.sliderPoints
        val next = shownPointer()?.takeIf { it != placed.last() }
        val points = if (next != null) placed + next else placed
        val head = points.first()
        val radius = placementRadius()

        if (points.size >= 2) {
            val slider = EditorHitObject.Slider(state.curveOf(points), points.drop(1).map { it - head }, slides = 1, length = 0.0)
            val curve = previewCurve(slider)
            for (i in 1 until curve.size) {
                renderer.drawLine(head.x + curve[i - 1].x, head.y + curve[i - 1].y, head.x + curve[i].x, head.y + curve[i].y, line * 2, Color4.White)
            }
            renderer.drawRing(points.last(), radius, line, Color4.White.alpha(0.5f))
        }
        renderer.drawRing(head, radius, line, Color4.White, Color4.White.alpha(0.15f))
        drawPolygon(renderer, points)

        for (point in placed) {
            renderer.drawRing(point, dips(5f), dips(1.5f), Color4.Black.alpha(0.7f), Color4.White)
        }
    }

    private var previewed: EditorHitObject.Slider? = null
    private var previewedCurve: List<Vec2> = emptyList()

    // Calculated again only as its points change, not on every frame.
    private fun previewCurve(slider: EditorHitObject.Slider): List<Vec2> {
        if (slider != previewed) {
            previewed = slider
            previewedCurve = slider.toPath(max(1.0, slider.curveLength())).calculatedPath
        }
        return previewedCurve
    }

    //endregion

    private companion object {
        // How far from an anchor a press still takes it, in dips: a finger isn't precise.
        const val ANCHOR_PRESS_RADIUS = 16f
        const val MIN_MIDPOINT_DISTANCE = 44f

        const val SPINNER_RADIUS = 80f

        val CORNER_COLOR = Color4(1f, 0.35f, 0.35f)

        // For what isn't shown, so that the indices stay those of the anchors.
        val FarAway = Vec2(1e6f, 1e6f)
    }
}
