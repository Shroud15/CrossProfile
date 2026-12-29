package com.shroud.crossprofile.trigger

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.shroud.crossprofile.R
import com.shroud.crossprofile.core.model.TriggerSource
import com.shroud.crossprofile.core.util.SafeLogger
import com.shroud.crossprofile.pipeline.PipelineController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Android Quick Settings Tile that triggers direct screenshot capture (zero MediaProjection popup!)
 * via [DirectScreenshotTrigger].
 */
class CrossProfileTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var stateJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        refreshTileState()
        stateJob?.cancel()
        stateJob = scope.launch {
            PipelineController.state.collectLatest { state ->
                updateTileAppearance(active = state.isRunning)
            }
        }
    }

    override fun onStopListening() {
        stateJob?.cancel()
        stateJob = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        if (PipelineController.state.value.isRunning) {
            SafeLogger.i(TAG, "Ignoring tile tap while identification is already running")
            refreshTileState()
            return
        }

        updateTileAppearance(active = true)

        // Explicitly exit/collapse the notification shade back to the current app screen FIRST,
        // wait until the transition finishes, and ONLY THEN capture the screenshot!
        val dismissed = com.shroud.crossprofile.platform.CrossProfileAccessibilityService.dismissNotificationShade()
        if (!dismissed) {
            // Fallback for older APIs or when AccessibilityService isn't connected yet
            @Suppress("DEPRECATION")
            runCatching { sendBroadcast(android.content.Intent(android.content.Intent.ACTION_CLOSE_SYSTEM_DIALOGS)) }
        }
        scope.launch {
            delay(520L)
            DirectScreenshotTrigger.trigger(this@CrossProfileTileService, TriggerSource.QUICK_SETTINGS_TILE)
        }
    }

    private fun refreshTileState() {
        val state = PipelineController.state.value
        updateTileAppearance(active = state.isRunning)
    }

    private fun updateTileAppearance(active: Boolean) {
        val tile = qsTile ?: return
        tile.label = getString(R.string.app_name)
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = null
        }
        tile.updateTile()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "CrossProfileTile"
    }
}
