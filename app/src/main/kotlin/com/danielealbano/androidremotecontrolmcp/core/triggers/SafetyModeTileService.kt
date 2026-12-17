package com.danielealbano.androidremotecontrolmcp.core.triggers

import android.graphics.drawable.Icon
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.danielealbano.androidremotecontrolmcp.R
import com.danielealbano.androidremotecontrolmcp.core.safety.SafetyMode
import com.danielealbano.androidremotecontrolmcp.core.settings.SwitchboardSettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Quick Settings tile. Subtitle is the friendly safety-mode name.
 * [SafetyMode.READ_ONLY] is inactive; Ask First and Full Auto are active.
 * Click unlocks the device, then runs the action mapped to [TriggerSlot.QS_TILE].
 */
@AndroidEntryPoint
class SafetyModeTileService : TileService() {
    @Inject lateinit var settings: SwitchboardSettingsRepository

    @Inject lateinit var actionDispatcher: ActionDispatcher

    private val listenScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var listenJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        listenJob?.cancel()
        listenJob =
            listenScope.launch {
                settings.safetyMode.collect { mode -> show(mode) }
            }
    }

    override fun onStopListening() {
        listenJob?.cancel()
        listenJob = null
        super.onStopListening()
    }

    override fun onDestroy() {
        listenJob?.cancel()
        listenScope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        unlockAndRun {
            actionDispatcher.dispatchMappedSlot(TriggerSlot.QS_TILE)
        }
    }

    private fun show(mode: SafetyMode) {
        val tile = qsTile ?: return
        tile.state = if (mode == SafetyMode.READ_ONLY) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        tile.subtitle = mode.displayName()
        tile.label = getString(R.string.switchboard_tile_label)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_switchboard_tile)
        tile.updateTile()
    }
}
