package com.osudroid.ui.test

import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.testing.UITestStage
import com.reco1l.verktex.testing.findComponent
import com.reco1l.verktex.testing.findComponentWhere
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.Modal
import com.reco1l.verktex.ui.TextButton

/**
 * Every component of the subtree of [root] (itself included) of type [T] that matches [predicate], depth first.
 */
inline fun <reified T : Component> findComponents(root: Component, crossinline predicate: (T) -> Boolean = { true }): List<T> {
    val found = mutableListOf<T>()
    findComponentWhere(root) {
        if (it is T && predicate(it)) found += it
        false
    }
    return found
}

/**
 * Clicks the text button of [root] showing [text], found as the click starts, e.g. a dialog's or a scene's.
 */
fun UITestStage.clickButton(text: CharSequence, root: () -> Component?) {
    input.click {
        root()?.let { root -> findComponent<TextButton>(root) { it.text.toString() == text.toString() } }
    }
}

/**
 * Presses the backdrop of the modal [find] gives as the click starts, next to its bottom left corner, which hides it.
 */
fun UITestStage.clickBackdrop(find: () -> Modal?) {
    input.click(Vec2(0.02f, 0.98f), find)
}

/**
 * The first overlay shown in the stage (a dialog, a modal) of type [T] that matches [predicate], or a component of one.
 */
inline fun <reified T : Component> findOverlay(crossinline predicate: (T) -> Boolean = { true }): T? =
    Verktex.overlayHost?.let { findComponent<T>(it, predicate) }
