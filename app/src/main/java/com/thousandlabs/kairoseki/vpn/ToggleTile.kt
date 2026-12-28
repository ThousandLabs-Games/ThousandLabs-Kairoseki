package com.thousandlabs.kairoseki.vpn

import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.thousandlabs.kairoseki.data.Prefs
import com.thousandlabs.kairoseki.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Bouton « Kairoseki » dans les réglages rapides (volet de notifications). */
class ToggleTile : TileService() {
    private var watcher: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        Prefs.init(this)
        watcher = CoroutineScope(Dispatchers.Main).launch {
            FilterVpnService.running.collect { refresh(it) }
        }
    }

    override fun onStopListening() {
        watcher?.cancel()
        watcher = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        if (FilterVpnService.running.value) {
            FilterVpnService.stop(this)
        } else if (VpnService.prepare(this) == null) {
            FilterVpnService.start(this)
        } else {
            // première fois : Android doit afficher sa demande d'autorisation dans l'appli
            val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
            } else {
                @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
                startActivityAndCollapse(intent)
            }
        }
    }

    private fun refresh(on: Boolean) {
        val tile = qsTile ?: return
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "Kairoseki"
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = if (on) "Protection active" else "Désactivé"
        tile.updateTile()
    }
}
