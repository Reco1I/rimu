package com.osudroid.android;

import com.osudroid.app.BuildConfig;

/**
 * The game's activity, which launches it: the game and its host are {@link AndroidOsuGameHost}'s. Access to the
 * storage is only asked for when the game needs it ({@link AndroidOsuGameHost#requestStorageAccess}).
 */
public class MainActivity extends AndroidOsuGameHost {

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
