package com.osudroid.ui.scenes.editor

import com.osudroid.beatmaps.hitobjects.Slider
import com.osudroid.beatmaps.hitobjects.Spinner
import com.osudroid.beatmaps.hitobjects.sliderobject.SliderTick
import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.EditorHitObject
import com.osudroid.game.Playfield
import com.osudroid.game.objects.PiecePool
import com.osudroid.skinning.config.OsuSkin
import com.osudroid.ui.game.GameplayPlayfield
import com.osudroid.ui.skin.MainCirclePiece
import com.osudroid.ui.skin.SkinComponent
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.shape.PathShape
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.min

/**
 * Shows the hit objects of the beatmap edited in [playfield], drawn with the pieces of the skin gameplay draws them with.
 *
 * Gameplay's own objects show what the play made of them as it goes forward, while the editor goes to any time and
 * stays there: what an object shows here depends on the time alone.
 */
class EditorObjectRenderer(private val playfield: GameplayPlayfield) {

    private var pool = PiecePool()
    private var objects = EditorObjects.Empty
    private val shown = LinkedHashMap<Int, ShownObject>()

    /**
     * The objects shown now, in the order they start.
     */
    var visible: List<EditorObject> = emptyList()
        private set

    /**
     * Shows [objects] from the next update on.
     */
    fun show(objects: EditorObjects) {
        clear()
        this.objects = objects
    }

    /**
     * Takes every object out.
     */
    fun clear() {
        shown.values.forEach { it.free() }
        shown.clear()
        visible = emptyList()
    }

    /**
     * Forgets the pieces made, as the skin they're of isn't loaded anymore.
     */
    fun reset() {
        clear()
        pool = PiecePool()
    }

    /**
     * Shows the objects as they are at [time], where [positionOf] has them now: they're moved before their changes were
     * read again.
     */
    fun update(time: Double, document: BeatmapDocument, positionOf: (EditorHitObject) -> Vec2) {
        val now = objects.objects.filter { it.isShownAt(time) && document.hitObject(it.id) != null }

        if (now != visible) {
            val ids = now.mapTo(HashSet()) { it.id }
            val iterator = shown.entries.iterator()
            while (iterator.hasNext()) {
                val (id, component) = iterator.next()
                if (id !in ids) {
                    component.free()
                    iterator.remove()
                }
            }

            now.forEach { item ->
                shown.getOrPut(item.id) { create(item) }
            }
            visible = now

            // The first to be hit is above the others.
            for (item in now) {
                playfield.objects.run { shown.getValue(item.id).moveToBack() }
            }
        }

        for (item in now) {
            val component = shown.getValue(item.id)
            component.place(positionOf(document.hitObject(item.id)!!))
            component.showAt(time)
        }
    }

    private fun create(item: EditorObject): ShownObject {
        val component = when (item.hitObject) {
            is Slider -> ShownSlider(item, objects.sliderBorderColor)
            is Spinner -> ShownSpinner(item)
            else -> ShownCircle(item)
        }
        playfield.objects += component
        return component
    }

    /**
     * An object shown, made of pieces it borrows from the pool.
     */
    private abstract inner class ShownObject(protected val item: EditorObject) : Container() {

        private val pieces = ArrayList<Pair<SkinComponent<*>, Any>>()

        init {
            setSize(Playfield.WIDTH, Playfield.HEIGHT)
        }

        protected fun <T : Any> obtain(component: SkinComponent<T>): T = pool.obtain(component).also { pieces += component to it }

        protected fun obtainCircle(component: SkinComponent<MainCirclePiece>) = obtain(component).apply {
            setCircleColor(item.comboColor)
            setColor(1f, 1f, 1f)
            scale = item.scale
        }

        protected fun MainCirclePiece.showComboNumber() {
            val number = item.hitObject.indexInCurrentCombo + 1
            setComboNumber(if (OsuSkin.current.utils.limitComboTextLength) number % 10 else number)
            showNumber()
        }

        protected fun obtainApproachCircle(): Component = obtain(SkinComponent.ApproachCircle).apply {
            color = item.comboColor.rgb
            playfield.approachCircles += this
        }

        // Closes in on the object until it starts, as in gameplay.
        protected fun Component.showApproachAt(time: Double) {
            val progress = ((time - (item.startTime - item.hitObject.timePreempt)) / item.hitObject.timePreempt).toFloat()

            isVisible = time <= item.startTime
            alpha = min(0.9f, item.alphaAt(time))
            scale = item.scale * (APPROACH_START_SCALE + (1 - APPROACH_START_SCALE) * progress)
        }

        abstract fun place(position: Vec2)

        abstract fun showAt(time: Double)

        open fun free() {
            pieces.forEach { (component, piece) -> pool.release(component, piece) }
            pieces.clear()
            removeSelf()
        }
    }

    private inner class ShownCircle(item: EditorObject) : ShownObject(item) {

        private val circle = obtainCircle(SkinComponent.HitCircle).apply { showComboNumber() }
        private val approachCircle = obtainApproachCircle()

        init {
            +circle
        }

        override fun place(position: Vec2) {
            circle.setPosition(position.x, position.y)
            approachCircle.setPosition(position.x, position.y)
        }

        override fun showAt(time: Double) {
            circle.alpha = item.alphaAt(time)
            approachCircle.showApproachAt(time)
        }
    }

    private inner class ShownSlider(item: EditorObject, borderColor: Color4) : ShownObject(item) {

        private val slider = item.hitObject as Slider
        private val path = item.path!!
        private val end = path.positionAt(1f)

        private val body: PathShape = pool.obtainSliderBody().apply {
            path = item.renderPath!!
            val bodyColor = if (OsuSkin.current.slider.followComboColor) item.comboColor else OsuSkin.current.slider.bodyColor ?: item.comboColor
            obtain(SkinComponent.SliderBody).apply(this, bodyColor, borderColor, item.scale)
            startLength = 0f
            endLength = Float.MAX_VALUE
            setColor(1f, 1f, 1f)
        }

        // Those of the first span, relative to the head: the other spans go through the same points.
        private val ticks = slider.nestedHitObjects.filter { it is SliderTick && it.startTime < item.startTime + slider.spanDuration }.map { tick ->
            val at = path.positionAt(((tick.startTime - item.startTime) / slider.spanDuration).toFloat())
            obtain(SkinComponent.SliderTick).apply { scale = item.scale } to at
        }

        private val tail = obtainCircle(SkinComponent.SliderTailCircle)
        private val head = obtainCircle(SkinComponent.SliderHeadCircle).apply {
            showAsSliderEnd(false)
            showComboNumber()
        }

        private val endArrow = if (slider.spanCount > 1) obtainArrow(END_ARROW_OFFSET, 1f) else null
        private val startArrow = if (slider.spanCount > 2) obtainArrow(1 - END_ARROW_OFFSET, 0f) else null

        private val ball = obtain(SkinComponent.SliderBall).apply {
            setComboColor(item.comboColor)
            scale = item.scale
            playfield.approachCircles += this
        }
        private val approachCircle = obtainApproachCircle()

        private var headPosition = Vec2.Zero

        init {
            +body
            ticks.forEach { +it.first }
            +tail
            endArrow?.let { +it }
            startArrow?.let { +it }
            +head
        }

        // An arrow at [at] of the path, pointing to where the slider goes back.
        private fun obtainArrow(towards: Float, at: Float) = obtain(SkinComponent.ReverseArrow).apply {
            scale = item.scale
            rotationZ = angle(path.positionAt(at), path.positionAt(towards))
        }

        private fun angle(from: Vec2, to: Vec2) = atan2(to.y - from.y, to.x - from.x) * 180f / PI.toFloat()

        override fun place(position: Vec2) {
            headPosition = position

            body.setPosition(position.x, position.y)
            head.setPosition(position.x, position.y)
            startArrow?.setPosition(position.x, position.y)
            tail.setPosition(position.x + end.x, position.y + end.y)
            endArrow?.setPosition(position.x + end.x, position.y + end.y)
            approachCircle.setPosition(position.x, position.y)
            ticks.forEach { (tick, at) -> tick.setPosition(position.x + at.x, position.y + at.y) }
        }

        override fun showAt(time: Double) {
            val alpha = item.alphaAt(time)
            forEach { it.alpha = alpha }

            val isSliding = time >= item.startTime && time <= item.endTime && slider.spanDuration > 0
            val spans = if (isSliding) (time - item.startTime) / slider.spanDuration else if (time < item.startTime) 0.0 else slider.spanCount.toDouble()
            val span = min(floor(spans).toInt(), slider.spanCount - 1)

            // An arrow shows while the slider still has to turn there: at the end after the even spans, counted from 0.
            endArrow?.isVisible = spans <= (slider.spanCount / 2) * 2 - 1
            startArrow?.isVisible = time >= item.startTime && spans <= ((slider.spanCount - 1) / 2) * 2

            ball.isVisible = isSliding
            if (isSliding) {
                val progress = (spans - span).toFloat()
                val isGoingBack = span % 2 == 1
                val along = if (isGoingBack) 1 - progress else progress
                val at = path.positionAt(along)

                ball.setPosition(headPosition.x + at.x, headPosition.y + at.y)

                val before = path.positionAt((along - BALL_DIRECTION_STEP).coerceAtLeast(0f))
                val after = path.positionAt((along + BALL_DIRECTION_STEP).coerceAtMost(1f))
                ball.setBallRotation(if (isGoingBack) angle(after, before) else angle(before, after))
                ball.setFlipped(isGoingBack && OsuSkin.current.slider.ballFlip)
            }

            approachCircle.showApproachAt(time)
        }

        override fun free() {
            pool.releaseSliderBody(body)
            super.free()
        }
    }

    private inner class ShownSpinner(item: EditorObject) : ShownObject(item) {

        private val piece = obtain(SkinComponent.Spinner)

        init {
            if (piece.isBelowLayer) playfield.spinners.addToBack(piece) else playfield.spinners += piece

            val area = playfield.visibleArea
            val pixel = Playfield.SCREEN_PIXEL
            piece.layout(Playfield.WIDTH / 2 / pixel, Playfield.HEIGHT / 2 / pixel, (area.z - area.x) / pixel)
            piece.start(
                (item.startTime / 1000).toFloat(), ((item.endTime - item.startTime) / 1000).toFloat(),
                (item.hitObject.timePreempt / 1000).toFloat(), isBackgroundVisible = true, isApproachCircleVisible = true
            )
        }

        override fun place(position: Vec2) = Unit

        override fun showAt(time: Double) {
            val elapsed = (time - item.startTime).coerceIn(0.0, item.endTime - item.startTime)
            piece.update((elapsed * SPINS_PER_SECOND * 360 / 1000).toFloat(), (elapsed / (item.endTime - item.startTime).coerceAtLeast(1.0)).toFloat())
            piece.alpha = if (time > item.endTime) item.alphaAt(time) else 1f
        }

        override fun free() {
            piece.end()
            super.free()
        }
    }

    private companion object {
        // As gameplay's approach circles without mods.
        const val APPROACH_START_SCALE = 3f

        // Where on the path the arrow at its end points to.
        const val END_ARROW_OFFSET = 0.98f
        const val BALL_DIRECTION_STEP = 0.01f
        const val SPINS_PER_SECOND = 3
    }
}
