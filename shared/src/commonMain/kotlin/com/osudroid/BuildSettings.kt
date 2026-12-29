package com.osudroid

object BuildSettings {

    /**
     * Whether multiplayer is made up (`MockSocket`): only in the UI test browsers, where the game runs without its
     * host.
     */
    val MOCK_MULTIPLAYER: Boolean
        get() = OsuGame.isHeadless

    /**
     * Whether to use the debug playground scene or not.
     */
    const val DEBUG_PLAYGROUND = false
}


