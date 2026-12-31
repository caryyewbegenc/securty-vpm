package com.securevpn.client.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.securevpn.client.data.model.ActivationSession
import com.securevpn.client.data.model.DnsConfig
import java.util.UUID

/**
 * Generates and persists a privacy-friendly app_device_id (UUID v4) without IMEI/MAC.
 * Also stores the active license session, selected server ID, and DNS/IPv6 preferences.
 */
class DeviceIdManager(context: Context) {

    private val prefs: SharedPreferences = createSecurePrefs(context.applicationContext)

    fun getOrCreateDeviceId(): String {
        val existing = prefs.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing

        val generated = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_DEVICE_ID, generated).apply()
        return generated
    }

    fun getMaskedDeviceId(): String {
        val id = getOrCreateDeviceId()
        if (id.length <= 12) return "****"
        return "${id.take(8)}••••${id.takeLast(4)}"
    }

    fun saveSession(session: ActivationSession) {
        prefs.edit()
            .putString(KEY_CODE, session.code)
            .putString(KEY_VPN_LINK, session.vpnLink)
            .putString(KEY_EXPIRES_AT, session.expiresAtIso)
            .apply()
    }

    fun loadSession(): ActivationSession? {
        val code = prefs.getString(KEY_CODE, null)
        val vpnLink = prefs.getString(KEY_VPN_LINK, null)
        val expiresAt = prefs.getString(KEY_EXPIRES_AT, null)
        if (code.isNullOrBlank() || vpnLink.isNullOrBlank() || expiresAt.isNullOrBlank()) {
            return null
        }
        return ActivationSession(code = code, vpnLink = vpnLink, expiresAtIso = expiresAt)
    }

    fun clearSession() {
        prefs.edit()
            .remove(KEY_CODE)
            .remove(KEY_VPN_LINK)
            .remove(KEY_EXPIRES_AT)
            .remove(KEY_SELECTED_SERVER_ID)
            .apply()
    }

    fun saveSelectedServerId(serverId: String?) {
        prefs.edit().apply {
            if (serverId == null) remove(KEY_SELECTED_SERVER_ID)
            else putString(KEY_SELECTED_SERVER_ID, serverId)
        }.apply()
    }

    fun loadSelectedServerId(): String? = prefs.getString(KEY_SELECTED_SERVER_ID, null)

    fun saveDnsConfig(config: DnsConfig) {
        prefs.edit()
            .putString(KEY_PRIMARY_DNS, config.primaryDns.trim())
            .putString(KEY_SECONDARY_DNS, config.secondaryDns.trim())
            .putBoolean(KEY_ENABLE_IPV6, config.enableIpv6)
            .putString(KEY_PRIMARY_DNS_V6, config.primaryDnsV6.trim())
            .apply()
    }

    fun loadDnsConfig(): DnsConfig {
        return DnsConfig(
            primaryDns = prefs.getString(KEY_PRIMARY_DNS, "1.1.1.1").orEmpty().ifBlank { "1.1.1.1" },
            secondaryDns = prefs.getString(KEY_SECONDARY_DNS, "8.8.8.8").orEmpty().ifBlank { "8.8.8.8" },
            enableIpv6 = prefs.getBoolean(KEY_ENABLE_IPV6, true),
            primaryDnsV6 = prefs.getString(KEY_PRIMARY_DNS_V6, "2606:4700:4700::1111")
                .orEmpty()
                .ifBlank { "2606:4700:4700::1111" }
        )
    }

    private fun createSecurePrefs(context: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Throwable) {
            // Fallback for rare devices with broken Keystore implementations
            context.getSharedPreferences(FALLBACK_PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    companion object {
        private const val PREFS_NAME = "secure_vpn_encrypted_prefs"
        private const val FALLBACK_PREFS_NAME = "secure_vpn_prefs"
        private const val KEY_DEVICE_ID = "app_device_id"
        private const val KEY_CODE = "activation_code"
        private const val KEY_VPN_LINK = "vpn_link"
        private const val KEY_EXPIRES_AT = "expires_at"
        private const val KEY_SELECTED_SERVER_ID = "selected_server_id"
        private const val KEY_PRIMARY_DNS = "primary_dns"
        private const val KEY_SECONDARY_DNS = "secondary_dns"
        private const val KEY_ENABLE_IPV6 = "enable_ipv6"
        private const val KEY_PRIMARY_DNS_V6 = "primary_dns_v6"
    }
}
