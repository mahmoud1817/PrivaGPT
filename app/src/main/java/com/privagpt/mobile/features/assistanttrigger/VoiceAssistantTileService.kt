package com.privagpt.mobile.features.assistanttrigger

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * 1-tap Quick Settings Tile ("PrivaGPT AI") launching the floating [AssistantPopupActivity]
 * over whichever app the user is viewing.
 */
class VoiceAssistantTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = if (AssistantShortcutPolicy.isEnabled(this@VoiceAssistantTileService))
                Tile.STATE_ACTIVE else Tile.STATE_UNAVAILABLE
            label = "PrivaGPT AI"
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        if (!AssistantShortcutPolicy.isEnabled(this)) return
        val intent = AssistantPopupActivity.newSystemVoiceEntryIntent(this, autoStartVoice = true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                410,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            @SuppressLint("StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(intent)
        }
    }
}
