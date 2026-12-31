package com.securevpn.client.data

import com.securevpn.client.BuildConfig
import com.securevpn.client.data.model.ActivateCodeRequest
import com.securevpn.client.data.model.ActivationResponse
import com.securevpn.client.data.model.AdminMessage
import com.securevpn.client.data.model.AppUpdateConfig
import com.securevpn.client.data.model.DeviceStatusRequest
import com.securevpn.client.data.model.MessagesRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Communicates with Supabase RPC endpoint (`activate_code`) and fetches
 * PasarGuard subscription links.
 *
 * Security notes:
 * - Only public SUPABASE_URL and SUPABASE_ANON_KEY are injected via BuildConfig.
 * - No service_role keys, admin credentials, or code lists exist in the APK.
 */
class ActivationApi(
    private val supabaseUrl: String = BuildConfig.SUPABASE_URL,
    private val supabaseAnonKey: String = BuildConfig.SUPABASE_ANON_KEY
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun activateCode(code: String, deviceId: String): Result<ActivationResponse> =
        withContext(Dispatchers.IO) {
            if (supabaseUrl.isBlank() || supabaseAnonKey.isBlank()) {
                return@withContext Result.failure(
                    IllegalStateException(
                        "Supabase credentials are missing. Configure SUPABASE_URL and SUPABASE_ANON_KEY in local.properties or GitHub Secrets."
                    )
                )
            }

            try {
                val cleanBase = supabaseUrl.trimEnd('/')
                val endpoint = "$cleanBase/rest/v1/rpc/activate_code"
                val payload = json.encodeToString(
                    ActivateCodeRequest.serializer(),
                    ActivateCodeRequest(code = code.trim(), deviceId = deviceId.trim())
                )

                val request = Request.Builder()
                    .url(endpoint)
                    .post(payload.toRequestBody(jsonMediaType))
                    .header("apikey", supabaseAnonKey)
                    .header("Authorization", "Bearer $supabaseAnonKey")
                    .header("Content-Type", "application/json")
                    .build()

                client.newCall(request).execute().use { response ->
                    val bodyText = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(
                            IOException("Server error (${response.code}). Please try again later.")
                        )
                    }
                    val parsed = json.decodeFromString(ActivationResponse.serializer(), bodyText)
                    Result.success(parsed)
                }
            } catch (e: IOException) {
                Result.failure(IOException("Network error: ${e.message ?: "Unable to reach server"}", e))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /**
     * Fetches subscription content from a PasarGuard HTTPS subscription URL.
     * If `vpnLink` itself already contains raw proxy URIs (`vless://`, `vmess://`, etc.),
     * returns it directly without an HTTP call.
     */
    suspend fun fetchSubscriptionContent(vpnLink: String): Result<String> =
        withContext(Dispatchers.IO) {
            val trimmed = vpnLink.trim()
            if (trimmed.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Subscription link is empty."))
            }

            // Already a direct config or multi-line list of configs
            val lower = trimmed.lowercase()
            if (lower.startsWith("vless://") ||
                lower.startsWith("vmess://") ||
                lower.startsWith("trojan://") ||
                lower.startsWith("ss://")
            ) {
                return@withContext Result.success(trimmed)
            }

            if (!lower.startsWith("https://") && !lower.startsWith("http://")) {
                // Might be a raw Base64 blob stored directly
                return@withContext Result.success(trimmed)
            }

            try {
                val request = Request.Builder()
                    .url(trimmed)
                    .header("User-Agent", "SecureVPN-Android/1.0")
                    .get()
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(
                            IOException("Failed to fetch subscription (HTTP ${response.code}).")
                        )
                    }
                    val body = response.body?.string().orEmpty()
                    if (body.isBlank()) {
                        return@withContext Result.failure(IOException("Subscription response is empty."))
                    }
                    Result.success(body)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /**
     * Reports safe non-personal device status (model, Android version, app version, online flag)
     * so the admin panel can show whether a license is currently active.
     */
    suspend fun sendDeviceHeartbeat(
        code: String,
        deviceId: String,
        deviceModel: String,
        androidVersion: String,
        appVersion: String,
        isConnected: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (supabaseUrl.isBlank() || supabaseAnonKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Supabase not configured."))
        }
        try {
            val endpoint = "${supabaseUrl.trimEnd('/')}/rest/v1/rpc/update_device_status"
            val payload = json.encodeToString(
                DeviceStatusRequest.serializer(),
                DeviceStatusRequest(
                    code = code.trim(),
                    deviceId = deviceId.trim(),
                    deviceModel = deviceModel,
                    androidVersion = androidVersion,
                    appVersion = appVersion,
                    isConnected = isConnected
                )
            )
            val request = Request.Builder()
                .url(endpoint)
                .post(payload.toRequestBody(jsonMediaType))
                .header("apikey", supabaseAnonKey)
                .header("Authorization", "Bearer $supabaseAnonKey")
                .header("Content-Type", "application/json")
                .build()
            client.newCall(request).execute().use {
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Fetches broadcast messages and reminders targeted to this activation code.
     */
    suspend fun fetchAdminMessages(code: String, deviceId: String): Result<List<AdminMessage>> =
        withContext(Dispatchers.IO) {
            if (supabaseUrl.isBlank() || supabaseAnonKey.isBlank()) {
                return@withContext Result.success(emptyList())
            }
            try {
                val endpoint = "${supabaseUrl.trimEnd('/')}/rest/v1/rpc/get_my_messages"
                val payload = json.encodeToString(
                    MessagesRequest.serializer(),
                    MessagesRequest(code = code.trim(), deviceId = deviceId.trim())
                )
                val request = Request.Builder()
                    .url(endpoint)
                    .post(payload.toRequestBody(jsonMediaType))
                    .header("apikey", supabaseAnonKey)
                    .header("Authorization", "Bearer $supabaseAnonKey")
                    .header("Content-Type", "application/json")
                    .build()
                client.newCall(request).execute().use { response ->
                    val bodyText = response.body?.string().orEmpty()
                    if (!response.isSuccessful || bodyText.isBlank()) {
                        return@withContext Result.success(emptyList())
                    }
                    val messages = json.decodeFromString(
                        ListSerializer(AdminMessage.serializer()),
                        bodyText
                    )
                    Result.success(messages)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /**
     * Fetches latest APK version and download URL from public.app_config.
     */
    suspend fun fetchLatestUpdateConfig(): Result<AppUpdateConfig?> = withContext(Dispatchers.IO) {
        if (supabaseUrl.isBlank() || supabaseAnonKey.isBlank()) {
            return@withContext Result.success(null)
        }
        try {
            val endpoint = "${supabaseUrl.trimEnd('/')}/rest/v1/app_config?id=eq.1&select=latest_version,download_url,release_notes"
            val request = Request.Builder()
                .url(endpoint)
                .get()
                .header("apikey", supabaseAnonKey)
                .header("Authorization", "Bearer $supabaseAnonKey")
                .build()
            client.newCall(request).execute().use { response ->
                val bodyText = response.body?.string().orEmpty()
                if (!response.isSuccessful || bodyText.isBlank()) {
                    return@withContext Result.success(null)
                }
                val list = json.decodeFromString(
                    ListSerializer(AppUpdateConfig.serializer()),
                    bodyText
                )
                Result.success(list.firstOrNull())
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
