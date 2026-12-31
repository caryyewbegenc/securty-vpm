package com.securevpn.client.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.securevpn.client.data.model.DnsConfig
import com.securevpn.client.ui.theme.AccentCyan
import com.securevpn.client.ui.theme.BgPrimary
import com.securevpn.client.ui.theme.BgSurface
import com.securevpn.client.ui.theme.BorderSubtle
import com.securevpn.client.ui.theme.StatusRed
import com.securevpn.client.ui.theme.TextPrimary
import com.securevpn.client.ui.theme.TextSecondary

@Composable
fun SettingsScreen(
    dnsConfig: DnsConfig,
    maskedDeviceId: String,
    onSaveDns: (DnsConfig) -> Unit,
    onDeactivateLocal: () -> Unit
) {
    var primaryDns by remember(dnsConfig) { mutableStateOf(dnsConfig.primaryDns) }
    var secondaryDns by remember(dnsConfig) { mutableStateOf(dnsConfig.secondaryDns) }
    var enableIpv6 by remember(dnsConfig) { mutableStateOf(dnsConfig.enableIpv6) }
    var primaryDnsV6 by remember(dnsConfig) { mutableStateOf(dnsConfig.primaryDnsV6) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgPrimary)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "DNS & Routing Settings",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = BgSurface
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                OutlinedTextField(
                    value = primaryDns,
                    onValueChange = { primaryDns = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Primary DNS (IPv4)") },
                    placeholder = { Text("1.1.1.1") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentCyan,
                        unfocusedBorderColor = BorderSubtle,
                        focusedLabelColor = AccentCyan,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    shape = RoundedCornerShape(12.dp)
                )

                OutlinedTextField(
                    value = secondaryDns,
                    onValueChange = { secondaryDns = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Secondary DNS (IPv4)") },
                    placeholder = { Text("8.8.8.8") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentCyan,
                        unfocusedBorderColor = BorderSubtle,
                        focusedLabelColor = AccentCyan,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    shape = RoundedCornerShape(12.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Enable IPv6 Tunnel Routing",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        Text(
                            text = "Routes ::/0 traffic and IPv6 DNS inside the VPN tunnel",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                    Switch(
                        checked = enableIpv6,
                        onCheckedChange = { enableIpv6 = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = BgPrimary,
                            checkedTrackColor = AccentCyan
                        )
                    )
                }

                if (enableIpv6) {
                    OutlinedTextField(
                        value = primaryDnsV6,
                        onValueChange = { primaryDnsV6 = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Primary IPv6 DNS") },
                        placeholder = { Text("2606:4700:4700::1111") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentCyan,
                            unfocusedBorderColor = BorderSubtle,
                            focusedLabelColor = AccentCyan,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        shape = RoundedCornerShape(12.dp)
                    )
                }

                Button(
                    onClick = {
                        onSaveDns(
                            DnsConfig(
                                primaryDns = primaryDns.trim(),
                                secondaryDns = secondaryDns.trim(),
                                enableIpv6 = enableIpv6,
                                primaryDnsV6 = primaryDnsV6.trim()
                            )
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentCyan,
                        contentColor = BgPrimary
                    )
                ) {
                    Text("Save Settings", fontWeight = FontWeight.Bold)
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = BgSurface
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Device & License",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = "app_device_id: $maskedDeviceId",
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(4.dp))
                OutlinedButton(
                    onClick = onDeactivateLocal,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusRed)
                ) {
                    Text("Sign Out & Change Code")
                }
            }
        }
    }
}
