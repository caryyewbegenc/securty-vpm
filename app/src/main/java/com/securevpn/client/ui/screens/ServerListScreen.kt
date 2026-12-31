package com.securevpn.client.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.securevpn.client.data.model.IpFilter
import com.securevpn.client.data.model.PingStatus
import com.securevpn.client.data.model.ServerNode
import com.securevpn.client.data.model.SortOption
import com.securevpn.client.ui.MainUiState
import com.securevpn.client.ui.theme.AccentCyan
import com.securevpn.client.ui.theme.AccentEmerald
import com.securevpn.client.ui.theme.BgPrimary
import com.securevpn.client.ui.theme.BgSurface
import com.securevpn.client.ui.theme.BgSurfaceElevated
import com.securevpn.client.ui.theme.BorderSubtle
import com.securevpn.client.ui.theme.TextPrimary
import com.securevpn.client.ui.theme.TextSecondary

@Composable
fun ServerListScreen(
    uiState: MainUiState,
    onSelectServer: (String) -> Unit,
    onPingAll: () -> Unit,
    onPingServer: (String) -> Unit,
    onSortChange: (SortOption) -> Unit,
    onFilterChange: (IpFilter) -> Unit,
    onRefreshSubscription: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgPrimary)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // Header + Ping All Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Servers (${uiState.servers.size})",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onRefreshSubscription, enabled = !uiState.isLoadingServers) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = TextSecondary)
                }
                Button(
                    onClick = onPingAll,
                    enabled = !uiState.isPingingAll && uiState.servers.isNotEmpty(),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentCyan,
                        contentColor = BgPrimary
                    )
                ) {
                    if (uiState.isPingingAll) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = BgPrimary
                        )
                    } else {
                        Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Ping All", fontWeight = FontWeight.Bold)
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Sort Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SortOption.entries.forEach { option ->
                FilterChip(
                    selected = uiState.sortOption == option,
                    onClick = { onSortChange(option) },
                    label = { Text(option.label, style = MaterialTheme.typography.labelMedium) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AccentCyan.copy(alpha = 0.2f),
                        selectedLabelColor = AccentCyan,
                        containerColor = BgSurface,
                        labelColor = TextSecondary
                    )
                )
            }
        }

        // IPv4 / IPv6 Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IpFilter.entries.forEach { filter ->
                FilterChip(
                    selected = uiState.ipFilter == filter,
                    onClick = { onFilterChange(filter) },
                    label = { Text("Filter: ${filter.label}", style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AccentEmerald.copy(alpha = 0.18f),
                        selectedLabelColor = AccentEmerald,
                        containerColor = BgSurface,
                        labelColor = TextSecondary
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (uiState.servers.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (uiState.isLoadingServers) "Loading servers…" else "No servers match this filter.",
                    color = TextSecondary
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(uiState.servers, key = { it.id }) { server ->
                    ServerNodeCard(
                        server = server,
                        isSelected = server.id == uiState.selectedServerId,
                        onSelect = { onSelectServer(server.id) },
                        onPing = { onPingServer(server.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ServerNodeCard(
    server: ServerNode,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onPing: () -> Unit
) {
    val borderColor = if (isSelected) AccentCyan else BorderSubtle

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(if (isSelected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onSelect),
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) BgSurfaceElevated else BgSurface
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isSelected) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = "Selected",
                            tint = AccentCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = server.remark,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    PingBadge(server = server)
                    IconButton(
                        onClick = onPing,
                        enabled = server.pingStatus != PingStatus.TESTING,
                        modifier = Modifier.size(32.dp)
                    ) {
                        if (server.pingStatus == PingStatus.TESTING) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = AccentCyan
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.NetworkCheck,
                                contentDescription = "Ping server",
                                tint = AccentCyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TagPill(text = server.protocol.displayName)
                TagPill(text = "Port ${server.port}")
                if (server.hasIpv6) {
                    TagPill(text = "IPv6 Ready")
                }
            }

            Spacer(modifier = Modifier.height(2.dp))
            DetailRow(label = "Domain", value = server.host)
            DetailRow(label = "IPv4", value = server.ipv4Address ?: "N/A")
            DetailRow(label = "IPv6", value = server.ipv6Address ?: "N/A")
        }
    }
}

@Composable
private fun TagPill(text: String) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = BgPrimary.copy(alpha = 0.7f)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = TextSecondary
        )
    }
}
