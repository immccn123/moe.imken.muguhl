package moe.imken.muguhl.services

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import moe.imken.muguhl.MainActivity
import moe.imken.muguhl.R

@RequiresApi(Build.VERSION_CODES.N)
class CoverToggleTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (!Settings.canDrawOverlays(this)) {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pendingIntent = PendingIntent.getActivity(
                    this,
                    10,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pendingIntent)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
            return
        }

        FloatWindowService.toggleCoverVisibility(this)
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val visible = FloatWindowService.OverlayState.running &&
            FloatWindowService.OverlayState.coverVisible
        tile.state = if (visible) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.tile_cover_toggle)
        tile.icon = Icon.createWithResource(
            this,
            if (visible) R.drawable.ic_visibility_24 else R.drawable.ic_visibility_off_24
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = getString(
                if (visible) R.string.status_cover_visible else R.string.status_cover_hidden
            )
        }
        tile.updateTile()
    }
}
