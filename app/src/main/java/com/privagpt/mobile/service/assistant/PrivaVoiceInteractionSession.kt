package com.privagpt.mobile.service.assistant

import android.content.Context
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.view.View
import com.privagpt.mobile.core.security.SecureKeyStore
import com.privagpt.mobile.features.assistanttrigger.AssistantPopupActivity
import com.privagpt.mobile.features.assistanttrigger.AssistantShortcutPolicy

/** The system gesture opens a voice-only composer. Ignore Android assist/screenshot callbacks. */
class PrivaVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {
    override fun onCreateContentView(): View = View(context)

    override fun onPrepareShow(args: Bundle?, showFlags: Int) {
        super.onPrepareShow(args, showFlags)
        setUiEnabled(AssistantShortcutPolicy.isEnabled(context))
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        if (!AssistantShortcutPolicy.isEnabled(context)) {
            finish()
            return
        }
        val autoVoice = runCatching { SecureKeyStore.readAutoVoiceOnAssist(context) }.getOrDefault(false)
        val intent = AssistantPopupActivity.newSystemVoiceEntryIntent(context, autoVoice)
        runCatching { startAssistantActivity(intent) }
            .onFailure { runCatching { context.startActivity(intent) } }
        finish()
    }
}
