package com.osudroid.ui.scenes.editor

import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.updateHitObjects
import com.reco1l.verktex.data.Vec2
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorObjectsTest {

    // Two circles at the same place, and one elsewhere.
    private val document = BeatmapDocument.decode(
        """
        osu file format v14

        [General]
        StackLeniency: 0.7

        [Difficulty]
        HPDrainRate:5
        CircleSize:4
        OverallDifficulty:5
        ApproachRate:5
        SliderMultiplier:1
        SliderTickRate:1

        [TimingPoints]
        0,500,4,1,0,100,1,0

        [HitObjects]
        128,128,1000,1,0,0:0:0:0:
        128,128,1250,1,0,0:0:0:0:
        384,256,1500,1,0,0:0:0:0:
        """.trimIndent()
    )

    private val ids = document.hitObjects.map { it.id }

    private fun EditorState.read() {
        objects = runBlocking { EditorObjects.of(editor.document, "test.osu", this) }
        updateStacking()
    }

    @Test
    fun `Objects are shown stacked where gameplay has them`() {
        val state = EditorState(document).apply { read() }

        assertTrue(state.stackOffsetOf(ids[0]).length > 0f)
        assertEquals(0f, state.stackOffsetOf(ids[2]).length, 0f)
        for (hitObject in document.hitObjects) {
            assertEquals(state.objects[hitObject.id]!!.hitObject.gameplayStackedPosition, state.shownPositionOf(hitObject))
        }
        assertSame(document, state.editor.document)
    }

    @Test
    fun `What's dragged is stacked again once it's let go`() {
        val state = EditorState(document).apply { read() }
        val offset = state.stackOffsetOf(ids[0])

        state.editor.beginGesture()
        state.editor.edit { updateHitObjects(setOf(ids[0])) { it.copy(position = Vec2(256f, 192f)) } }
        state.read()
        assertEquals(offset, state.stackOffsetOf(ids[0]))

        state.editor.endGesture()
        state.updateStacking()
        assertEquals(0f, state.stackOffsetOf(ids[0]).length, 0f)
        assertEquals(Vec2(256f, 192f), state.editor.document.hitObject(ids[0])!!.position)
    }
}
