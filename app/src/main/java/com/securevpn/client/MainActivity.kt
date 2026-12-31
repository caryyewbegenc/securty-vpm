package com.securevpn.client

import android.Manifest
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.securevpn.client.data.model.ConnectionState
import com.securevpn.client.ui.MainViewModel
import com.securevpn.client.ui.screens.ActivationScreen
import com.securevpn.client.ui.screens.MainVpnScreen
import com.securevpn.client.ui.screens.ServerListScreen
import com.securevpn.client.ui.screens.SettingsScreen
import com.securevpn.client.ui.screens.SupportScreen
import com.securevpn.client.ui.theme.AccentCyan
import com.securevpn.client.ui.theme.BgPrimary
import com.securevpn.client.ui.theme.BgSurface
import com.securevpn.client.ui.theme.SecureVpnTheme
import com.securevpn.client.ui.theme.TextSecondary

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            SecureVpnTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val snackbarHostState = remember { SnackbarHostState() }
                var selectedTab by remember { mutableIntStateOf(0) }

                // Android 13+ notification permission launcher
                val notificationPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { /* Proceed regardless */ }

                // Android VpnService permission launcher
                val vpnPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    if (result.resultCode == RESULT_OK) {
                        viewModel.startVpn()
                    }
                }

                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val granted = ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) == PackageManager.PERMISSION_GRANTED
                        if (!granted) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                }

                LaunchedEffect(uiState.bannerMessage) {
                    val msg = uiState.bannerMessage
                    if (!msg.isNullOrBlank()) {
                        snackbarHostState.showSnackbar(msg)
                        viewModel.clearBannerMessage()
                    }
                }

                val handleToggleConnection = {
                    if (uiState.connectionState == ConnectionState.CONNECTED ||
                        uiState.connectionState == ConnectionState.CONNECTING
                    ) {
                        viewModel.stopVpn()
                    } else {
                        val prepareIntent = VpnService.prepare(this@MainActivity)
                        if (prepareIntent != null) {
                            vpnPermissionLauncher.launch(prepareIntent)
                        } else {
                            viewModel.startVpn()
                        }
                    }
                }

                when {
                    uiState.isCheckingSession -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(BgPrimary),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = AccentCyan)
                        }
                    }

                    !uiState.isActivated -> {
                        ActivationScreen(
                            maskedDeviceId = uiState.maskedDeviceId,
                            isLoading = uiState.isActivating,
                            errorMessage = uiState.activationError,
                            onActivate = { viewModel.activate(it) }
                        )
                    }

                    else -> {
                        Scaffold(
                            containerColor = BgPrimary,
                            snackbarHost = { SnackbarHost(snackbarHostState) },
                            bottomBar = {
                                NavigationBar(containerColor = BgSurface) {
                                    NavigationBarItem(
                                        selected = selectedTab == 0,
                                        onClick = { selectedTab = 0 },
                                        icon = { Icon(Icons.Rounded.Shield, contentDescription = "VPN") },
                                        label = { Text("VPN") },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = BgPrimary,
                                            selectedTextColor = AccentCyan,
                                            indicatorColor = AccentCyan,
                                            unselectedIconColor = TextSecondary,
                                            unselectedTextColor = TextSecondary
                                        )
                                    )
                                    NavigationBarItem(
                                        selected = selectedTab == 1,
                                        onClick = { selectedTab = 1 },
                                        icon = { Icon(Icons.Rounded.Dns, contentDescription = "Servers") },
                                        label = { Text("Servers") },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = BgPrimary,
                                            selectedTextColor = AccentCyan,
                                            indicatorColor = AccentCyan,
                                            unselectedIconColor = TextSecondary,
                                            unselectedTextColor = TextSecondary
                                        )
                                    )
                                    NavigationBarItem(
                                        selected = selectedTab == 2,
                                        onClick = { selectedTab = 2 },
                                        icon = { Icon(Icons.Rounded.Settings, contentDescription = "Settings") },
                                        label = { Text("Settings") },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = BgPrimary,
                                            selectedTextColor = AccentCyan,
                                            indicatorColor = AccentCyan,
                                            unselectedIconColor = TextSecondary,
                                            unselectedTextColor = TextSecondary
                                        )
                                    )
                                    NavigationBarItem(
                                        selected = selectedTab == 3,
                                        onClick = {
                                            selectedTab = 3
                                            viewModel.refreshSupportData()
                                        },
                                        icon = { Icon(Icons.Rounded.SupportAgent, contentDescription = "Support") },
                                        label = { Text("Habar") },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = BgPrimary,
                                            selectedTextColor = AccentCyan,
                                            indicatorColor = AccentCyan,
                                            unselectedIconColor = TextSecondary,
                                            unselectedTextColor = TextSecondary
                                        )
                                    )
                                }
                            }
                        ) { innerPadding ->
                            Box(modifier = Modifier.padding(innerPadding)) {
                                when (selectedTab) {
                                    0 -> MainVpnScreen(
                                        uiState = uiState,
                                        onToggleConnection = handleToggleConnection,
                                        onOpenServers = { selectedTab = 1 },
                                        onRefreshSubscription = { viewModel.refreshSubscription() }
                                    )
                                    1 -> ServerListScreen(
                                        uiState = uiState,
                                        onSelectServer = { id ->
                                            viewModel.selectServer(id)
                                            selectedTab = 0
                                        },
                                        onPingAll = { viewModel.pingAllServers() },
                                        onPingServer = { viewModel.pingSingleServer(it) },
                                        onSortChange = { viewModel.setSortOption(it) },
                                        onFilterChange = { viewModel.setIpFilter(it) },
                                        onRefreshSubscription = { viewModel.refreshSubscription() }
                                    )
                                    2 -> SettingsScreen(
                                        dnsConfig = uiState.dnsConfig,
                                        maskedDeviceId = uiState.maskedDeviceId,
                                        onSaveDns = { viewModel.saveDnsConfig(it) },
                                        onDeactivateLocal = { viewModel.logoutAndDeactivateLocal() }
                                    )
                                    3 -> SupportScreen(
                                        messages = uiState.adminMessages,
                                        updateConfig = uiState.updateConfig,
                                        onRefresh = { viewModel.refreshSupportData() }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
