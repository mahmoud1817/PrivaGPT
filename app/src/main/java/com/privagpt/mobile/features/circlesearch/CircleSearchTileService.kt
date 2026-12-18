package com.privagpt.mobile.features.circlesearch

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Quick Settings Tile launching Circle Search over the active app after collapsing the shade. */
class CircleSearchTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = "Circle Search"
            updateTile()
        }
    }

    @Suppress("DEPRECATION")
    override fun onClick() {
        super.onClick()
        val intent = Intent(this, CircleSearchEntryActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 4115, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @SuppressLint("StartActivityAndCollapseDeprecated") // Only executed on API 29–33.
            startActivityAndCollapse(intent)
        }
    }
}
