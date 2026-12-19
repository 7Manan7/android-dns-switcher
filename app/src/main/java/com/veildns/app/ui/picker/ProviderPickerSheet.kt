package com.veildns.app.ui.picker

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.veildns.app.data.model.DnsCategory
import com.veildns.app.data.model.DnsProvider
import com.veildns.app.ui.home.CategoryPill
import com.veildns.app.ui.home.LatencyBadge
import com.veildns.app.ui.theme.EmeraldAccent

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProviderPickerSheet(
    providers: List<DnsProvider>,
    selectedProviderId: String,
    latenciesMs: Map<String, Long?>,
    isTestingLatency: Boolean,
    onDismiss: () -> Unit,
    onSelectProvider: (DnsProvider) -> Unit,
    onRunSpeedTest: () -> Unit,
    onSaveCustomProvider: (
        id: String?,
        name: String,
        description: String,
        dohUrl: String,
        primaryIpv4: String,
        secondaryIpv4: String,
        primaryIpv6: String,
        secondaryIpv6: String,
    ) -> Unit,
    onDeleteCustomProvider: (DnsProvider) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current

    var selectedCategory by remember { mutableStateOf<DnsCategory?>(null) } // null = All
    var sortByFastest by remember { mutableStateOf(false) }
    var expandedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showCustomDialog by remember { mutableStateOf(false) }
    var editingProvider by remember { mutableStateOf<DnsProvider?>(null) }

    val filteredProviders = remember(providers, selectedCategory, sortByFastest, latenciesMs) {
        val base = if (selectedCategory == null) {
            providers
        } else {
            providers.filter { it.category == selectedCategory }
        }
        if (sortByFastest && latenciesMs.isNotEmpty()) {
            base.sortedBy { latenciesMs[it.id] ?: Long.MAX_VALUE }
        } else {
            base
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp)
                .padding(horizontal = 16.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "DNS Providers",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (latenciesMs.isNotEmpty()) {
                        FilterChip(
                            selected = sortByFastest,
                            onClick = { sortByFastest = !sortByFastest },
                            label = { Text("Fastest") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Sort,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                        )
                    }

                    FilledTonalButton(
                        onClick = onRunSpeedTest,
                        enabled = !isTestingLatency,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        if (isTestingLatency) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Speed,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isTestingLatency) "Testing…" else "Speed Test")
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Filter Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { selectedCategory = null },
                    label = { Text("All") },
                )
                DnsCategory.entries.forEach { category ->
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = { selectedCategory = category },
                        label = { Text(category.label) },
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Provider List
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
            ) {
                items(filteredProviders, key = { it.id }) { provider ->
                    val isSelected = provider.id == selectedProviderId
                    val isExpanded = expandedIds.contains(provider.id)
                    val latency = latenciesMs[provider.id]
                    val wasTested = latenciesMs.containsKey(provider.id)

                    ProviderCard(
                        provider = provider,
                        isSelected = isSelected,
                        isExpanded = isExpanded,
                        latencyMs = latency,
                        wasTested = wasTested,
                        onSelect = { onSelectProvider(provider) },
                        onToggleExpand = {
                            expandedIds = if (isExpanded) {
                                expandedIds - provider.id
                            } else {
                                expandedIds + provider.id
                            }
                        },
                        onCopy = { label, text ->
                            copyToClipboard(context, label, text)
                        },
                        onEdit = {
                            editingProvider = provider
                            showCustomDialog = true
                        },
                        onDelete = { onDeleteCustomProvider(provider) },
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Add Custom DNS Button
            OutlinedButton(
                onClick = {
                    editingProvider = null
                    showCustomDialog = true
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 20.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add Custom DNS")
            }
        }
    }

    if (showCustomDialog) {
        CustomDnsDialog(
            existing = editingProvider,
            onDismiss = {
                showCustomDialog = false
                editingProvider = null
            },
            onSave = { name, description, dohUrl, p4, s4, p6, s6 ->
                onSaveCustomProvider(
                    editingProvider?.id,
                    name,
                    description,
                    dohUrl,
                    p4,
                    s4,
                    p6,
                    s6,
                )
                showCustomDialog = false
                editingProvider = null
            },
        )
    }
}

@Composable
private fun ProviderCard(
    provider: DnsProvider,
    isSelected: Boolean,
    isExpanded: Boolean,
    latencyMs: Long?,
    wasTested: Boolean,
    onSelect: () -> Unit,
    onToggleExpand: () -> Unit,
    onCopy: (label: String, text: String) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = if (isSelected) BorderStroke(1.5.dp, EmeraldAccent) else null,
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = provider.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        CategoryPill(label = provider.category.label)
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = provider.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                if (latencyMs != null) {
                    LatencyBadge(latencyMs = latencyMs)
                } else if (wasTested) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Text(
                            text = "Timeout",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }

                if (isSelected) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Selected",
                        tint = EmeraldAccent,
                        modifier = Modifier.size(20.dp),
                    )
                }

                IconButton(
                    onClick = onToggleExpand,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (isExpanded) "Hide details" else "Show details",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (provider.dohUrl.isNotBlank()) {
                        EndpointRow(
                            label = "DoH",
                            value = provider.dohUrl,
                            onCopy = { onCopy("DoH URL", provider.dohUrl) },
                        )
                    }
                    if (provider.ipv4.isNotEmpty()) {
                        val v4 = provider.ipv4.joinToString(", ")
                        EndpointRow(
                            label = "IPv4",
                            value = v4,
                            onCopy = { onCopy("IPv4", v4) },
                        )
                    }
                    if (provider.ipv6.isNotEmpty()) {
                        val v6 = provider.ipv6.joinToString(", ")
                        EndpointRow(
                            label = "IPv6",
                            value = v6,
                            onCopy = { onCopy("IPv6", v6) },
                        )
                    }
                    if (provider.isCustom) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Edit",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = "Delete",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EndpointRow(
    label: String,
    value: String,
    onCopy: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(36.dp),
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(
                onClick = onCopy,
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "Copy $label",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
}
