package com.securevpn.client.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class VpnProtocol(val displayName: String) {
    VLESS("VLESS"),
    VMESS("VMess"),
    TROJAN("Trojan"),
    SHADOWSOCKS("SS"),
    UNKNOWN("Unknown");

    companion object {
        fun fromScheme(scheme: String): VpnProtocol = when (scheme.lowercase()) {
            "vless" -> VLESS
            "vmess" -> VMESS
            "trojan" -> TROJAN
            "ss" -> SHADOWSOCKS
            else -> UNKNOWN
        }
    }
}

enum class ConnectionState(val label: String) {
    DISCONNECTED("Disconnected"),
    CONNECTING("Connecting"),
    CONNECTED("Connected")
}

enum class SortOption(val label: String) {
    PING_LOW_TO_HIGH("Ping (Low → High)"),
    NAME_ASC("Name (A–Z)"),
    NAME_DESC("Name (Z–A)")
}

enum class IpFilter(val label: String) {
    ALL("All"),
    IPV4_ONLY("IPv4"),
    IPV6_SUPPORTED("IPv6")
}

enum class PingStatus {
    UNTESTED,
    TESTING,
    OK,
    TIMEOUT,
    ERROR
}

data class ServerNode(
    val id: String,
    val remark: String,
    val protocol: VpnProtocol,
    val host: String,
    val port: Int,
    val rawUri: String,
    val ipv4Address: String? = null,
    val ipv6Address: String? = null,
    val pingMs: Long? = null,
    val pingStatus: PingStatus = PingStatus.UNTESTED,
    val sni: String? = null,
    val network: String? = null,
    val security: String? = null
) {
    val hasIpv4: Boolean get() = !ipv4Address.isNullOrBlank()
    val hasIpv6: Boolean get() = !ipv6Address.isNullOrBlank()
    val preferredAddress: String get() = ipv4Address ?: ipv6Address ?: host
}

@Serializable
data class ActivateCodeRequest(
    @SerialName("p_code") val code: String,
    @SerialName("p_device_id") val deviceId: String
)

@Serializable
data class ActivationResponse(
    val valid: Boolean,
    @SerialName("vpn_link") val vpnLink: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
    val error: String? = null
)

data class ActivationSession(
    val code: String,
    val vpnLink: String,
    val expiresAtIso: String
)

data class DnsConfig(
    val primaryDns: String = "1.1.1.1",
    val secondaryDns: String = "8.8.8.8",
    val enableIpv6: Boolean = true,
    val primaryDnsV6: String = "2606:4700:4700::1111"
)

data class TrafficStats(
    val uploadBytesPerSec: Long = 0L,
    val downloadBytesPerSec: Long = 0L,
    val totalUploadBytes: Long = 0L,
    val totalDownloadBytes: Long = 0L,
    val elapsedSeconds: Long = 0L
)

@Serializable
data class DeviceStatusRequest(
    @SerialName("p_code") val code: String,
    @SerialName("p_device_id") val deviceId: String,
    @SerialName("p_device_model") val deviceModel: String,
    @SerialName("p_android_version") val androidVersion: String,
    @SerialName("p_app_version") val appVersion: String,
    @SerialName("p_is_connected") val isConnected: Boolean
)

@Serializable
data class MessagesRequest(
    @SerialName("p_code") val code: String,
    @SerialName("p_device_id") val deviceId: String
)

@Serializable
data class AdminMessage(
    val id: String = "",
    val title: String = "",
    val body: String = "",
    @SerialName("created_at") val createdAt: String = ""
)

@Serializable
data class AppUpdateConfig(
    @SerialName("latest_version") val latestVersion: String = "1.0.0",
    @SerialName("download_url") val downloadUrl: String = "",
    @SerialName("release_notes") val releaseNotes: String = ""
)
