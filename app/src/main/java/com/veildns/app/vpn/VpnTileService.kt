package com.veildns.app.vpn

import android.content.ComponentName
import android.content.Context
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.veildns.app.MainActivity
import com.veildns.app.data.model.ConnectionState
import com.veildns.app.data.prefs.UserPreferencesRepository
import com.veildns.app.data.repository.ProviderRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import android.content.Intent
import javax.inject.Inject

@AndroidEntryPoint
class VpnTileService : TileService() {

    @Inject lateinit var stateHolder: VpnStateHolder
    @Inject lateinit var prefsRepository: UserPreferencesRepository
    @Inject lateinit var providerRepository: ProviderRepository

    private var tileScope: CoroutineScope? = null

    override fun onStartListening() {
        super.onStartListening()
        tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        tileScope?.launch {
            stateHolder.connectionState.collect { state ->
                renderTile(state)
            }
        }
    }

    override fun onStopListening() {
        tileScope?.cancel()
        tileScope = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        when (stateHolder.connectionState.value) {
            is ConnectionState.Connected,
            is ConnectionState.Connecting -> DnsVpnService.stop(this)

            is ConnectionState.Disconnected,
            is ConnectionState.Error -> {
                if (VpnService.prepare(this) == null) {
                    DnsVpnService.start(this)
                } else {
                    val intent = Intent(this, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        val pending = android.app.PendingIntent.getActivity(
                            this,
                            0,
                            intent,
                            android.app.PendingIntent.FLAG_IMMUTABLE,
                        )
                        startActivityAndCollapse(pending)
                    } else {
                        @Suppress("DEPRECATION")
                        startActivityAndCollapse(intent)
                    }
                }
            }
        }
    }

    private suspend fun renderTile(state: ConnectionState) {
        val tile = qsTile ?: return
        when (state) {
            is ConnectionState.Connected -> {
                tile.state = Tile.STATE_ACTIVE
                tile.label = "VeilDNS"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = state.provider.name
                }
            }

            is ConnectionState.Connecting -> {
                tile.state = Tile.STATE_ACTIVE
                tile.label = "VeilDNS"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = "Connecting…"
                }
            }

            is ConnectionState.Disconnected,
            is ConnectionState.Error -> {
                val prefs = prefsRepository.snapshot()
                val provider = providerRepository.getById(prefs.selectedProviderId)
                tile.state = Tile.STATE_INACTIVE
                tile.label = "VeilDNS"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = provider.name
                }
            }
        }
        tile.updateTile()
    }

    companion object {
        fun requestTileUpdate(context: Context) {
            runCatching {
                requestListeningState(
                    context,
                    ComponentName(context, VpnTileService::class.java),
                )
            }
        }
    }
}
