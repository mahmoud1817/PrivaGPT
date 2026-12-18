package com.privagpt.mobile

internal const val PRIVA_DASHBOARD_TAB = 4
internal const val PRIVA_CHAT_TAB = 0
internal const val PRIVA_ASSISTANT_TAB = 1
internal const val PRIVA_FILES_TAB = 2
internal const val PRIVA_SETTINGS_TAB = 7
internal const val PRIVA_LEGACY_TOOLS_TAB = 3

internal val PRIVA_TAB_ORDER = listOf(
    PRIVA_DASHBOARD_TAB, PRIVA_CHAT_TAB, PRIVA_ASSISTANT_TAB, PRIVA_FILES_TAB, PRIVA_SETTINGS_TAB
)

internal fun initialPrivaTab(requested: Int): Int = when (requested) {
    PRIVA_LEGACY_TOOLS_TAB -> PRIVA_ASSISTANT_TAB
    in PRIVA_TAB_ORDER -> requested
    else -> PRIVA_DASHBOARD_TAB
}

internal fun isPrivaTabRequest(requested: Int): Boolean =
    requested == PRIVA_LEGACY_TOOLS_TAB || requested in PRIVA_TAB_ORDER
