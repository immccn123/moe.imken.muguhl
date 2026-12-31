package moe.imken.muguhl.services

import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import moe.imken.muguhl.R
import moe.imken.muguhl.presets.PresetManager

@RequiresApi(Build.VERSION_CODES.N)
class CoverLockTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        FloatWindowService.toggleLockAll(this)
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val pm = PresetManager(this)
        val allLocked = pm.isPosLocked() && pm.isSizeLocked()

        tile.state = if (allLocked) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.tile_cover_lock)
        tile.icon = Icon.createWithResource(
            this,
            if (allLocked) R.drawable.ic_lock_24 else R.drawable.ic_lock_open_24
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = getString(
                if (allLocked) R.string.status_locked_all else R.string.status_unlocked
            )
        }
        tile.updateTile()
    }
}
