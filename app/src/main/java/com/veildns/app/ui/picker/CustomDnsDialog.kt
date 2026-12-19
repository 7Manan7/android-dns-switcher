package com.veildns.app.ui.picker

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.veildns.app.data.model.DnsProvider

@Composable
fun CustomDnsDialog(
    existing: DnsProvider?,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        description: String,
        dohUrl: String,
        primaryIpv4: String,
        secondaryIpv4: String,
        primaryIpv6: String,
        secondaryIpv6: String,
    ) -> Unit,
) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var description by remember { mutableStateOf(existing?.description.orEmpty()) }
    var dohUrl by remember { mutableStateOf(existing?.dohUrl.orEmpty()) }
    var primaryIpv4 by remember { mutableStateOf(existing?.ipv4?.getOrNull(0).orEmpty()) }
    var secondaryIpv4 by remember { mutableStateOf(existing?.ipv4?.getOrNull(1).orEmpty()) }
    var primaryIpv6 by remember { mutableStateOf(existing?.ipv6?.getOrNull(0).orEmpty()) }
    var secondaryIpv6 by remember { mutableStateOf(existing?.ipv6?.getOrNull(1).orEmpty()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (existing == null) "Add Custom DNS" else "Edit Custom DNS")
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        errorMessage = null
                    },
                    label = { Text("Name *") },
                    placeholder = { Text("e.g. NextDNS Personal") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = dohUrl,
                    onValueChange = {
                        dohUrl = it
                        errorMessage = null
                    },
                    label = { Text("DoH URL *") },
                    placeholder = { Text("https://dns.nextdns.io/abc123") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = primaryIpv4,
                    onValueChange = {
                        primaryIpv4 = it
                        errorMessage = null
                    },
                    label = { Text("Primary IPv4 (optional)") },
                    placeholder = { Text("e.g. 45.90.28.0") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = secondaryIpv4,
                    onValueChange = {
                        secondaryIpv4 = it
                        errorMessage = null
                    },
                    label = { Text("Secondary IPv4 (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = primaryIpv6,
                    onValueChange = {
                        primaryIpv6 = it
                        errorMessage = null
                    },
                    label = { Text("Primary IPv6 (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = secondaryIpv6,
                    onValueChange = {
                        secondaryIpv6 = it
                        errorMessage = null
                    },
                    label = { Text("Secondary IPv6 (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                errorMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val trimmedName = name.trim()
                    val trimmedDoh = dohUrl.trim()
                    val p4 = primaryIpv4.trim()
                    val s4 = secondaryIpv4.trim()
                    val p6 = primaryIpv6.trim()
                    val s6 = secondaryIpv6.trim()

                    when {
                        trimmedName.isEmpty() -> {
                            errorMessage = "Enter a provider name."
                        }
                        !trimmedDoh.startsWith("https://") -> {
                            errorMessage = "DoH URL must start with https://"
                        }
                        p4.isNotEmpty() && !isValidIpv4(p4) -> {
                            errorMessage = "Primary IPv4 is not valid."
                        }
                        s4.isNotEmpty() && !isValidIpv4(s4) -> {
                            errorMessage = "Secondary IPv4 is not valid."
                        }
                        p6.isNotEmpty() && !isValidIpv6(p6) -> {
                            errorMessage = "Primary IPv6 is not valid."
                        }
                        s6.isNotEmpty() && !isValidIpv6(s6) -> {
                            errorMessage = "Secondary IPv6 is not valid."
                        }
                        else -> onSave(trimmedName, description.trim(), trimmedDoh, p4, s4, p6, s6)
                    }
                },
            ) {
                Text("Save")
            }
        },
    )
}

private fun isValidIpv4(ip: String): Boolean {
    val parts = ip.split('.')
    if (parts.size != 4) return false
    return parts.all { part ->
        val num = part.toIntOrNull() ?: return@all false
        num in 0..255
    }
}

private fun isValidIpv6(ip: String): Boolean =
    ip.contains(':') && ip.matches(Regex("^[0-9a-fA-F:]+$"))
