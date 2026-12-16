package com.danielealbano.androidremotecontrolmcp.core.triggers

import android.graphics.drawable.Icon
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.danielealbano.androidremotecontrolmcp.R
import com.danielealbano.androidremotecontrolmcp.core.settings.SafetyMode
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
 * Quick Settings tile. Subtitle is the current [SafetyMode] name.
 * [SafetyMode.READ_ONLY] is inactive; Ask First and Full Auto are active. Click cycles the mode.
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
        actionDispatcher.dispatch(BuiltInAction.CYCLE_SAFETY_MODE.id)
    }

    private fun show(mode: SafetyMode) {
        qsTile.state = if (mode == SafetyMode.READ_ONLY) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        qsTile.subtitle = mode.name
        qsTile.label = getString(R.string.switchboard_tile_label)
        qsTile.icon = Icon.createWithResource(this, R.drawable.ic_switchboard_tile)
        qsTile.updateTile()
    }
}
