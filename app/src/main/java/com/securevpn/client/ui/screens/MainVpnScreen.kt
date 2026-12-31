package com.securevpn.client.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.securevpn.client.data.model.ConnectionState
import com.securevpn.client.data.model.PingStatus
import com.securevpn.client.data.model.ServerNode
import com.securevpn.client.network.NetworkUtils
import com.securevpn.client.ui.MainUiState
import com.securevpn.client.ui.theme.AccentCyan
import com.securevpn.client.ui.theme.AccentEmerald
import com.securevpn.client.ui.theme.BgPrimary
import com.securevpn.client.ui.theme.BgSurface
import com.securevpn.client.ui.theme.BgSurfaceElevated
import com.securevpn.client.ui.theme.BorderSubtle
import com.securevpn.client.ui.theme.StatusRed
import com.securevpn.client.ui.theme.StatusYellow
import com.securevpn.client.ui.theme.TextPrimary
import com.securevpn.client.ui.theme.TextSecondary

@Composable
fun MainVpnScreen(
    uiState: MainUiState,
    onToggleConnection: () -> Unit,
    onOpenServers: () -> Unit,
    onRefreshSubscription: () -> Unit
) {
    val statusColor by animateColorAsState(
        targetValue = when (uiState.connectionState) {
            ConnectionState.CONNECTED -> AccentEmerald
            ConnectionState.CONNECTING -> StatusYellow
            ConnectionState.DISCONNECTED -> AccentCyan
        },
        label = "statusColor"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgPrimary)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "SecureVPN",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = "Device: ${uiState.maskedDeviceId}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = TextSecondary
                )
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = BgSurfaceElevated
            ) {
                Text(
                    text = "${uiState.remainingDays} days left",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (uiState.remainingDays <= 3) StatusYellow else AccentEmerald,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Spacer(modifier = Modifier.height(30.dp))

        // Connection Status Pill
        Surface(
            shape = RoundedCornerShape(50),
            color = statusColor.copy(alpha = 0.14f),
            modifier = Modifier.border(1.dp, statusColor.copy(alpha = 0.45f), RoundedCornerShape(50))
        ) {
            Text(
                text = uiState.connectionState.label,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 7.dp),
                style = MaterialTheme.typography.labelLarge,
                color = statusColor,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        // Power Toggle Button
        Box(
            modifier = Modifier
                .size(164.dp)
                .clip(CircleShape)
                .background(statusColor.copy(alpha = 0.10f))
                .border(2.5.dp, statusColor.copy(alpha = 0.55f), CircleShape)
                .clickable(enabled = uiState.connectionState != ConnectionState.CONNECTING) {
                    onToggleConnection()
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(124.dp)
                    .clip(CircleShape)
                    .background(BgSurface)
                    .border(1.5.dp, statusColor.copy(alpha = 0.85f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (uiState.connectionState == ConnectionState.CONNECTING) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(48.dp),
                        strokeWidth = 3.5.dp,
                        color = statusColor
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.PowerSettingsNew,
                        contentDescription = "Connect or Disconnect",
                        tint = statusColor,
                        modifier = Modifier.size(56.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Live Timer
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Timer,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = NetworkUtils.formatDuration(uiState.trafficStats.elapsedSeconds),
                style = MaterialTheme.typography.titleLarge,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        // Speed Cards
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SpeedStatCard(
                modifier = Modifier.weight(1f),
                label = "Download",
                value = NetworkUtils.formatSpeed(uiState.trafficStats.downloadBytesPerSec),
                icon = Icons.Rounded.ArrowDownward,
                accent = AccentEmerald
            )
            SpeedStatCard(
                modifier = Modifier.weight(1f),
                label = "Upload",
                value = NetworkUtils.formatSpeed(uiState.trafficStats.uploadBytesPerSec),
                icon = Icons.Rounded.ArrowUpward,
                accent = AccentCyan
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Selected Server Card Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Selected Server",
                style = MaterialTheme.typography.titleSmall,
                color = TextSecondary,
                fontWeight = FontWeight.SemiBold
            )
            IconButton(
                onClick = onRefreshSubscription,
                enabled = !uiState.isLoadingServers
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Refresh Subscription",
                    tint = AccentCyan
                )
            }
        }

        SelectedServerCard(
            server = uiState.selectedServer,
            isLoading = uiState.isLoadingServers,
            onClick = onOpenServers
        )
    }
}

@Composable
private fun SpeedStatCard(
    modifier: Modifier = Modifier,
    label: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = BgSurface
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            }
            Column {
                Text(label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                Text(
                    value,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace,
                    color = TextPrimary
                )
            }
        }
    }
}

@Composable
private fun SelectedServerCard(
    server: ServerNode?,
    isLoading: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = BgSurface
    ) {
        if (isLoading && server == null) {
            Row(
                modifier = Modifier.padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = AccentCyan)
                Text("Loading servers…", color = TextSecondary)
            }
        } else if (server == null) {
            Row(
                modifier = Modifier.padding(20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("No server selected. Tap to choose.", color = TextSecondary)
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = TextSecondary)
            }
        } else {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = server.remark,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${server.protocol.displayName} • Port ${server.port}",
                            style = MaterialTheme.typography.labelMedium,
                            color = AccentCyan
                        )
                    }
                    PingBadge(server = server)
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = TextSecondary)
                }

                DetailRow(label = "Domain / Host", value = server.host)
                DetailRow(label = "IPv4", value = server.ipv4Address ?: "Resolving…")
                DetailRow(label = "IPv6", value = server.ipv6Address ?: "N/A")
            }
        }
    }
}

@Composable
fun PingBadge(server: ServerNode) {
    val (text, color) = when {
        server.pingStatus == PingStatus.TESTING -> "…" to AccentCyan
        server.pingStatus == PingStatus.OK && server.pingMs != null -> {
            val c = when {
                server.pingMs < 150 -> AccentEmerald
                server.pingMs < 350 -> StatusYellow
                else -> StatusRed
            }
            "${server.pingMs} ms" to c
        }
        server.pingStatus == PingStatus.TIMEOUT -> "Timeout" to StatusRed
        server.pingStatus == PingStatus.ERROR -> "Error" to StatusRed
        else -> "-- ms" to TextSecondary
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.14f)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}

@Composable
fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
