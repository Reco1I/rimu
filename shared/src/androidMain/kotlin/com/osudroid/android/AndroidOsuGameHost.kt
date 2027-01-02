package com.osudroid.android

import com.osudroid.beatmaplisting.BeatmapLink
import com.osudroid.beatmaplisting.BeatmapListing
import android.os.Build
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Intent
import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import androidx.core.content.FileProvider
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.CompletableDeferred
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.OpenableColumns
import android.view.KeyEvent
import com.osudroid.OsuGame
import com.osudroid.OsuGameHost
import com.osudroid.library.BeatmapCache
import com.osudroid.library.LibraryImport
import com.osudroid.debug.QuickPlay
import com.osudroid.data.DatabaseManager
import com.osudroid.settings.DataFolder
import com.osudroid.settings.OsuSettings
import com.osudroid.difficulty.BeatmapDifficultyCalculator
import com.osudroid.multiplayer.MultiplayerClient
import com.osudroid.multiplayer.api.LobbyAPI
import com.osudroid.resources.Res
import com.osudroid.ui.scenes.mainmenu.MainScene
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import com.reco1l.verktex.PlatformApplication
import com.reco1l.verktex.android.AndroidGameHost
import com.reco1l.verktex.localization.formatString
import com.reco1l.verktex.ui.toast.Toasts
import java.io.File
import java.io.IOException
import okio.Path
import okio.Path.Companion.toOkioPath
import okio.Path.Companion.toPath
import okio.buffer
import okio.sink
import okio.source
import com.osudroid.game.play.Player
import com.osudroid.replay.Replay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import com.osudroid.UpdateDispatcher

/**
 * The game's host on Android: the activity running the engine, which starts the game
 * ([OsuGame.start]), with the features of the game only Android has and what it was opened with (a
 * beatmap set, a skin or a replay, a room invite). `MainActivity`, in `:androidApp`, only launches it,
 * once the storage is accessible.
 */
abstract class AndroidOsuGameHost : AndroidGameHost(), OsuGameHost {

    // What the game was opened with and hasn't opened yet: a file (of this or another application)
    // or a room invite, opened once the game has started. Guarded by openedLock, as the game starts
    // on another thread than the activity's.
    private val openedLock = Any()
    private var openedFile: Uri? = null
    private var roomInviteLink: Uri? = null
    private var beatmapLink: BeatmapLink? = null
    private var isGameStarted = false


    //region Lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        OsuGame.isHeadless = false

        super.onCreate(savedInstanceState)
    }

    override fun onEngineInitialized() {
        // Before the game reads them: the data directory may be one other applications read.
        Settings.privateNames = OsuSettings.privateNames
        OsuGame.start()
    }

    override fun onEngineStarted() = OsuGame.onEngineStarted()

    override fun onGameStarted() {
        warnIfStorageIsLow()
        AccessibilityDetector.register(this)

        // TEMPORARY: debug shortcut straight into gameplay, see QuickPlay.
        val intent = intent
        val quickPlay = intent?.getStringExtra("quickplay")

        if (quickPlay != null) {
            // Once only, not again when the activity is recreated.
            intent.removeExtra("quickplay")

            if (QuickPlay.start(quickPlay, intent.getBooleanExtra("autoplay", true))) {
                return
            }
        }

        synchronized(openedLock) { isGameStarted = true }
        openWhatTheGameWasOpenedWith()
    }

    override fun onStart() {
        parseIntent(intent)
        super.onStart()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)

        // Before the game has started, it's opened once it has.
        if (parseIntent(intent)) {
            openWhatTheGameWasOpenedWith()
        }
    }

    override fun onResume() {
        super.onResume()

        // Back from the settings where access to all files is granted, see requestStorageAccess.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            completeStorageRequest()
        }

        if (isInMultiWindowMode) {
            MultiWindowAlert.show(::finish)
        }
    }

    override fun onDestroy() {
        // Before the engine is disposed of: the game may still be loading, and the activity may be made again.
        OsuGame.onEngineStopping()

        super.onDestroy()
        AccessibilityDetector.unregister(this)
    }

    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)

        if (isInMultiWindowMode) {
            MultiWindowAlert.show(::finish)
        } else {
            MultiWindowAlert.hide()
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        // Keys sent by an accessibility service that plays for the player are ignored.
        if (AccessibilityDetector.isIllegalServiceDetected) {
            return false
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)

        if (level >= TRIM_MEMORY_BACKGROUND) {
            Logger.i("AndroidOsuGameHost", "onTrimMemory: Clearing resources (level=$level)")

            OsuGame.scope.launch {
                BeatmapDifficultyCalculator.clearCache()
                BeatmapCache.clear()
            }
        }
    }

    //endregion


    //region Startup

    // Tells the player when less than 512 MiB are left, which isn't exact but tells low storage apart.
    private fun warnIfStorageIsLow() {
        val available = StatFs(Environment.getDataDirectory().path).availableBytes.toDouble()
        val gibibytes = formatString("%.2f", available / GIBIBYTE)

        if (available < 0.5 * GIBIBYTE) {
            Toasts.showLong(Res.string.message_low_storage_space.format(gibibytes))
        }
        Logger.i("AndroidOsuGameHost", "Free space: $gibibytes GiB")
    }

    //endregion


    //region Opened files

    /**
     * Reads what [intent] opened the game with, consuming it.
     *
     * @return Whether it opened the game with something.
     */
    private fun parseIntent(intent: Intent?): Boolean {
        if (intent == null || intent.action != Intent.ACTION_VIEW) {
            return false
        }

        val data = intent.data ?: return false

        synchronized(openedLock) {
            if (data.toString().startsWith(LobbyAPI.INVITE_HOST)) {
                roomInviteLink = data
            } else if (data.scheme == BeatmapLink.SCHEME) {
                beatmapLink = BeatmapLink.parse(data.toString()) ?: return false
            } else if (data.scheme == ContentResolver.SCHEME_FILE || data.scheme == ContentResolver.SCHEME_CONTENT) {
                openedFile = data
            }
        }

        // Consumed, so that onStart and onResume don't read it again.
        intent.action = Intent.ACTION_MAIN
        return true
    }

    // Opens the room invite, the osu:// link or the file the game was opened with, once the game has
    // started: a link's beatmap set is shown in the listing, a replay is played, an archive (a beatmap
    // set or a skin) imported.
    private fun openWhatTheGameWasOpenedWith() {
        val (inviteLink, file) = synchronized(openedLock) {
            if (!isGameStarted) {
                return
            }
            (roomInviteLink to openedFile).also {
                roomInviteLink = null
                openedFile = null
            }
        }

        val beatmapLink = synchronized(openedLock) { beatmapLink.also { beatmapLink = null } }

        if (beatmapLink != null) {
            Verktex.scheduleOnUpdate {
                // Gameplay is left first, as for an invite.
                (Verktex.scene as? Player)?.loader?.quit()
                BeatmapListing.show(beatmapLink)
            }
        }

        if (inviteLink != null) {
            if (!MultiplayerClient.isAvailable) {
                Toasts.showLong("Multiplayer isn't available yet.")
                return
            }
            Verktex.scheduleOnUpdate {
                // Gameplay is left first, its state would linger in the lobby.
                (Verktex.scene as? Player)?.loader?.quit()
                MultiplayerClient.connectFromLink(inviteLink.pathSegments)
            }
            return
        }

        file ?: return

        OsuGame.scope.launch {
            val isCopy = file.scheme != ContentResolver.SCHEME_FILE

            // A path of the shared storage is only read with access to it.
            if (!isCopy && !requestStorageAccess()) {
                withContext(UpdateDispatcher) { Toasts.showLong(STORAGE_ACCESS_NEEDED) }
                return@launch
            }
            val path = if (isCopy) copyContentUriToCache(file) else file.path

            when {
                path == null -> Unit
                Replay.isReplayFilename(path) -> withContext(UpdateDispatcher) { MainScene.watchReplay(path) }
                // Imports keep the archive: the copy in the cache is only kept until it's imported.
                else -> LibraryImport.importFiles(listOf(path.toPath()), deleteAfter = isCopy)
            }
        }
    }

    // Copies a file another application opened the game with to the cache, as it has no path.
    private fun copyContentUriToCache(uri: Uri): String? {
        var displayName: String? = null

        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    displayName = cursor.getString(0)
                }
            }
        } catch (e: IllegalArgumentException) {
            Logger.e("AndroidOsuGameHost", "Cannot query the display name of $uri", e)
        } catch (e: SecurityException) {
            Logger.e("AndroidOsuGameHost", "Cannot query the display name of $uri", e)
        }

        val fileName = displayName?.takeIf { it.isNotEmpty() }?.let {
            // Without the folders a malicious provider might include.
            File(it).name
        } ?: run {
            val mimeType = try {
                contentResolver.getType(uri)
            } catch (e: SecurityException) {
                Logger.e("AndroidOsuGameHost", "Cannot query the MIME type of $uri", e)
                null
            }

            val extension = when (mimeType) {
                "application/x-osu-beatmap-archive" -> ".osz"
                "application/x-osu-skin-archive" -> ".osk"
                else -> ".zip"
            }
            "import_${System.currentTimeMillis()}$extension"
        }

        val file = File(cacheDir, fileName)

        try {
            if (!file.canonicalPath.startsWith(cacheDir.canonicalPath + File.separator)) {
                Logger.e("AndroidOsuGameHost", "Rejected an unsafe display name: $displayName")
                return null
            }
        } catch (e: IOException) {
            Logger.e("AndroidOsuGameHost", "Failed to resolve $file", e)
            return null
        }

        fun fail(e: Exception): String? {
            Logger.e("AndroidOsuGameHost", "Failed to copy $uri", e)
            Toasts.show(Res.string.import_failed_open_file)
            return null
        }

        return try {
            val input = contentResolver.openInputStream(uri)

            if (input == null) {
                Toasts.show(Res.string.import_failed_open_file)
                return null
            }

            input.source().use { source -> file.sink().buffer().use { it.writeAll(source) } }
            file.absolutePath
        } catch (e: IOException) {
            fail(e)
        } catch (e: SecurityException) {
            fail(e)
        }
    }

    //endregion


    //region Features

    /**
     * The type of the application's build (its `BuildConfig.BUILD_TYPE`), which this module, a
     * library, can't read.
     */
    protected abstract val buildType: String

    override val platformApplication: PlatformApplication
        get() = super.platformApplication.copy(buildType = buildType)

    override fun verifyFileIntegrity() = AndroidAssetIntegrity.verify(this)

    override val canRestart: Boolean
        get() = true

    //region Data folder

    // Read as the engine is initialized, before the settings and the database.
    override val dataDirectory: Path
        get() = dataFolder.current

    override val dataFolder: DataFolder
        get() = processDataFolder ?: createDataFolder().also { processDataFolder = it }

    @Suppress("DEPRECATION")
    private fun createDataFolder(): DataFolder {
        val isMounted = Environment.getExternalStorageState() == Environment.MEDIA_MOUNTED
        // Debug and profile builds are another application, whose files the release's wouldn't know.
        val name = if (packageName.endsWith(".debug")) "rimu-debug" else "rimu"

        return DataFolder(
            privateDirectory = filesDir.toOkioPath(),
            sharedDirectory = if (isMounted) Environment.getExternalStorageDirectory().toOkioPath() / name else null,
            databaseName = DatabaseManager.fileName(buildType)
        ).apply { resolve(hasStorageAccess) }
    }

    //endregion

    //region Storage access

    // Android 11 and newer: access to all files, granted in the system's settings. Older: the storage permission.
    override val hasStorageAccess: Boolean
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }

    // From Android 11 the shared storage lists its folders to every application, their files only with access.
    override val canSeeSharedFolders: Boolean
        get() = hasStorageAccess || Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    // The request being made, completed with whether access was granted. Guarded by storageLock.
    private val storageLock = Any()
    private var storageRequest: CompletableDeferred<Boolean>? = null

    private val storagePermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        completeStorageRequest()
    }

    override suspend fun requestStorageAccess(): Boolean {
        if (hasStorageAccess) {
            return true
        }

        val (request, isNew) = synchronized(storageLock) {
            storageRequest?.let { it to false } ?: CompletableDeferred<Boolean>().also { storageRequest = it }.let { it to true }
        }

        if (isNew) {
            Platform.runOnMainThread {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        // Completed in onResume, once the player is back from the settings.
                        startActivity(Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
                    } else {
                        storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    }
                } catch (e: ActivityNotFoundException) {
                    Logger.e("AndroidOsuGameHost", "Failed to ask for storage access", e)
                    completeStorageRequest()
                }
            }
        }

        return request.await()
    }

    private fun completeStorageRequest() {
        val request = synchronized(storageLock) { storageRequest.also { storageRequest = null } }
        request?.complete(hasStorageAccess)
    }

    //endregion

    // The releases' APK is the release build's: debug and profile builds are other applications, signed with another key.
    override val canInstallUpdates: Boolean
        get() = buildType == "release"

    override fun installUpdate(file: Path) = Platform.runOnMainThread {
        val uri = FileProvider.getUriForFile(this, "$packageName.updates", file.toFile())

        try {
            startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: ActivityNotFoundException) {
            Logger.e("AndroidOsuGameHost", "Failed to open the installer", e)
        }
    }

    override fun restart() {
        Settings.flush()

        Platform.runOnMainThread {
            // This activity again, in a new task and a new process, so the engine starts over and reads the settings
            // it only reads when it starts (the graphics and audio backends).
            startActivity(Intent.makeRestartActivityTask(ComponentName(this, javaClass)))
            Runtime.getRuntime().exit(0)
        }
    }

    //endregion


    private companion object {
        // The process's, not the activity's: the folder can't change while the database and the settings are open.
        var processDataFolder: DataFolder? = null

        const val GIBIBYTE = 1073741824.0

        const val STORAGE_ACCESS_NEEDED = "rimu! needs access to the storage to open this file."
    }
}
