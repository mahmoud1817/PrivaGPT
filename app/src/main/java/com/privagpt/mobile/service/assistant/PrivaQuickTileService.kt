package com.privagpt.mobile.service.assistant

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.privagpt.mobile.features.assistanttrigger.AssistantShortcutPolicy
import com.privagpt.mobile.features.screenportal.ScreenPortalActivity

/**
 * Reliable 1-tap Quick Settings fallback for OEM ROMs where hardware
 * assistant triggers are intercepted by the stock assistant.
 */
class PrivaQuickTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = if (AssistantShortcutPolicy.isEnabled(this@PrivaQuickTileService)) Tile.STATE_INACTIVE else Tile.STATE_UNAVAILABLE
            label = "PrivaGPT Screen"
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        if (!AssistantShortcutPolicy.isEnabled(this)) return
        val intent = Intent(this, ScreenPortalActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(ScreenPortalActivity.EXTRA_CAPTURE_VIA_SHIZUKU, true)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                404,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            @SuppressLint("StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(intent)
        }
    }
}
