package com.osudroid

import com.reco1l.verktex.Platform
import kotlin.jvm.JvmStatic

object BuildType {
    @JvmStatic
    fun hasOnlineAccess(): Boolean {
        return Platform.application.buildType == "release"
    }
}
