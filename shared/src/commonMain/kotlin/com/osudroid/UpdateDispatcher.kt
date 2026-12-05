package com.osudroid

import com.reco1l.verktex.Verktex
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable

/**
 * Runs coroutines on the engine's update thread, under its tree lock, from its next update: what a
 * coroutine working in the background does with the components it shows, with
 * `withContext(UpdateDispatcher) { … }`. Unlike scheduling a task, the block doesn't run if the coroutine
 * was cancelled meanwhile, e.g. with the scene that started it.
 *
 * Code called from input or from an update already runs under the tree lock, and changes the components
 * directly.
 */
object UpdateDispatcher : CoroutineDispatcher() {

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        Verktex.scheduleOnUpdate { block.run() }
    }

    override fun toString() = "UpdateDispatcher"
}
