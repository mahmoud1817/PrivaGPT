package com.privagpt.mobile.ui.screens

/** Keep setup exclusive to clean installs, not updates to an existing configuration. */
internal object FirstRunPolicy {
    fun shouldShow(completed: Boolean, firstInstallTime: Long, lastUpdateTime: Long): Boolean =
        !completed && firstInstallTime > 0 && firstInstallTime == lastUpdateTime
}
