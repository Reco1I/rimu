package com.osudroid.game.play

import com.osudroid.game.loading.LoadedPlay
import com.osudroid.game.loading.PlayRequest

/**
 * The player's own play, as osu!lazer's `SoloPlayer`: the behaviour [Player] has by default. Its input is recorded
 * into a replay, saved with its score.
 */
class SoloPlayer(loader: PlayerLoader, loaded: LoadedPlay, request: PlayRequest) : Player(loader, loaded, request)
