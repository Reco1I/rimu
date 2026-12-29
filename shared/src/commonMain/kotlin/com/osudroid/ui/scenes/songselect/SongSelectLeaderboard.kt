package com.osudroid.ui.scenes.songselect

import com.osudroid.online.api.ApiResult
import com.osudroid.ui.scenes.results.ReplayResultsScene

import com.osudroid.skinning.skinTexture
import com.osudroid.BeatmapSelection
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.ui.text.spans
import com.osudroid.data.*
import com.osudroid.online.*
import com.osudroid.online.model.*
import com.osudroid.ui.scenes.songselect.LeaderboardType.*
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.px
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.LoadingIndicator
import com.reco1l.verktex.ui.Sprite
import com.reco1l.verktex.ui.clearTransforms
import com.reco1l.verktex.ui.container.RecyclableComponent
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.RecyclerContainer
import com.reco1l.verktex.ui.container.container
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.control.TabSelector
import com.reco1l.verktex.ui.fadeIn
import com.reco1l.verktex.ui.fadeOut
import com.reco1l.verktex.ui.scaleTo
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.text
import kotlinx.coroutines.*
import com.osudroid.online.ScoreBoardItem
import kotlin.coroutines.cancellation.CancellationException
import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.localization.formatString
import com.osudroid.OsuGame
import com.osudroid.game.play.PlayerLoader
import com.osudroid.resources.Res
import com.osudroid.scoring.ScoreInfo
import com.reco1l.verktex.BuiltIn
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.wrap
import com.reco1l.verktex.ui.toast.Toasts
import okio.Path.Companion.toPath
import com.osudroid.skinning.CachedTextures
import com.osudroid.ui.ModsIndicator
import com.osudroid.UpdateDispatcher

class SongSelectLeaderboard : LinearContainer() {


    /**
     * The current leaderboard type.
     */
    var leaderboardType: LeaderboardType = Local
        set(value) {
            if (field != value) {
                field = value
                scoresContainer.onCreateComponent = { LeaderboardItem(value == Global, ::openScore, scoreEntrance) }
                onBeatmapSelected(BeatmapSelection.beatmap)
            }
        }

    /**
     * The scores currently shown, in the format used by the gameplay leaderboard.
     */
    val scoreBoardItems: List<ScoreBoardItem>
        get() = scoresContainer.data.mapIndexed { index, score ->
            ScoreBoardItem().apply {
                userName = score.playerName
                playScore = score.score
                scoreId = score.scoreId.toInt()
                rank = index + 1
                maxCombo = score.maxCombo
                accuracy = score.accuracy
            }
        }


    private val scoreLoadingScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    private val scoresContainer: RecyclerContainer<BeatmapScoreModel, LeaderboardItem> =
        object : RecyclerContainer<BeatmapScoreModel, LeaderboardItem>(18) {
            override fun onLayout(bounds: Vec4) {
                super.onLayout(bounds)
                scoreEntrance.onLayout()
            }
        }

    // The scores swipe in from the left as they're shown.
    private val scoreEntrance = ListEntrance(scoresContainer, fromLeft = true)

    private val overlayContainer = LinearContainer()


    private var currentLoadingJob: Job? = null

    // Loading the score pressed, to show it in the results.
    private var openingJob: Job? = null

    // The beatmap and the type of the scores shown.
    private var scoresBeatmap: BeatmapInfo? = null
    private var scoresType: LeaderboardType = Local


    init {
        width = fill()
        height = fill()
        orientation = Orientation.Vertical
        padding = Padding(left = 16f.dip, right = 38f.dip)
        spacing = 8f.px

        +TabSelector().apply {
            width = fill()
            addButton("Local") { leaderboardType = Local }
            addButton("Global") { leaderboardType = Global }
            selectedTab = 0
        }

        container {
            width = fill()
            height = fill()

            +overlayContainer.apply {
                width = fill()
                height = fill()
                orientation = Orientation.Vertical
                spacing = 8f.px
                padding = Padding(24f.px)
                scaleOrigin = Anchor.Center
            }

            +scoresContainer.apply {
                width = fill()
                height = fill()
                scrollAxes = Axis.Y
                clipping = ClipMode.Bounds
                alpha = 0f
                isVisible = false
                scaleOrigin = Anchor.Center
                spacing = 6f.px

                // Without avatars because local is chosen by default
                onCreateComponent = { LeaderboardItem(false, ::openScore, scoreEntrance) }
            }
        }

    }


    /**
     * Plays the entrance of the scores shown, as song select shows again.
     */
    fun playEntrance() {
        if (scoresContainer.isVisible && scoresContainer.data.isNotEmpty()) {
            scoreEntrance.start()
        }
    }


    private fun switchContainers(adverseContainer: Component, showingContainer: Component) {

        adverseContainer.apply {
            clearTransforms()
            fadeOut(0.2f).after {
                isVisible = false
            }
        }

        showingContainer.apply {
            clearTransforms()
            isVisible = true
            scale = 0.95f
            alpha = 0f

            scaleTo(1f, 0.1f)
            fadeIn(0.1f)
        }
    }


    private fun showMessage(message: String) {
        switchContainers(scoresContainer, overlayContainer)

        overlayContainer.apply {
            clearChildren()

            text {
                anchor = Anchor.TopCenter
                origin = Anchor.TopCenter
                alignment = Anchor.TopCenter
                color = themed { palette.accent }
                spans {
                    size(32f.px) { icon(FAIcon.CircleInfo) }
                    +"\n"
                    +message
                }
            }
        }
    }

    private fun showLoading() {
        switchContainers(scoresContainer, overlayContainer)

        overlayContainer.apply {
            clearChildren()

            +LoadingIndicator().apply {
                anchor = Anchor.TopCenter
                origin = Anchor.TopCenter
                width = 32f.px
                height = 32f.px
            }

            text {
                anchor = Anchor.TopCenter
                origin = Anchor.TopCenter
                color = themed { palette.accent }
                text = "Loading scores..."
            }
        }
    }


    fun onBeatmapSelected(beatmapInfo: BeatmapInfo?) {

        showLoading()
        scoresContainer.data = listOf()

        currentLoadingJob?.cancel(CancellationException())
        openingJob?.cancel(CancellationException())
        openingJob = null

        scoresBeatmap = beatmapInfo
        scoresType = leaderboardType

        if (beatmapInfo == null) {
            return
        }

        currentLoadingJob = scoreLoadingScope.launch {

            var itemModels = listOf<BeatmapScoreModel>()

            try {
                when (leaderboardType) {

                    Local -> {
                        ensureActive()
                        itemModels = DatabaseManager.scoreInfoTable.getBeatmapScores(beatmapInfo.md5).map { scoreInfo ->
                            ensureActive()
                            BeatmapScore(scoreInfo)
                        }
                    }

                    Global -> {
                        if (!OsuGame.online.isLoggedIn) {
                            val message = if (OsuGame.online.server.isAvailable) {
                                "You must be online to view global leaderboard."
                            } else {
                                "There are no global leaderboards yet: rimu! doesn't have an online server."
                            }
                            ensureActive()
                            withContext(UpdateDispatcher) { showMessage(message) }
                            return@launch
                        }

                        ensureActive()
                        when (val result = OsuGame.online.leaderboard(beatmapInfo.md5)) {
                            is ApiResult.Success -> itemModels = result.value.toModels()
                            is ApiResult.Failure -> {
                                ensureActive()
                                withContext(UpdateDispatcher) { showMessage(result.error.message) }
                                return@launch
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                ensureActive()
                withContext(UpdateDispatcher) { showMessage("Failed to load global leaderboard.") }
                return@launch
            }

            ensureActive()
            withContext(UpdateDispatcher) {
                if (itemModels.isNotEmpty()) {
                    scoresContainer.data = itemModels
                    scoresContainer.scrollY = 0f
                    switchContainers(overlayContainer, scoresContainer)
                    scoreEntrance.start()
                } else {
                    showMessage("No scores found for this beatmap.")
                }
            }
        }

    }


    /**
     * Shows [score] of the leaderboard in the results, with its replay when it has one.
     */
    private fun openScore(score: BeatmapScoreModel) {
        val beatmap = scoresBeatmap ?: return
        val type = scoresType

        if (openingJob?.isActive == true) {
            return
        }

        openingJob = scoreLoadingScope.launch {
            val stat: ScoreInfo
            val replay: String?

            try {
                when (type) {
                    Local -> {
                        val scoreInfo = DatabaseManager.scoreInfoTable.getScore(score.scoreId.toInt())

                        if (scoreInfo == null) {
                            withContext(UpdateDispatcher) { Toasts.show("Could not open score") }
                            return@launch
                        }

                        stat = scoreInfo.toScoreInfo(beatmap.getBeatmapDifficulty())
                        replay = scoreInfo.replayPath.takeIf {
                            scoreInfo.replayFilename.isNotEmpty() && Platform.fileSystem.exists(it.toPath())
                        }
                    }

                    Global -> {
                        withContext(UpdateDispatcher) { Toasts.show(Res.string.online_loadrecord) }

                        val online = OsuGame.online
                        val details = online.score(score.scoreId).getOrNull()

                        if (details == null) {
                            withContext(UpdateDispatcher) { Toasts.show("Could not load score") }
                            return@launch
                        }

                        // Its score already has the mods' multiplier.
                        stat = ScoreInfo.fromOnline(details, beatmap.getBeatmapDifficulty()).copy(beatmapMD5 = beatmap.md5)
                        replay = online.server.replayUrl(score.scoreId)
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Logger.e("SongSelectLeaderboard", "Failed to open score", e)
                withContext(UpdateDispatcher) { Toasts.show("Could not open score") }
                return@launch
            }

            ensureActive()
            withContext(UpdateDispatcher) {
                // Another beatmap was selected meanwhile.
                if (scoresBeatmap !== beatmap) {
                    return@withContext
                }

                Verktex.pushScene(ReplayResultsScene(PlayerLoader(), stat, beatmap, OsuGame.music, replay))
            }
        }
    }


    class LeaderboardItem(
        withAvatars: Boolean,
        private val onSelected: (BeatmapScoreModel) -> Unit,
        private val entrance: ListEntrance,
    ) : RecyclableComponent<BeatmapScoreModel>() {

        override val isRecyclable: Boolean
            get() = !button.isPressed


        private val button: Button
        private val nameText = Text()
        private val rankText = Text()
        private val modsIndicator = ModsIndicator()

        private val avatarSprite = if (withAvatars) Sprite() else null

        private lateinit var scoreText: Text
        private lateinit var maxComboText: Text
        private lateinit var accuracyText: Text


        init {
            width = fill()

            button = Button().apply {
                width = fill()
                height = wrap()
                padding = Padding(16f.px, 8f.px)
                onActionUp = { boundData?.let(onSelected) }
                background = themed { Background.Color(palette.buttonBackgroundSurface.alpha(0.5f)) }

                linearContainer {
                    width = fill()
                    spacing = 12f.px

                    +rankText.apply {
                        anchor = Anchor.CenterLeft
                        origin = Anchor.CenterLeft
                        alignment = Anchor.Center
                        color = themed { palette.contentSecondary }
                        text = "?"
                        fontFamily = BuiltIn.Fonts.Fredoka
                    }

                    if (avatarSprite != null) +avatarSprite.apply {
                        width = 32f.px
                        height = 32f.px
                        anchor = Anchor.CenterLeft
                        origin = Anchor.CenterLeft
                        radius = CornerRadius(8f.px)
                        texture = skinTexture("offline-avatar")
                        background = Background.Color(Colors.Gray100.alpha(0.1f))
                    }

                    linearContainer {
                        width = fill()
                        orientation = Orientation.Vertical
                        spacing = 2f.px

                        +nameText.apply {
                            text = "Unknown Player"
                            fontFamily = BuiltIn.Fonts.Fredoka
                            color = themed { palette.accent }
                        }

                        +modsIndicator.apply {
                            iconSize = 16f.px
                            spacing = (-5f).px
                        }
                    }

                    fun metricText(name: String, placeholder: String): Text {
                        val metricText = Text().apply {
                            text = placeholder
                            color = themed { palette.accent }
                            fontFamily = BuiltIn.Fonts.Anta
                        }

                        linearContainer {
                            orientation = Orientation.Vertical

                            text {
                                text = name.uppercase()
                                color = themed { palette.contentSecondary }
                                fontSize = 12f.px
                            }
                            +metricText
                        }

                        return metricText
                    }

                    scoreText = metricText("Score", "0,000,000,000")
                    maxComboText = metricText("Max combo", "00000x")
                    accuracyText = metricText("Accuracy", "000.00%")
                }
            }
            +button
        }


        override fun onBind(data: BeatmapScoreModel) {
            nameText.text = data.playerName
            //modsIndicator.mods = data.mods

            if (avatarSprite != null) {
                val avatarUrl = data.avatarUrl

                avatarSprite.texture = (if (avatarUrl != null) CachedTextures[avatarUrl] else null) ?: skinTexture("offline-avatar")
            }

            scoreText.text = formatString("%,d", data.score)
            maxComboText.text = "${data.maxCombo}x"
            accuracyText.text = formatString("%.2f%%", data.accuracy * 100f)

            rankText.text = if (data.rank > 0) data.rank.toString() else "?"

            entrance.onBind(this)
        }

        override fun onRecycle() {
            super.onRecycle()
            entrance.onRecycle(this)
        }


    }

}

enum class LeaderboardType {
    Global,
    Local
}
