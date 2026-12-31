package com.securevpn.client.vpn

import com.securevpn.client.data.model.DnsConfig
import com.securevpn.client.data.model.ServerNode

data class VpnCoreConfig(
    val server: ServerNode,
    val dnsConfig: DnsConfig,
    val tunFd: Int
)

/**
 * Abstraction layer for plugging in a real VPN core binary:
 * - sing-box (`libbox.aar`)
 * - Xray-core (`libv2ray.aar`)
 */
interface VpnCoreEngine {
    suspend fun start(config: VpnCoreConfig): Result<Unit>
    suspend fun stop()
    fun querySpeedBytesPerSec(): Pair<Long, Long>
}

/**
 * Safe default adapter used before dropping `libbox.aar` or `libv2ray.aar` into `app/libs/`.
 * Replace the body of [start] / [stop] / [querySpeedBytesPerSec] with your chosen core's SDK calls.
 */
class CoreEngineAdapter : VpnCoreEngine {

    @Volatile
    private var running: Boolean = false

    override suspend fun start(config: VpnCoreConfig): Result<Unit> {
        return try {
            // TODO: Wire real core here, for example:
            // - Xray-core (libv2ray.aar):
            //     val xrayJson = buildXrayConfig(config.server, config.dnsConfig)
            //     v2rayPoint.configureFileContent = xrayJson
            //     v2rayPoint.runLoop(false)
            //
            // - sing-box (libbox.aar):
            //     val singBoxJson = buildSingBoxConfig(config.server, config.dnsConfig)
            //     Libbox.newService(singBoxJson, platformInterface).start()
            running = true
            Result.success(Unit)
        } catch (e: Exception) {
            running = false
            Result.failure(e)
        }
    }

    override suspend fun stop() {
        if (!running) return
        // TODO: Stop Xray-core / sing-box loop cleanly here.
        running = false
    }

    override fun querySpeedBytesPerSec(): Pair<Long, Long> {
        // TODO: Return real (uploadBytesPerSec, downloadBytesPerSec) from core stats API.
        return 0L to 0L
    }
}
