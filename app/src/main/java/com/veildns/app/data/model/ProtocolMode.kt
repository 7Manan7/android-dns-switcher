package com.veildns.app.data.model

enum class ProtocolMode(val label: String, val shortLabel: String) {
    DOH("DNS-over-HTTPS", "DoH"),
    PLAIN_UDP("Standard UDP", "UDP"),
}
