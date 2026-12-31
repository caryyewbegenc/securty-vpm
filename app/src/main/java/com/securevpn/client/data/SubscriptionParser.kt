package com.securevpn.client.data

import android.util.Base64
import com.securevpn.client.data.model.ServerNode
import com.securevpn.client.data.model.VpnProtocol
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * Parses VPN subscription payloads (Base64-encoded or raw lines) containing:
 * - vless://
 * - vmess://
 * - trojan://
 * - ss:// (SIP002 & legacy Base64)
 */
object SubscriptionParser {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val supportedPrefixes = listOf("vless://", "vmess://", "trojan://", "ss://")

    fun parse(rawContent: String): List<ServerNode> {
        val normalized = rawContent.trim()
        if (normalized.isEmpty()) return emptyList()

        val decoded = if (containsSupportedUri(normalized)) {
            normalized
        } else {
            tryDecodeBase64(normalized) ?: normalized
        }

        return decoded
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && containsSupportedUri(it) }
            .mapNotNull { parseSingleUri(it) }
            .distinctBy { it.id }
            .toList()
    }

    private fun containsSupportedUri(text: String): Boolean {
        val lower = text.lowercase()
        return supportedPrefixes.any { lower.contains(it) }
    }

    private fun parseSingleUri(uriString: String): ServerNode? {
        return try {
            when {
                uriString.startsWith("vmess://", ignoreCase = true) -> parseVmess(uriString)
                uriString.startsWith("vless://", ignoreCase = true) -> parseStandardProxy(uriString, VpnProtocol.VLESS)
                uriString.startsWith("trojan://", ignoreCase = true) -> parseStandardProxy(uriString, VpnProtocol.TROJAN)
                uriString.startsWith("ss://", ignoreCase = true) -> parseShadowsocks(uriString)
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseVmess(uriString: String): ServerNode? {
        val encoded = uriString.substringAfter("://").substringBefore("#").trim()
        val decodedJson = tryDecodeBase64(encoded) ?: return null
        val obj = json.parseToJsonElement(decodedJson).jsonObject

        val host = obj["add"]?.jsonPrimitive?.content?.trim().orEmpty()
        val port = obj["port"]?.jsonPrimitive?.content?.toIntOrNull() ?: return null
        if (host.isEmpty() || port !in 1..65535) return null

        val remark = obj["ps"]?.jsonPrimitive?.content?.trim().takeUnless { it.isNullOrBlank() }
            ?: "$host:$port"
        val sni = obj["sni"]?.jsonPrimitive?.content?.takeUnless { it.isBlank() }
            ?: obj["host"]?.jsonPrimitive?.content?.takeUnless { it.isBlank() }
        val network = obj["net"]?.jsonPrimitive?.content?.takeUnless { it.isBlank() }
        val security = obj["tls"]?.jsonPrimitive?.content?.takeUnless { it.isBlank() }

        return ServerNode(
            id = stableId(uriString),
            remark = remark,
            protocol = VpnProtocol.VMESS,
            host = host,
            port = port,
            rawUri = uriString,
            sni = sni,
            network = network,
            security = security
        )
    }

    private fun parseStandardProxy(uriString: String, protocol: VpnProtocol): ServerNode? {
        val uri = URI(uriString)
        val rawHost = uri.host ?: return null
        val host = rawHost.removePrefix("[").removeSuffix("]")
        val port = uri.port.takeIf { it in 1..65535 } ?: return null
        val remark = uri.rawFragment?.let { urlDecode(it) }?.takeUnless { it.isBlank() }
            ?: "$host:$port"

        val params = parseQueryParams(uri.rawQuery)
        val sni = params["sni"] ?: params["host"]
        val network = params["type"]
        val security = params["security"]

        return ServerNode(
            id = stableId(uriString),
            remark = remark,
            protocol = protocol,
            host = host,
            port = port,
            rawUri = uriString,
            sni = sni,
            network = network,
            security = security
        )
    }

    private fun parseShadowsocks(uriString: String): ServerNode? {
        val withoutScheme = uriString.substringAfter("://")
        val fragment = withoutScheme.substringAfter("#", "")
        val remark = urlDecode(fragment).trim().takeUnless { it.isBlank() }
        val mainPart = withoutScheme.substringBefore("#").substringBefore("?")

        val hostPort = if (mainPart.contains("@")) {
            // SIP002: base64(method:password)@host:port
            mainPart.substringAfter("@")
        } else {
            // Legacy: base64(method:password@host:port)
            val decoded = tryDecodeBase64(mainPart) ?: return null
            decoded.substringAfter("@")
        }

        val (host, port) = splitHostAndPort(hostPort) ?: return null

        return ServerNode(
            id = stableId(uriString),
            remark = remark ?: "$host:$port",
            protocol = VpnProtocol.SHADOWSOCKS,
            host = host,
            port = port,
            rawUri = uriString
        )
    }

    private fun splitHostAndPort(hostPort: String): Pair<String, Int>? {
        val trimmed = hostPort.trim()
        return if (trimmed.startsWith("[")) {
            // IPv6 literal: [2001:db8::1]:443
            val closeBracket = trimmed.indexOf(']')
            if (closeBracket <= 1) return null
            val host = trimmed.substring(1, closeBracket)
            val portStr = trimmed.substring(closeBracket + 1).removePrefix(":")
            val port = portStr.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            host to port
        } else {
            val lastColon = trimmed.lastIndexOf(':')
            if (lastColon <= 0) return null
            val host = trimmed.substring(0, lastColon)
            val port = trimmed.substring(lastColon + 1).toIntOrNull()?.takeIf { it in 1..65535 }
                ?: return null
            host to port
        }
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        return rawQuery.split("&")
            .mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) null
                else urlDecode(pair.substring(0, idx)).lowercase() to urlDecode(pair.substring(idx + 1))
            }
            .toMap()
    }

    private fun tryDecodeBase64(input: String): String? {
        val clean = input.replace("\\s".toRegex(), "")
        val padded = when (clean.length % 4) {
            2 -> "$clean=="
            3 -> "$clean="
            else -> clean
        }
        val flags = listOf(
            Base64.DEFAULT,
            Base64.URL_SAFE or Base64.NO_WRAP,
            Base64.NO_WRAP
        )
        for (flag in flags) {
            try {
                val bytes = Base64.decode(padded, flag)
                val text = String(bytes, StandardCharsets.UTF_8)
                if (text.isNotBlank()) return text
            } catch (_: IllegalArgumentException) {
                // Try next flag
            }
        }
        return null
    }

    private fun urlDecode(value: String): String {
        return try {
            URLDecoder.decode(value, StandardCharsets.UTF_8.name())
        } catch (_: Exception) {
            value
        }
    }

    private fun stableId(uri: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(uri.toByteArray(StandardCharsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }
}
