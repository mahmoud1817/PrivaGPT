package com.privagpt.mobile.service.assistant

import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession

/**
 * Lightweight `:core` process VoiceInteractionService allowing PrivaGPT to register
 * as the official `android.app.role.ASSISTANT`.
 */
class PrivaVoiceInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
        setDisabledShowContext(
            VoiceInteractionSession.SHOW_WITH_ASSIST or VoiceInteractionSession.SHOW_WITH_SCREENSHOT
        )
    }
}
