package com.wolfplayz.obsremote.tile

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import android.os.Build
import com.wolfplayz.obsremote.ObsApp
import com.wolfplayz.obsremote.data.model.ConnStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** Quick Settings tile: one-tap start/stop recording. */
class RecordTile : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var stateJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        stateJob = scope.launch {
            ObsApp.repository.state.collectLatest { state ->
                val tile = qsTile ?: return@collectLatest
                tile.state = when {
                    state.status != ConnStatus.CONNECTED -> Tile.STATE_UNAVAILABLE
                    state.record.active -> Tile.STATE_ACTIVE
                    else -> Tile.STATE_INACTIVE
                }
                tile.label = when {
                    state.status != ConnStatus.CONNECTED -> "OBS: not connected"
                    state.record.active && state.record.paused -> "OBS: recording paused"
                    state.record.active -> "OBS: recording"
                    else -> "OBS: start recording"
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = if (state.stream.active) "LIVE" else null
                }
                tile.updateTile()
            }
        }
    }

    override fun onClick() {
        super.onClick()
        val repo = ObsApp.repository
        if (repo.state.value.status != ConnStatus.CONNECTED) {
            Toast.makeText(this, "Not connected to OBS", Toast.LENGTH_SHORT).show()
            return
        }
        repo.externalToggleRecord()
    }

    override fun onStopListening() {
        stateJob?.cancel()
        stateJob = null
        super.onStopListening()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
