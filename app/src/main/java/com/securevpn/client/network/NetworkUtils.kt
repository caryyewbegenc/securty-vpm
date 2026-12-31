package com.securevpn.client.network

import com.securevpn.client.data.model.PingStatus
import com.securevpn.client.data.model.ServerNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException

data class ResolvedAddresses(
    val ipv4: String? = null,
    val ipv6: String? = null
)

data class PingResult(
    val latencyMs: Long? = null,
    val status: PingStatus,
    val ipv4: String? = null,
    val ipv6: String? = null
)

/**
 * Handles IPv4/IPv6 DNS resolution and concurrent TCP latency testing
 * on Dispatchers.IO without blocking the UI thread.
 */
object NetworkUtils {

    private const val DEFAULT_TIMEOUT_MS = 3_000
    private const val MAX_CONCURRENT_PINGS = 12

    suspend fun resolveDns(host: String): ResolvedAddresses = withContext(Dispatchers.IO) {
        val cleanHost = host.trim().removePrefix("[").removeSuffix("]")
        if (cleanHost.isEmpty()) return@withContext ResolvedAddresses()

        try {
            val addresses = InetAddress.getAllByName(cleanHost)
            val ipv4 = addresses.firstOrNull { it is Inet4Address }?.hostAddress
            val ipv6 = addresses.firstOrNull { it is Inet6Address }?.hostAddress
            ResolvedAddresses(ipv4 = ipv4, ipv6 = ipv6)
        } catch (_: UnknownHostException) {
            ResolvedAddresses()
        } catch (_: Exception) {
            ResolvedAddresses()
        }
    }

    suspend fun pingServer(
        node: ServerNode,
        timeoutMs: Int = DEFAULT_TIMEOUT_MS
    ): PingResult = withContext(Dispatchers.IO) {
        val resolved = resolveDns(node.host)
        val targetIp = resolved.ipv4 ?: resolved.ipv6 ?: node.host

        val startNanos = System.nanoTime()
        return@withContext try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(targetIp, node.port), timeoutMs)
            }
            val elapsedMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)
            PingResult(
                latencyMs = elapsedMs,
                status = PingStatus.OK,
                ipv4 = resolved.ipv4,
                ipv6 = resolved.ipv6
            )
        } catch (_: SocketTimeoutException) {
            PingResult(
                latencyMs = null,
                status = PingStatus.TIMEOUT,
                ipv4 = resolved.ipv4,
                ipv6 = resolved.ipv6
            )
        } catch (_: Exception) {
            PingResult(
                latencyMs = null,
                status = PingStatus.ERROR,
                ipv4 = resolved.ipv4,
                ipv6 = resolved.ipv6
            )
        }
    }

    /**
     * Concurrently resolves DNS and TCP-pings all servers with a bounded Semaphore
     * so we never exhaust sockets or freeze the UI.
     */
    suspend fun pingAllServers(
        servers: List<ServerNode>,
        timeoutMs: Int = DEFAULT_TIMEOUT_MS,
        onNodeUpdated: (nodeId: String, result: PingResult) -> Unit
    ) = coroutineScope {
        val semaphore = Semaphore(MAX_CONCURRENT_PINGS)
        servers.map { node ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    val result = pingServer(node, timeoutMs)
                    onNodeUpdated(node.id, result)
                }
            }
        }.awaitAll()
    }

    fun isValidDnsAddress(address: String): Boolean {
        val trimmed = address.trim()
        if (trimmed.isEmpty()) return false
        val ipv4Regex = Regex(
            "^((25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)$"
        )
        val ipv6Regex = Regex("^[0-9a-fA-F:]+$")
        return ipv4Regex.matches(trimmed) || (trimmed.contains(":") && ipv6Regex.matches(trimmed))
    }

    fun formatSpeed(bytesPerSec: Long): String {
        return when {
            bytesPerSec < 1_024L -> "${bytesPerSec} B/s"
            bytesPerSec < 1_024L * 1_024L -> "%.1f KB/s".format(bytesPerSec / 1_024.0)
            else -> "%.2f MB/s".format(bytesPerSec / (1_024.0 * 1_024.0))
        }
    }

    fun formatDuration(totalSeconds: Long): String {
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return "%02d:%02d:%02d".format(hours, minutes, seconds)
    }
}
