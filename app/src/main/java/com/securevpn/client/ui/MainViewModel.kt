package com.securevpn.client.ui

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.securevpn.client.BuildConfig
import com.securevpn.client.data.ActivationApi
import com.securevpn.client.data.DeviceIdManager
import com.securevpn.client.data.SubscriptionParser
import com.securevpn.client.data.model.ActivationSession
import com.securevpn.client.data.model.AdminMessage
import com.securevpn.client.data.model.AppUpdateConfig
import com.securevpn.client.data.model.ConnectionState
import com.securevpn.client.data.model.DnsConfig
import com.securevpn.client.data.model.IpFilter
import com.securevpn.client.data.model.PingStatus
import com.securevpn.client.data.model.ServerNode
import com.securevpn.client.data.model.SortOption
import com.securevpn.client.data.model.TrafficStats
import com.securevpn.client.network.NetworkUtils
import com.securevpn.client.vpn.SecureVpnService
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime

data class MainUiState(
    val isCheckingSession: Boolean = true,
    val isActivated: Boolean = false,
    val isActivating: Boolean = false,
    val isLoadingServers: Boolean = false,
    val isPingingAll: Boolean = false,
    val activationError: String? = null,
    val bannerMessage: String? = null,
    val maskedDeviceId: String = "",
    val remainingDays: Long = 0L,
    val servers: List<ServerNode> = emptyList(),
    val selectedServerId: String? = null,
    val sortOption: SortOption = SortOption.PING_LOW_TO_HIGH,
    val ipFilter: IpFilter = IpFilter.ALL,
    val dnsConfig: DnsConfig = DnsConfig(),
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    val trafficStats: TrafficStats = TrafficStats(),
    val adminMessages: List<AdminMessage> = emptyList(),
    val updateConfig: AppUpdateConfig? = null
) {
    val selectedServer: ServerNode?
        get() = servers.firstOrNull { it.id == selectedServerId } ?: servers.firstOrNull()
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val deviceIdManager = DeviceIdManager(appContext)
    private val activationApi = ActivationApi()

    private val _rawServers = MutableStateFlow<List<ServerNode>>(emptyList())
    private val _baseState = MutableStateFlow(
        MainUiState(
            maskedDeviceId = deviceIdManager.getMaskedDeviceId(),
            dnsConfig = deviceIdManager.loadDnsConfig()
        )
    )

    private var pingAllJob: Job? = null

    val uiState: StateFlow<MainUiState> = combine(
        _baseState,
        _rawServers,
        SecureVpnService.connectionState,
        SecureVpnService.trafficStats,
        SecureVpnService.lastError
    ) { base, servers, connState, stats, vpnError ->
        val filtered = filterAndSortServers(servers, base.sortOption, base.ipFilter)
        base.copy(
            servers = filtered,
            connectionState = connState,
            trafficStats = stats,
            bannerMessage = base.bannerMessage ?: vpnError
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = _baseState.value
    )

    init {
        verifySavedSessionOnStart()
    }

    /**
     * Re-verifies the saved activation code on every app start so revoked or
     * expired licenses disconnect automatically.
     */
    private fun verifySavedSessionOnStart() {
        viewModelScope.launch {
            val saved = deviceIdManager.loadSession()
            if (saved == null) {
                val defaultCode = BuildConfig.DEFAULT_ACTIVATION_CODE.trim()
                if (defaultCode.isNotEmpty()) {
                    // Pre-configured activation code: auto-activate without prompting
                    activate(defaultCode)
                    _baseState.update { it.copy(isCheckingSession = false) }
                } else {
                    _baseState.update { it.copy(isCheckingSession = false, isActivated = false) }
                }
                refreshSupportData()
                return@launch
            }

            val deviceId = deviceIdManager.getOrCreateDeviceId()
            val result = activationApi.activateCode(saved.code, deviceId)

            result.onSuccess { response ->
                if (response.valid && !response.vpnLink.isNullOrBlank() && !response.expiresAt.isNullOrBlank()) {
                    val refreshed = ActivationSession(
                        code = saved.code,
                        vpnLink = response.vpnLink,
                        expiresAtIso = response.expiresAt
                    )
                    deviceIdManager.saveSession(refreshed)
                    _baseState.update {
                        it.copy(
                            isCheckingSession = false,
                            isActivated = true,
                            remainingDays = calculateRemainingDays(refreshed.expiresAtIso),
                            activationError = null
                        )
                    }
                    loadSubscriptionServers(refreshed.vpnLink)
                    reportHeartbeat(isConnected = false)
                    refreshSupportData()
                } else {
                    handleLicenseInvalidated(response.error ?: "Your activation code is no longer valid.")
                }
            }.onFailure {
                // Offline fallback: if local expiry is still in the future, allow viewing cached state
                val localDays = calculateRemainingDays(saved.expiresAtIso)
                if (localDays > 0L) {
                    _baseState.update {
                        it.copy(
                            isCheckingSession = false,
                            isActivated = true,
                            remainingDays = localDays,
                            bannerMessage = "Offline mode: unable to re-verify license right now."
                        )
                    }
                    loadSubscriptionServers(saved.vpnLink)
                } else {
                    handleLicenseInvalidated("Your activation code has expired.")
                }
            }
        }
    }

    private fun handleLicenseInvalidated(message: String) {
        SecureVpnService.stopConnection(appContext)
        deviceIdManager.clearSession()
        _rawServers.value = emptyList()
        _baseState.update {
            it.copy(
                isCheckingSession = false,
                isActivated = false,
                selectedServerId = null,
                activationError = message
            )
        }
    }

    fun activate(inputCode: String) {
        val code = inputCode.trim()
        if (code.isEmpty()) {
            _baseState.update { it.copy(activationError = "Please enter your activation code.") }
            return
        }

        viewModelScope.launch {
            _baseState.update { it.copy(isActivating = true, activationError = null) }
            val deviceId = deviceIdManager.getOrCreateDeviceId()

            val result = activationApi.activateCode(code, deviceId)
            result.onSuccess { response ->
                if (response.valid && !response.vpnLink.isNullOrBlank() && !response.expiresAt.isNullOrBlank()) {
                    val session = ActivationSession(
                        code = code,
                        vpnLink = response.vpnLink,
                        expiresAtIso = response.expiresAt
                    )
                    deviceIdManager.saveSession(session)
                    _baseState.update {
                        it.copy(
                            isActivating = false,
                            isActivated = true,
                            remainingDays = calculateRemainingDays(session.expiresAtIso),
                            activationError = null
                        )
                    }
                    loadSubscriptionServers(session.vpnLink)
                } else {
                    _baseState.update {
                        it.copy(
                            isActivating = false,
                            activationError = response.error ?: "Invalid activation code."
                        )
                    }
                }
            }.onFailure { error ->
                _baseState.update {
                    it.copy(
                        isActivating = false,
                        activationError = error.message ?: "Activation failed. Check your connection."
                    )
                }
            }
        }
    }

    fun refreshSubscription() {
        val session = deviceIdManager.loadSession() ?: return
        loadSubscriptionServers(session.vpnLink)
    }

    private fun loadSubscriptionServers(vpnLink: String) {
        viewModelScope.launch {
            _baseState.update { it.copy(isLoadingServers = true, bannerMessage = null) }
            val result = activationApi.fetchSubscriptionContent(vpnLink)
            result.onSuccess { body ->
                val parsed = SubscriptionParser.parse(body)
                if (parsed.isEmpty()) {
                    _baseState.update {
                        it.copy(
                            isLoadingServers = false,
                            bannerMessage = "No supported VPN servers found in subscription."
                        )
                    }
                    return@onSuccess
                }

                _rawServers.value = parsed
                val savedId = deviceIdManager.loadSelectedServerId()
                val chosenId = parsed.firstOrNull { it.id == savedId }?.id ?: parsed.first().id
                deviceIdManager.saveSelectedServerId(chosenId)

                _baseState.update {
                    it.copy(
                        isLoadingServers = false,
                        selectedServerId = chosenId
                    )
                }

                // Resolve DNS & ping all servers concurrently after loading
                pingAllServers()
            }.onFailure { error ->
                _baseState.update {
                    it.copy(
                        isLoadingServers = false,
                        bannerMessage = error.message ?: "Failed to load subscription."
                    )
                }
            }
        }
    }

    fun pingAllServers() {
        val current = _rawServers.value
        if (current.isEmpty()) return

        pingAllJob?.cancel()
        pingAllJob = viewModelScope.launch {
            _baseState.update { it.copy(isPingingAll = true) }
            _rawServers.update { list ->
                list.map { it.copy(pingStatus = PingStatus.TESTING) }
            }

            NetworkUtils.pingAllServers(current) { nodeId, result ->
                _rawServers.update { list ->
                    list.map { node ->
                        if (node.id == nodeId) {
                            node.copy(
                                pingMs = result.latencyMs,
                                pingStatus = result.status,
                                ipv4Address = result.ipv4 ?: node.ipv4Address,
                                ipv6Address = result.ipv6 ?: node.ipv6Address
                            )
                        } else {
                            node
                        }
                    }
                }
            }

            _baseState.update { it.copy(isPingingAll = false) }
        }
    }

    fun pingSingleServer(serverId: String) {
        val target = _rawServers.value.firstOrNull { it.id == serverId } ?: return
        viewModelScope.launch {
            _rawServers.update { list ->
                list.map { if (it.id == serverId) it.copy(pingStatus = PingStatus.TESTING) else it }
            }
            val result = NetworkUtils.pingServer(target)
            _rawServers.update { list ->
                list.map { node ->
                    if (node.id == serverId) {
                        node.copy(
                            pingMs = result.latencyMs,
                            pingStatus = result.status,
                            ipv4Address = result.ipv4 ?: node.ipv4Address,
                            ipv6Address = result.ipv6 ?: node.ipv6Address
                        )
                    } else {
                        node
                    }
                }
            }
        }
    }

    fun selectServer(serverId: String) {
        deviceIdManager.saveSelectedServerId(serverId)
        _baseState.update { it.copy(selectedServerId = serverId) }
    }

    fun setSortOption(option: SortOption) {
        _baseState.update { it.copy(sortOption = option) }
    }

    fun setIpFilter(filter: IpFilter) {
        _baseState.update { it.copy(ipFilter = filter) }
    }

    fun saveDnsConfig(config: DnsConfig): Boolean {
        if (!NetworkUtils.isValidDnsAddress(config.primaryDns)) {
            _baseState.update { it.copy(bannerMessage = "Primary DNS IP address is invalid.") }
            return false
        }
        if (config.secondaryDns.isNotBlank() && !NetworkUtils.isValidDnsAddress(config.secondaryDns)) {
            _baseState.update { it.copy(bannerMessage = "Secondary DNS IP address is invalid.") }
            return false
        }
        if (config.enableIpv6 && config.primaryDnsV6.isNotBlank() &&
            !NetworkUtils.isValidDnsAddress(config.primaryDnsV6)
        ) {
            _baseState.update { it.copy(bannerMessage = "IPv6 DNS address is invalid.") }
            return false
        }
        deviceIdManager.saveDnsConfig(config)
        _baseState.update { it.copy(dnsConfig = config, bannerMessage = "DNS & routing settings saved.") }
        return true
    }

    fun clearBannerMessage() {
        _baseState.update { it.copy(bannerMessage = null) }
    }

    fun getSelectedServerOrNull(): ServerNode? {
        val id = _baseState.value.selectedServerId
        return _rawServers.value.firstOrNull { it.id == id } ?: _rawServers.value.firstOrNull()
    }

    fun startVpn() {
        val server = getSelectedServerOrNull()
        if (server == null) {
            _baseState.update { it.copy(bannerMessage = "Select a server before connecting.") }
            return
        }
        SecureVpnService.startConnection(appContext, server, _baseState.value.dnsConfig)
        reportHeartbeat(isConnected = true)
    }

    fun stopVpn() {
        SecureVpnService.stopConnection(appContext)
        reportHeartbeat(isConnected = false)
    }

    fun refreshSupportData() {
        viewModelScope.launch {
            val session = deviceIdManager.loadSession()
            val updateCfg = activationApi.fetchLatestUpdateConfig().getOrNull()
            val messages = if (session != null) {
                activationApi.fetchAdminMessages(
                    code = session.code,
                    deviceId = deviceIdManager.getOrCreateDeviceId()
                ).getOrDefault(emptyList())
            } else {
                emptyList()
            }
            _baseState.update {
                it.copy(
                    adminMessages = messages,
                    updateConfig = updateCfg ?: it.updateConfig
                )
            }
        }
    }

    private fun reportHeartbeat(isConnected: Boolean) {
        val session = deviceIdManager.loadSession() ?: return
        val deviceId = deviceIdManager.getOrCreateDeviceId()
        val deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
        val androidVer = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        viewModelScope.launch {
            activationApi.sendDeviceHeartbeat(
                code = session.code,
                deviceId = deviceId,
                deviceModel = deviceModel,
                androidVersion = androidVer,
                appVersion = BuildConfig.VERSION_NAME,
                isConnected = isConnected
            )
        }
    }

    fun logoutAndDeactivateLocal() {
        SecureVpnService.stopConnection(appContext)
        deviceIdManager.clearSession()
        _rawServers.value = emptyList()
        _baseState.update {
            it.copy(
                isActivated = false,
                selectedServerId = null,
                activationError = null,
                bannerMessage = null
            )
        }
    }

    private fun filterAndSortServers(
        servers: List<ServerNode>,
        sortOption: SortOption,
        ipFilter: IpFilter
    ): List<ServerNode> {
        val filtered = when (ipFilter) {
            IpFilter.ALL -> servers
            IpFilter.IPV4_ONLY -> servers.filter { it.hasIpv4 }
            IpFilter.IPV6_SUPPORTED -> servers.filter { it.hasIpv6 }
        }

        return when (sortOption) {
            SortOption.PING_LOW_TO_HIGH -> filtered.sortedWith(
                compareBy<ServerNode> { node ->
                    when {
                        node.pingStatus == PingStatus.OK && node.pingMs != null -> 0
                        node.pingStatus == PingStatus.TESTING -> 1
                        node.pingStatus == PingStatus.UNTESTED -> 2
                        else -> 3
                    }
                }.thenBy { it.pingMs ?: Long.MAX_VALUE }
                    .thenBy { it.remark.lowercase() }
            )
            SortOption.NAME_ASC -> filtered.sortedBy { it.remark.lowercase() }
            SortOption.NAME_DESC -> filtered.sortedByDescending { it.remark.lowercase() }
        }
    }

    private fun calculateRemainingDays(isoDate: String): Long {
        return try {
            val expiry = try {
                OffsetDateTime.parse(isoDate).toInstant()
            } catch (_: Exception) {
                Instant.parse(isoDate)
            }
            val duration = Duration.between(Instant.now(), expiry)
            if (duration.isNegative) 0L else duration.toDays()
        } catch (_: Exception) {
            0L
        }
    }
}
