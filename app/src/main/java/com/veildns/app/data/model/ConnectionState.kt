package com.veildns.app.data.model

sealed interface ConnectionState {
    data object Disconnected : ConnectionState

    data class Connecting(
        val provider: DnsProvider,
        val protocolMode: ProtocolMode,
    ) : ConnectionState

    data class Connected(
        val provider: DnsProvider,
        val protocolMode: ProtocolMode,
        val connectedAtEpochMs: Long,
        val ipStackLabel: String,
    ) : ConnectionState

    data class Error(
        val message: String,
        val provider: DnsProvider? = null,
    ) : ConnectionState
}
