package com.skydivephone.app.service

import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Quick Settings Tile letting users summon or dismiss the SkyDive floating bar from any app.
 */
class SkyDiveTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        val active = SkyDiveOverlayService.sessionState.value.isOverlayVisible
        val intent = Intent(this, SkyDiveOverlayService::class.java).apply {
            action = if (active) SkyDiveOverlayService.ACTION_STOP else SkyDiveOverlayService.ACTION_SHOW
        }
        if (active) {
            startService(intent)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
        qsTile?.apply {
            state = if (active) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
            updateTile()
        }
    }

    private fun updateTile() {
        qsTile?.apply {
            state = if (SkyDiveOverlayService.sessionState.value.isOverlayVisible) {
                Tile.STATE_ACTIVE
            } else {
                Tile.STATE_INACTIVE
            }
            label = "SkyDive"
            updateTile()
        }
    }
}
