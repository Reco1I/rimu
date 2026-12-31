package com.osudroid.android

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.crashlytics.FirebaseCrashlytics

/**
 * Reports the game's crashes, of its Kotlin and Java code and of its native libraries, with Firebase
 * Crashlytics, for [com.osudroid.CrashReports].
 *
 * Firebase starts by itself with the application, before the activity, in the builds that have its
 * configuration: release builds made with a `google-services.json`, see `androidApp/build.gradle`. It sends
 * nothing until [setEnabled], which Crashlytics remembers for the next starts.
 */
object CrashReporter {

    /**
     * Whether this build has a Firebase project to report to.
     */
    @JvmStatic
    fun isAvailable(context: Context) = FirebaseApp.getApps(context).isNotEmpty()

    /**
     * Sends the reports from now on, or stops sending them and deletes the ones kept on the device, so that
     * turning them on later doesn't send crashes from before.
     */
    @JvmStatic
    fun setEnabled(isEnabled: Boolean) {
        val crashlytics = FirebaseCrashlytics.getInstance()
        crashlytics.isCrashlyticsCollectionEnabled = isEnabled

        if (!isEnabled) {
            crashlytics.deleteUnsentReports()
        }
    }

    /**
     * Sets a value sent with the reports from now on.
     */
    @JvmStatic
    fun setContext(key: String, value: String) = FirebaseCrashlytics.getInstance().setCustomKey(key, value)
}
