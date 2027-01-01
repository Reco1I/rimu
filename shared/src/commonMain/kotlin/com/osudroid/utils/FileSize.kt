package com.osudroid.utils

import com.reco1l.verktex.localization.formatString

/**
 * A size in [bytes] as it's shown to the player, in the largest unit it has one of, from KB to GB.
 */
fun formatFileSize(bytes: Long): String {
    val kibibytes = bytes / 1024.0
    val mebibytes = kibibytes / 1024

    return when {
        mebibytes < 1 -> formatString("%.0f KB", kibibytes)
        mebibytes < 1024 -> formatString("%.0f MB", mebibytes)
        else -> formatString("%.1f GB", mebibytes / 1024)
    }
}
