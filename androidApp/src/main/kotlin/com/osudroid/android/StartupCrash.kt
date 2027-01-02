package com.osudroid.android

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import com.osudroid.app.BuildConfig
import java.io.File
import java.io.IOException
import java.util.Date

/**
 * Tells why the game crashed when it did before its menu showed, on the device itself: Crashlytics only sends a
 * crash once it could fetch its settings from the network, which a game that never gets to start may never do.
 *
 * A start leaves a file until the menu shows ([onStarted]). When the next one finds it ([onStart]), the last didn't
 * get there, and if it's because the process crashed, [StartupCrashActivity] shows what's known of it: the stack
 * trace of an exception, which is written as it's thrown, or what Android keeps of a native crash or of a game that
 * didn't respond, from Android 11 on.
 *
 * Nothing of this uses the engine, which may be what crashes.
 */
object StartupCrash {

    private const val TAG = "StartupCrash"

    // The longest trace of a game not responding that's shown, whose first thread is the main one.
    private const val MAX_TRACE_LENGTH = 16_000

    private var isHandlerInstalled = false

    @Volatile
    private var isStarting = false


    /**
     * Called as the activity is made, before the engine is: shows the crash of the last start, if it did, and
     * watches this one.
     */
    @JvmStatic
    fun onStart(context: Context) {
        val application = context.applicationContext

        try {
            val report = takeReport(application)

            startFile(application).writeText(System.currentTimeMillis().toString())
            isStarting = true
            installHandler(application)

            if (report != null) {
                StartupCrashActivity.show(context, report)
            }
        } catch (e: Exception) {
            // Never what keeps the game from starting.
            Log.e(TAG, "Failed to look for a crash of the last start", e)
        }
    }

    /**
     * Called once the menu shows, or as the activity is left before: what fails from then on isn't the start's.
     */
    @JvmStatic
    fun onStarted(context: Context) {
        isStarting = false
        startFile(context).delete()
    }


    private fun startFile(context: Context) = File(context.noBackupFilesDir, "starting")

    private fun exceptionFile(context: Context) = File(context.noBackupFilesDir, "startup-crash.txt")

    private fun installHandler(context: Context) {
        if (isHandlerInstalled) {
            return
        }
        isHandlerInstalled = true

        val next = Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            // First: Crashlytics, which is next, waits for the network for a few seconds.
            if (isStarting) {
                try {
                    exceptionFile(context).writeText("Thread: ${thread.name}\n${Log.getStackTraceString(throwable).ifEmpty { throwable.toString() }}")
                } catch (e: IOException) {
                    Log.e(TAG, "Failed to write the crash", e)
                }
            }
            next?.uncaughtException(thread, throwable)
        }
    }

    // The report of the last start's crash, once, or null if it didn't crash.
    private fun takeReport(context: Context): String? {
        val startFile = startFile(context)
        val exceptionFile = exceptionFile(context)

        val startTime = startFile.takeIf { it.exists() }?.readText()?.toLongOrNull()
        val exception = exceptionFile.takeIf { it.exists() }?.readText()
        startFile.delete()
        exceptionFile.delete()

        startTime ?: return null

        val exit = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) describeExit(context, startTime) else null

        if (exception == null && exit == null) {
            return null
        }

        return buildString {
            appendLine("rimu! ${BuildConfig.VERSION_NAME} (${BuildConfig.BUILD_TYPE})")
            appendLine("${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}), ${Build.HARDWARE}")
            appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.SUPPORTED_ABIS.joinToString()}")
            appendLine("Build: ${Build.DISPLAY}")
            appendLine("Started: ${Date(startTime)}")
            exit?.let { appendLine().appendLine(it) }
            exception?.let { appendLine().appendLine(it) }
        }.trim()
    }

    // How the process of the start at startTime ended, as Android tells it, or null if it didn't crash.
    @RequiresApi(Build.VERSION_CODES.R)
    private fun describeExit(context: Context, startTime: Long): String? {
        val manager = context.getSystemService(ActivityManager::class.java) ?: return null

        val info = manager.getHistoricalProcessExitReasons(context.packageName, 0, 0)
            .firstOrNull { it.processName == context.applicationInfo.processName && it.timestamp >= startTime }
            ?: return null

        val reason = when (info.reason) {
            ApplicationExitInfo.REASON_CRASH -> "Exception"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "Native crash"
            ApplicationExitInfo.REASON_ANR -> "Not responding"
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "Initialization failure"
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Excessive resource usage"
            // Also how Android ends games in the background, which isn't a crash.
            ApplicationExitInfo.REASON_LOW_MEMORY -> "Low memory".takeIf { info.wasShown }
            ApplicationExitInfo.REASON_SIGNALED -> "Killed by signal ${info.status}".takeIf { info.wasShown }
            else -> null
        } ?: return null

        return buildString {
            appendLine("Exit: $reason, status ${info.status}, after ${info.timestamp - startTime} ms")
            info.description?.let { appendLine("Description: $it") }
            appendLine("Memory: ${info.pss / 1024} MB PSS, ${info.rss / 1024} MB RSS")
            describeTrace(info)?.let { appendLine().append(it) }
        }.trim()
    }

    private val ApplicationExitInfo.wasShown
        @RequiresApi(Build.VERSION_CODES.R)
        get() = importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE

    @RequiresApi(Build.VERSION_CODES.R)
    private fun describeTrace(info: ApplicationExitInfo): String? = try {
        when (info.reason) {
            ApplicationExitInfo.REASON_ANR -> info.traceInputStream?.bufferedReader()?.use { reader ->
                val buffer = CharArray(MAX_TRACE_LENGTH)
                var length = 0

                while (length < buffer.size) {
                    val read = reader.read(buffer, length, buffer.size - length)
                    if (read < 0) break
                    length += read
                }
                String(buffer, 0, length)
            }
            // Only given from Android 12 on.
            ApplicationExitInfo.REASON_CRASH_NATIVE -> info.traceInputStream?.use { Tombstone.describe(it.readBytes()) }
            else -> null
        }
    } catch (e: Exception) {
        "The trace couldn't be read: $e"
    }
}
