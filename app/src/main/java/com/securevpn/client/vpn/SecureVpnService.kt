package com.securevpn.client.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.TrafficStats as AndroidTrafficStats
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import androidx.core.app.NotificationCompat
import com.securevpn.client.MainActivity
import com.securevpn.client.R
import com.securevpn.client.data.model.ConnectionState
import com.securevpn.client.data.model.DnsConfig
import com.securevpn.client.data.model.ServerNode
import com.securevpn.client.data.model.TrafficStats
import com.securevpn.client.data.model.VpnProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground VpnService with full IPv4 + IPv6 tunnel configuration, custom DNS servers,
 * live timer/traffic stats, and clean integration point for sing-box / Xray-core.
 */
class SecureVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val coreEngine: VpnCoreEngine = CoreEngineAdapter()

    private var tunInterface: ParcelFileDescriptor? = null
    private var monitorJob: Job? = null
    private var currentServerName: String = ""

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                stopVpnTunnel()
                return START_NOT_STICKY
            }
            ACTION_CONNECT -> {
                val rawUri = intent.getStringExtra(EXTRA_RAW_URI).orEmpty()
                val serverName = intent.getStringExtra(EXTRA_SERVER_NAME).orEmpty().ifBlank { "VPN Server" }
                val host = intent.getStringExtra(EXTRA_HOST).orEmpty()
                val port = intent.getIntExtra(EXTRA_PORT, 443)
                val protocol = runCatching {
                    VpnProtocol.valueOf(intent.getStringExtra(EXTRA_PROTOCOL).orEmpty())
                }.getOrDefault(VpnProtocol.VLESS)

                val dnsConfig = DnsConfig(
                    primaryDns = intent.getStringExtra(EXTRA_PRIMARY_DNS).orEmpty().ifBlank { "1.1.1.1" },
                    secondaryDns = intent.getStringExtra(EXTRA_SECONDARY_DNS).orEmpty().ifBlank { "8.8.8.8" },
                    enableIpv6 = intent.getBooleanExtra(EXTRA_ENABLE_IPV6, true),
                    primaryDnsV6 = intent.getStringExtra(EXTRA_PRIMARY_DNS_V6).orEmpty()
                        .ifBlank { "2606:4700:4700::1111" }
                )

                val serverNode = ServerNode(
                    id = "active",
                    remark = serverName,
                    protocol = protocol,
                    host = host,
                    port = port,
                    rawUri = rawUri
                )

                currentServerName = serverName
                startVpnTunnel(serverNode, dnsConfig)
                return START_STICKY
            }
            else -> return START_NOT_STICKY
        }
    }

    private fun startVpnTunnel(server: ServerNode, dnsConfig: DnsConfig) {
        _connectionState.value = ConnectionState.CONNECTING
        _lastError.value = null
        startForegroundNotification("Connecting to ${server.remark}…")

        serviceScope.launch {
            try {
                // Close any previous tunnel safely
                closeTunnelResources()

                val builder = Builder()
                    .setSession("SecureVPN - ${server.remark}")
                    .setMtu(1500)
                    .addAddress(TUN_IPV4_ADDRESS, 32)
                    .addRoute("0.0.0.0", 0)
                    .addDnsServer(dnsConfig.primaryDns)

                if (dnsConfig.secondaryDns.isNotBlank()) {
                    builder.addDnsServer(dnsConfig.secondaryDns)
                }

                // IPv6 tunnel routing & DNS support
                if (dnsConfig.enableIpv6) {
                    builder.addAddress(TUN_IPV6_ADDRESS, 128)
                    builder.addRoute("::", 0)
                    if (dnsConfig.primaryDnsV6.isNotBlank()) {
                        builder.addDnsServer(dnsConfig.primaryDnsV6)
                    }
                }

                // Prevent routing loop: exclude our own app from the VPN tunnel
                try {
                    builder.addDisallowedApplication(packageName)
                } catch (_: Exception) {
                    // Ignored if unavailable
                }

                val pfd = builder.establish()
                    ?: throw IllegalStateException("Failed to establish VPN tunnel interface.")
                tunInterface = pfd

                val coreResult = coreEngine.start(
                    VpnCoreConfig(
                        server = server,
                        dnsConfig = dnsConfig,
                        tunFd = pfd.fd
                    )
                )

                if (coreResult.isFailure) {
                    throw coreResult.exceptionOrNull()
                        ?: IllegalStateException("Failed to start VPN core engine.")
                }

                _connectionState.value = ConnectionState.CONNECTED
                updateNotification("Connected • ${server.remark}")
                startStatsMonitor()
            } catch (e: Exception) {
                _lastError.value = e.message ?: "VPN connection failed."
                stopVpnTunnel()
            }
        }
    }

    private fun startStatsMonitor() {
        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            val uid = Process.myUid()
            var lastTx = AndroidTrafficStats.getUidTxBytes(uid).coerceAtLeast(0L)
            var lastRx = AndroidTrafficStats.getUidRxBytes(uid).coerceAtLeast(0L)
            val baseTx = lastTx
            val baseRx = lastRx
            var seconds = 0L

            while (isActive && _connectionState.value == ConnectionState.CONNECTED) {
                delay(1_000L)
                seconds += 1L

                val (coreUp, coreDown) = coreEngine.querySpeedBytesPerSec()
                val curTx = AndroidTrafficStats.getUidTxBytes(uid).coerceAtLeast(0L)
                val curRx = AndroidTrafficStats.getUidRxBytes(uid).coerceAtLeast(0L)

                val upSpeed = if (coreUp > 0L) coreUp else (curTx - lastTx).coerceAtLeast(0L)
                val downSpeed = if (coreDown > 0L) coreDown else (curRx - lastRx).coerceAtLeast(0L)

                lastTx = curTx
                lastRx = curRx

                _trafficStats.value = TrafficStats(
                    uploadBytesPerSec = upSpeed,
                    downloadBytesPerSec = downSpeed,
                    totalUploadBytes = (curTx - baseTx).coerceAtLeast(0L),
                    totalDownloadBytes = (curRx - baseRx).coerceAtLeast(0L),
                    elapsedSeconds = seconds
                )
            }
        }
    }

    private fun stopVpnTunnel() {
        serviceScope.launch {
            monitorJob?.cancel()
            monitorJob = null
            closeTunnelResources()
            _trafficStats.value = TrafficStats()
            _connectionState.value = ConnectionState.DISCONNECTED
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private suspend fun closeTunnelResources() {
        try {
            coreEngine.stop()
        } catch (_: Exception) {
        }
        try {
            tunInterface?.close()
        } catch (_: Exception) {
        }
        tunInterface = null
    }

    private fun startForegroundNotification(statusText: String) {
        ensureNotificationChannel()
        val notification = buildNotification(statusText)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(statusText: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager?.notify(NOTIFICATION_ID, buildNotification(statusText))
    }

    private fun buildNotification(statusText: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val disconnectIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, SecureVpnService::class.java).apply { action = ACTION_DISCONNECT },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(statusText)
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, "Disconnect", disconnectIntent)
            .build()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "VPN Tunnel Status",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows active VPN connection status"
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    override fun onRevoke() {
        stopVpnTunnel()
        super.onRevoke()
    }

    override fun onDestroy() {
        monitorJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_CONNECT = "com.securevpn.client.action.CONNECT"
        const val ACTION_DISCONNECT = "com.securevpn.client.action.DISCONNECT"

        const val EXTRA_RAW_URI = "extra_raw_uri"
        const val EXTRA_SERVER_NAME = "extra_server_name"
        const val EXTRA_HOST = "extra_host"
        const val EXTRA_PORT = "extra_port"
        const val EXTRA_PROTOCOL = "extra_protocol"
        const val EXTRA_PRIMARY_DNS = "extra_primary_dns"
        const val EXTRA_SECONDARY_DNS = "extra_secondary_dns"
        const val EXTRA_ENABLE_IPV6 = "extra_enable_ipv6"
        const val EXTRA_PRIMARY_DNS_V6 = "extra_primary_dns_v6"

        private const val CHANNEL_ID = "secure_vpn_channel"
        private const val NOTIFICATION_ID = 1001
        private const val TUN_IPV4_ADDRESS = "10.0.0.2"
        private const val TUN_IPV6_ADDRESS = "fd00::2"

        private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
        val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

        private val _trafficStats = MutableStateFlow(TrafficStats())
        val trafficStats: StateFlow<TrafficStats> = _trafficStats.asStateFlow()

        private val _lastError = MutableStateFlow<String?>(null)
        val lastError: StateFlow<String?> = _lastError.asStateFlow()

        fun startConnection(context: Context, server: ServerNode, dnsConfig: DnsConfig) {
            val intent = Intent(context, SecureVpnService::class.java).apply {
                action = ACTION_CONNECT
                putExtra(EXTRA_RAW_URI, server.rawUri)
                putExtra(EXTRA_SERVER_NAME, server.remark)
                putExtra(EXTRA_HOST, server.host)
                putExtra(EXTRA_PORT, server.port)
                putExtra(EXTRA_PROTOCOL, server.protocol.name)
                putExtra(EXTRA_PRIMARY_DNS, dnsConfig.primaryDns)
                putExtra(EXTRA_SECONDARY_DNS, dnsConfig.secondaryDns)
                putExtra(EXTRA_ENABLE_IPV6, dnsConfig.enableIpv6)
                putExtra(EXTRA_PRIMARY_DNS_V6, dnsConfig.primaryDnsV6)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopConnection(context: Context) {
            val intent = Intent(context, SecureVpnService::class.java).apply {
                action = ACTION_DISCONNECT
            }
            context.startService(intent)
        }
    }
}
