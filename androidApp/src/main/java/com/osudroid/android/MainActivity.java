package com.osudroid.android;

import android.os.Bundle;

import com.osudroid.app.BuildConfig;

/**
 * The game's activity, which launches it: the game and its host are {@link AndroidOsuGameHost}'s. Access to the
 * storage is only asked for when the game needs it ({@link AndroidOsuGameHost#requestStorageAccess}).
 */
public class MainActivity extends AndroidOsuGameHost {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Before the engine, which may be what crashes.
        StartupCrash.onStart(this);
        super.onCreate(savedInstanceState);
    }

    @Override
    public void onGameStarted() {
        StartupCrash.onStarted(this);
        super.onGameStarted();
    }

    @Override
    protected void onDestroy() {
        // Not when it's made again, which starts the game over.
        if (isFinishing()) {
            StartupCrash.onStarted(this);
        }
        super.onDestroy();
    }

    @Override
    protected String getBuildType() {
        return BuildConfig.BUILD_TYPE;
    }

    @Override
    public boolean getCanReportCrashes() {
        return CrashReporter.isAvailable(this);
    }

    @Override
    public void setCrashReporting(boolean isEnabled) {
        if (getCanReportCrashes()) {
            CrashReporter.setEnabled(isEnabled);
        }
    }

    @Override
    public void setCrashContext(String key, String value) {
        if (getCanReportCrashes()) {
            CrashReporter.setContext(key, value);
        }
    }
}
