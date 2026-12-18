package com.privagpt.mobile.features.assistanttrigger

internal enum class VoiceEntryMode { ONE_QUESTION, FLOATING }
internal enum class VoiceEntryAction { STOP, MICROPHONE, OVERLAY, NOTIFICATIONS, ASK, START }

internal object VoiceAssistantEntryPolicy {
    fun action(
        mode: VoiceEntryMode,
        running: Boolean,
        hasMic: Boolean,
        overlayAllowed: Boolean,
        notificationsAllowed: Boolean
    ): VoiceEntryAction = when {
        running -> VoiceEntryAction.STOP
        !hasMic -> VoiceEntryAction.MICROPHONE
        mode == VoiceEntryMode.ONE_QUESTION -> VoiceEntryAction.ASK
        !overlayAllowed -> VoiceEntryAction.OVERLAY
        !notificationsAllowed -> VoiceEntryAction.NOTIFICATIONS
        else -> VoiceEntryAction.START
    }
}
