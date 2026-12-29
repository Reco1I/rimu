package com.osudroid.beatmaplisting

import com.osudroid.beatmaplisting.mirrors.BeatmapMirror
import com.osudroid.ui.scenes.beatmaplisting.BeatmapListingScene
import com.reco1l.verktex.Verktex

/**
 * The listing to search beatmap sets on the selected mirror ([BeatmapMirror]) and download them
 * ([BeatmapDownloader]), see [BeatmapListingScene].
 */
object BeatmapListing {

    /**
     * Shows the listing above the current scene, unless it's the current one already.
     */
    fun show() {
        Verktex.withTreeLock {
            if (Verktex.scene !is BeatmapListingScene) {
                Verktex.pushScene(BeatmapListingScene())
            }
        }
    }

    /**
     * Shows the listing with the set [link] opens, the current one if it's shown already.
     */
    fun show(link: BeatmapLink) {
        Verktex.withTreeLock {
            val scene = Verktex.scene

            if (scene is BeatmapListingScene) {
                scene.lookup(link)
            } else {
                Verktex.pushScene(BeatmapListingScene(link = link))
            }
        }
    }
}
