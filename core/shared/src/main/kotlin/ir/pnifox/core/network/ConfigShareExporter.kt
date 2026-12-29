package ir.pnifox.core.network

import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.model.ProxyProfile
import ir.pnifox.core.model.ProxyProtocol
import ir.pnifox.core.vpn.ConfigBuilders
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

data class ExportedJsonConfig(
    val engineLabel: String,
    val json: String,
)

/**
 * Exports any [ProxyProfile] in standard cross-client formats:
 * - Standard URI (`vless://`, `vmess://`, `trojan://`, `ss://`, `hysteria2://`, `tuic://`, `wireguard://`, `anytls://`, `masque://`)
 * - Batch subscription URI list (newline-separated)
 * - Pretty-printed Xray or Sing-box JSON configuration
 */
@OptIn(ExperimentalEncodingApi::class)
object ConfigShareExporter {

    private val TLS_PORTS = setOf(443, 8443, 2053, 2083, 2087, 2096)

    private fun enc(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")

    private fun formatHostForUri(host: String): String {
        val h = host.trim()
        return if (h.contains(':') && !h.startsWith("[")) "[$h]" else h
    }

    private fun hasTls(profile: ProxyProfile): Boolean =
        profile.sni.isNotBlank() || profile.port in TLS_PORTS

    /**
     * Returns a standard shareable URI for [profile].
     * Uses [ProxyProfile.rawUri] when it is already a valid non-JSON URI, otherwise synthesizes
     * a clean standards-compliant URI from the profile's structured fields.
     */
    fun exportUri(profile: ProxyProfile): String {
        val raw = profile.rawUri.trim()
        if (raw.startsWith("{")) return ""
        if (raw.isNotBlank() && !raw.startsWith("{") && raw.contains("://")) {
            return raw
        }
        val host = formatHostForUri(profile.address)
        val port = profile.port
        val tag = enc(profile.name.ifBlank { "${profile.protocol.displayName}-${profile.address}" })
        val isTls = hasTls(profile)

        return when (profile.protocol) {
            ProxyProtocol.VLESS -> {
                val params = linkedMapOf<String, String>()
                params["encryption"] = "none"
                params["type"] = profile.transport.ifBlank { "tcp" }
                if (profile.realityPublicKey.isNotBlank()) {
                    params["security"] = "reality"
                    params["pbk"] = profile.realityPublicKey
                    if (profile.realityShortId.isNotBlank()) params["sid"] = profile.realityShortId
                    if (profile.sni.isNotBlank()) params["sni"] = profile.sni
                    params["fp"] = profile.tlsFingerprint.ifBlank { "chrome" }
                } else if (isTls) {
                    params["security"] = "tls"
                    if (profile.sni.isNotBlank()) params["sni"] = profile.sni
                    params["fp"] = profile.tlsFingerprint.ifBlank { "chrome" }
                } else {
                    params["security"] = "none"
                }
                if (profile.transport.equals("ws", ignoreCase = true) || profile.transport.equals("httpupgrade", ignoreCase = true)) {
                    if (profile.sni.isNotBlank()) params["host"] = profile.sni
                    if (profile.pathOrServiceName.isNotBlank()) params["path"] = profile.pathOrServiceName
                } else if (profile.transport.equals("grpc", ignoreCase = true) && profile.pathOrServiceName.isNotBlank()) {
                    params["serviceName"] = profile.pathOrServiceName
                }
                val q = params.entries.joinToString("&") { (k, v) -> "$k=${enc(v)}" }
                "vless://${profile.secret}@$host:$port?$q#$tag"
            }

            ProxyProtocol.TROJAN -> {
                val params = linkedMapOf<String, String>()
                params["type"] = profile.transport.ifBlank { "tcp" }
                params["security"] = if (isTls) "tls" else "none"
                if (profile.sni.isNotBlank()) params["sni"] = profile.sni
                params["fp"] = profile.tlsFingerprint.ifBlank { "chrome" }
                if (profile.transport.equals("ws", ignoreCase = true)) {
                    if (profile.sni.isNotBlank()) params["host"] = profile.sni
                    if (profile.pathOrServiceName.isNotBlank()) params["path"] = profile.pathOrServiceName
                } else if (profile.transport.equals("grpc", ignoreCase = true) && profile.pathOrServiceName.isNotBlank()) {
                    params["serviceName"] = profile.pathOrServiceName
                }
                val q = params.entries.joinToString("&") { (k, v) -> "$k=${enc(v)}" }
                "trojan://${enc(profile.secret)}@$host:$port?$q#$tag"
            }

            ProxyProtocol.VMESS -> {
                val obj = buildJsonObject {
                    put("v", "2")
                    put("ps", profile.name.ifBlank { "VMess-${profile.address}" })
                    put("add", profile.address)
                    put("port", port.toString())
                    put("id", profile.secret)
                    put("aid", "0")
                    put("net", profile.transport.ifBlank { "tcp" })
                    put("type", "none")
                    put("host", profile.sni)
                    put("path", profile.pathOrServiceName)
                    put("tls", if (isTls) "tls" else "")
                    put("sni", profile.sni)
                    put("fp", profile.tlsFingerprint.ifBlank { "chrome" })
                }
                val b64 = Base64.Default.encode(obj.toString().toByteArray(StandardCharsets.UTF_8))
                "vmess://$b64"
            }

            ProxyProtocol.SHADOWSOCKS -> {
                val creds = if (':' in profile.secret) {
                    profile.secret
                } else {
                    "aes-256-gcm:${profile.secret}"
                }
                val userInfo = Base64.UrlSafe.encode(creds.toByteArray(StandardCharsets.UTF_8))
                    .trimEnd('=')
                "ss://$userInfo@$host:$port#$tag"
            }

            ProxyProtocol.HYSTERIA2 -> {
                val params = linkedMapOf<String, String>()
                if (profile.sni.isNotBlank()) params["sni"] = profile.sni
                val q = if (params.isEmpty()) "" else "?" + params.entries.joinToString("&") { (k, v) -> "$k=${enc(v)}" }
                "hysteria2://${enc(profile.secret)}@$host:$port$q#$tag"
            }

            ProxyProtocol.TUIC -> {
                val params = linkedMapOf<String, String>()
                if (profile.sni.isNotBlank()) params["sni"] = profile.sni
                params["alpn"] = "h3"
                val q = "?" + params.entries.joinToString("&") { (k, v) -> "$k=${enc(v)}" }
                val userInfo = if (profile.secret.contains(':')) {
                    val u = profile.secret.substringBefore(':')
                    val p = profile.secret.substringAfter(':')
                    "${enc(u)}:${enc(p)}"
                } else {
                    enc(profile.secret)
                }
                "tuic://$userInfo@$host:$port$q#$tag"
            }

            ProxyProtocol.WIREGUARD -> {
                val params = linkedMapOf<String, String>()
                if (profile.realityPublicKey.isNotBlank()) params["publickey"] = profile.realityPublicKey
                if (profile.pathOrServiceName.isNotBlank()) params["address"] = profile.pathOrServiceName
                val q = if (params.isEmpty()) "" else "?" + params.entries.joinToString("&") { (k, v) -> "$k=${enc(v)}" }
                "wireguard://${enc(profile.secret)}@$host:$port$q#$tag"
            }

            ProxyProtocol.ANYTLS -> {
                val params = linkedMapOf<String, String>()
                if (profile.sni.isNotBlank()) params["sni"] = profile.sni
                val q = if (params.isEmpty()) "" else "?" + params.entries.joinToString("&") { (k, v) -> "$k=${enc(v)}" }
                "anytls://${enc(profile.secret)}@$host:$port$q#$tag"
            }

            ProxyProtocol.AETHER -> {
                val base = profile.rawUri.trim().substringBefore('#')
                if (base.startsWith("aether://", ignoreCase = true)) "$base#$tag" else "aether://#$tag"
            }
            ProxyProtocol.MASQUE -> {
                val params = linkedMapOf<String, String>()
                if (profile.sni.isNotBlank()) params["sni"] = profile.sni
                val q = if (params.isEmpty()) "" else "?" + params.entries.joinToString("&") { (k, v) -> "$k=${enc(v)}" }
                "masque://${enc(profile.secret)}@$host:$port$q#$tag"
            }
        }
    }

    /**
     * Exports a list of profiles as newline-separated standard URIs (compatible with all standard proxy clients).
     */
    fun exportAllUris(profiles: List<ProxyProfile>): String =
        profiles.mapNotNull { p ->
            val u = exportUri(p).trim()
            u.takeIf { it.isNotBlank() && !it.startsWith("{") }
        }.joinToString("\n")

    /**
     * Exports a complete, ready-to-import Xray or Sing-box JSON configuration for [profile].
     */
    fun exportCoreJson(
        profile: ProxyProfile,
        appSettings: AppSettings = AppSettings(),
        socksPort: Int = 10808,
    ): ExportedJsonConfig {
        val rawTrim = profile.rawUri.trimStart()
        if (rawTrim.startsWith("{")) {
            return ExportedJsonConfig(
                engineLabel = "Custom JSON",
                json = ShareLinkParser.formatPrettyJson(rawTrim),
            )
        }
        val cleanProfile = profile.copy(spoofLocalhost40443 = false)
        val useSingBox = profile.protocol == ProxyProtocol.HYSTERIA2 ||
            profile.protocol == ProxyProtocol.WIREGUARD ||
            profile.protocol == ProxyProtocol.TUIC ||
            profile.protocol == ProxyProtocol.ANYTLS
        val compact = if (useSingBox) {
            ConfigBuilders.buildSingBoxConfig(cleanProfile, appSettings, socksPort)
        } else {
            ConfigBuilders.buildXrayConfig(cleanProfile, appSettings, socksPort, hasGeoAssets = false)
        }
        return ExportedJsonConfig(
            engineLabel = if (useSingBox) "Sing-box JSON" else "Xray JSON",
            json = ShareLinkParser.formatPrettyJson(compact),
        )
    }

    fun suggestedFilename(profile: ProxyProfile, extension: String): String {
        val slug = profile.name
            .lowercase()
            .replace(Regex("[^a-z0-9_-]+"), "-")
            .trim('-')
            .take(32)
            .ifBlank { profile.protocol.name.lowercase() }
        val ext = extension.trimStart('.').ifBlank { "txt" }
        return "pnifox-$slug.$ext"
    }
}
