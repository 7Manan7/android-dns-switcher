package com.veildns.app.vpn

import com.veildns.app.data.model.ConnectionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class VpnStateHolder @Inject constructor() {

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _latenciesMs = MutableStateFlow<Map<String, Long?>>(emptyMap())
    val latenciesMs: StateFlow<Map<String, Long?>> = _latenciesMs.asStateFlow()

    private val _privateDnsConflict = MutableStateFlow(false)
    val privateDnsConflict: StateFlow<Boolean> = _privateDnsConflict.asStateFlow()

    fun setConnectionState(state: ConnectionState) {
        _connectionState.value = state
    }

    fun updateLatency(providerId: String, latencyMs: Long?) {
        _latenciesMs.update { current -> current + (providerId to latencyMs) }
    }

    fun setLatencies(results: Map<String, Long?>) {
        _latenciesMs.value = results
    }

    fun setPrivateDnsConflict(hasConflict: Boolean) {
        _privateDnsConflict.value = hasConflict
    }
}
