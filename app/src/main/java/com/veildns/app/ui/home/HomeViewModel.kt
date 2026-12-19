package com.veildns.app.ui.home

import android.content.Context
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veildns.app.data.catalog.BuiltInProviders
import com.veildns.app.data.model.ConnectionState
import com.veildns.app.data.model.DnsProvider
import com.veildns.app.data.model.ProtocolMode
import com.veildns.app.data.prefs.UserPreferences
import com.veildns.app.data.prefs.UserPreferencesRepository
import com.veildns.app.data.repository.ProviderRepository
import com.veildns.app.vpn.DnsVpnService
import com.veildns.app.vpn.LatencyTester
import com.veildns.app.vpn.VpnStateHolder
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val connectionState: ConnectionState = ConnectionState.Disconnected,
    val activeProvider: DnsProvider = BuiltInProviders.defaultProvider,
    val providers: List<DnsProvider> = BuiltInProviders.all,
    val protocolMode: ProtocolMode = ProtocolMode.DOH,
    val latenciesMs: Map<String, Long?> = emptyMap(),
    val isTestingLatency: Boolean = false,
    val uptimeFormatted: String = "00:00:00",
    val showPrivateDnsWarning: Boolean = false,
    val dynamicColorEnabled: Boolean = false,
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val stateHolder: VpnStateHolder,
    private val prefsRepository: UserPreferencesRepository,
    private val providerRepository: ProviderRepository,
    private val latencyTester: LatencyTester,
) : ViewModel() {

    private val isTestingLatency = MutableStateFlow(false)

    private val uptimeTicker = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(1000L)
        }
    }

    init {
        refreshPrivateDnsStatus()
    }

    val uiState: StateFlow<HomeUiState> = combine(
        stateHolder.connectionState,
        providerRepository.allProviders,
        prefsRepository.preferences,
        stateHolder.latenciesMs,
        combine(isTestingLatency, stateHolder.privateDnsConflict, uptimeTicker) { testing, conflict, now ->
            Triple(testing, conflict, now)
        },
    ) { connState, providers, prefs: UserPreferences, latencies, (testing, conflict, nowMs) ->
        val selectedProvider = providers.firstOrNull { it.id == prefs.selectedProviderId }
            ?: BuiltInProviders.defaultProvider
        val uptime = if (connState is ConnectionState.Connected) {
            formatDuration((nowMs - connState.connectedAtEpochMs).coerceAtLeast(0L))
        } else {
            "00:00:00"
        }

        HomeUiState(
            connectionState = connState,
            activeProvider = selectedProvider,
            providers = providers,
            protocolMode = prefs.protocolMode,
            latenciesMs = latencies,
            isTestingLatency = testing,
            uptimeFormatted = uptime,
            showPrivateDnsWarning = conflict && !prefs.privateDnsBannerDismissed,
            dynamicColorEnabled = prefs.dynamicColorEnabled,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = HomeUiState(),
    )

    fun refreshPrivateDnsStatus() {
        val privateDnsMode = runCatching {
            Settings.Global.getString(context.contentResolver, "private_dns_mode")
        }.getOrNull()
        stateHolder.setPrivateDnsConflict(privateDnsMode == "hostname")
    }

    fun dismissPrivateDnsBanner() {
        viewModelScope.launch {
            prefsRepository.setPrivateDnsBannerDismissed(true)
        }
    }

    fun onStartVpn() {
        DnsVpnService.start(context)
    }

    fun onStopVpn() {
        DnsVpnService.stop(context)
    }

    fun selectProvider(provider: DnsProvider) {
        viewModelScope.launch {
            prefsRepository.setSelectedProviderId(provider.id)
            val current = stateHolder.connectionState.value
            if (current is ConnectionState.Connected || current is ConnectionState.Connecting) {
                DnsVpnService.reconfigure(context)
            }
        }
    }

    fun runSpeedTest() {
        if (isTestingLatency.value) return
        viewModelScope.launch {
            isTestingLatency.value = true
            try {
                val providers = uiState.value.providers
                val mode = uiState.value.protocolMode
                latencyTester.testAll(providers, mode) { providerId, latencyMs ->
                    stateHolder.updateLatency(providerId, latencyMs)
                }
            } finally {
                isTestingLatency.value = false
            }
        }
    }

    fun saveCustomProvider(
        id: String?,
        name: String,
        description: String,
        dohUrl: String,
        primaryIpv4: String,
        secondaryIpv4: String,
        primaryIpv6: String,
        secondaryIpv6: String,
    ) {
        viewModelScope.launch {
            val saved = providerRepository.saveCustomProvider(
                id = id,
                name = name,
                description = description,
                dohUrl = dohUrl,
                primaryIpv4 = primaryIpv4,
                secondaryIpv4 = secondaryIpv4,
                primaryIpv6 = primaryIpv6,
                secondaryIpv6 = secondaryIpv6,
            )
            // Select the newly saved provider automatically when creating a new one
            if (id == null) {
                prefsRepository.setSelectedProviderId(saved.id)
            } else if (uiState.value.activeProvider.id == id &&
                stateHolder.connectionState.value is ConnectionState.Connected
            ) {
                DnsVpnService.reconfigure(context)
            }
        }
    }

    fun deleteCustomProvider(provider: DnsProvider) {
        viewModelScope.launch {
            providerRepository.deleteCustomProvider(provider.id)
            if (uiState.value.activeProvider.id == provider.id) {
                prefsRepository.setSelectedProviderId(BuiltInProviders.DEFAULT_PROVIDER_ID)
                if (stateHolder.connectionState.value is ConnectionState.Connected) {
                    DnsVpnService.reconfigure(context)
                }
            }
        }
    }

    private fun formatDuration(durationMs: Long): String {
        val totalSeconds = durationMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return "%02d:%02d:%02d".format(hours, minutes, seconds)
    }
}
