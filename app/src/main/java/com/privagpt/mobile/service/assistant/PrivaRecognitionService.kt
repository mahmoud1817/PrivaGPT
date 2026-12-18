package com.privagpt.mobile.service.assistant

import android.content.Intent
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/**
 * Lightweight `:core` RecognitionService companion required by Android's
 * `VoiceInteractionServiceInfo` parser for clean `ROLE_ASSISTANT` registration.
 */
class PrivaRecognitionService : RecognitionService() {

    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        listener?.error(SpeechRecognizer.ERROR_CLIENT)
    }

    override fun onCancel(listener: Callback?) = Unit

    override fun onStopListening(listener: Callback?) = Unit
}
