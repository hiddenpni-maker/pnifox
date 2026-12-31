package ir.pnifox.core.vpn

import ir.pnifox.core.model.CountryFlagHelper
import ir.pnifox.core.model.TunnelBearServerOption
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/**
 * Pure JVM parser for OpenVPN `.ovpn` profiles and official TunnelBear `openvpn.zip` archives,
 * plus safe `sing-box` 1.14 `openvpn-client` endpoint JSON generation.
 */
object OpenVpnConfigBuilder {

    const val TUNNELBEAR_OPENVPN_ZIP_URL = "https://tunnelbear.s3.amazonaws.com/support/linux/openvpn.zip"
    const val TUNNELBEAR_PRIVATE_KEY_ZIP_URL = "https://tunnelbear.s3.amazonaws.com/support/linux/PrivateKey.key.zip"
    private const val MAX_ZIP_ENTRIES = 200
    private const val MAX_ENTRY_BYTES = 512 * 1024
    private const val MAX_TOTAL_BYTES = 10 * 1024 * 1024

    private val prettyJson = Json { prettyPrint = true }

    fun extractPrivateKeyPem(bytes: ByteArray): String {
        if (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            runCatching {
                ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                    var count = 0
                    while (count++ < MAX_ZIP_ENTRIES) {
                        val entry = zis.nextEntry ?: break
                        if (entry.isDirectory) {
                            zis.closeEntry()
                            continue
                        }
                        val base = entry.name.replace('\\', '/').substringAfterLast('/')
                        if (base.endsWith(".key", ignoreCase = true) || base.endsWith(".pem", ignoreCase = true)) {
                            val buf = java.io.ByteArrayOutputStream()
                            val chunk = ByteArray(4096)
                            while (true) {
                                val n = zis.read(chunk)
                                if (n <= 0) break
                                if (buf.size() + n > MAX_ENTRY_BYTES) {
                                    buf.reset()
                                    break
                                }
                                buf.write(chunk, 0, n)
                            }
                            zis.closeEntry()
                            val pem = buf.toString(Charsets.UTF_8.name()).trim()
                            if (pem.contains("PRIVATE KEY")) return pem
                        } else {
                            zis.closeEntry()
                        }
                    }
                }
            }
        }
        val raw = runCatching { bytes.toString(Charsets.UTF_8).trim() }.getOrDefault("")
        return if (raw.contains("PRIVATE KEY")) raw else ""
    }

    fun parseZipBundle(zipBytes: ByteArray, extraKeyPem: String = ""): List<TunnelBearServerOption> {
        val entries = linkedMapOf<String, String>()
        var totalRead = 0
        var count = 0
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                count++
                if (count > MAX_ZIP_ENTRIES) break
                if (entry.isDirectory) {
                    zis.closeEntry()
                    continue
                }
                val normName = entry.name.replace('\\', '/')
                if (normName.contains("..") || normName.startsWith("/")) {
                    zis.closeEntry()
                    continue
                }
                val baseName = normName.substringAfterLast('/')
                if (baseName.isBlank()) {
                    zis.closeEntry()
                    continue
                }
                val buf = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                var budgetExceeded = false
                while (true) {
                    val n = zis.read(chunk)
                    if (n <= 0) break
                    if (buf.size() + n > MAX_ENTRY_BYTES) {
                        buf.reset()
                        break
                    }
                    totalRead += n
                    if (totalRead > MAX_TOTAL_BYTES) {
                        budgetExceeded = true
                        buf.reset()
                        break
                    }
                    buf.write(chunk, 0, n)
                }
                zis.closeEntry()
                if (budgetExceeded) break
                if (buf.size() > 0 && (
                        baseName.endsWith(".ovpn", ignoreCase = true) ||
                            baseName.endsWith(".crt", ignoreCase = true) ||
                            baseName.endsWith(".pem", ignoreCase = true) ||
                            baseName.endsWith(".key", ignoreCase = true)
                        )
                ) {
                    entries[baseName] = buf.toString(Charsets.UTF_8.name())
                }
            }
        }

        val sharedCa = entries.entries.firstOrNull { (k, _) ->
            k.contains("ca", ignoreCase = true) && (k.endsWith(".crt", true) || k.endsWith(".pem", true))
        }?.value.orEmpty()
        val sharedCert = entries.entries.firstOrNull { (k, _) ->
            (k.contains("user", ignoreCase = true) || k.contains("client", ignoreCase = true)) &&
                (k.endsWith(".crt", true) || k.endsWith(".pem", true))
        }?.value.orEmpty()
        val sharedKey = entries.entries.firstOrNull { (k, _) ->
            k.endsWith(".key", ignoreCase = true)
        }?.value.orEmpty().ifBlank { extraKeyPem.trim() }

        return entries.entries
            .filter { (k, _) -> k.endsWith(".ovpn", ignoreCase = true) }
            .mapNotNull { (fileName, text) ->
                parseSingleOvpn(
                    fileName = fileName,
                    text = text,
                    externalFiles = entries,
                    fallbackCa = sharedCa,
                    fallbackCert = sharedCert,
                    fallbackKey = sharedKey,
                )
            }
            .sortedBy { it.name.lowercase() }
    }

    fun parseSingleOvpn(
        fileName: String,
        text: String,
        externalFiles: Map<String, String> = emptyMap(),
        fallbackCa: String = "",
        fallbackCert: String = "",
        fallbackKey: String = "",
    ): TunnelBearServerOption? {
        var host = ""
        var port = 443
        var proto = "udp"
        var cipher = ""
        val dataCiphers = mutableListOf<String>()
        var auth = ""
        var keyDirection = ""

        var caPem = extractInlineBlock(text, "ca")
        var certPem = extractInlineBlock(text, "cert")
        var keyPem = extractInlineBlock(text, "key")
        val tlsAuthPem = extractInlineBlock(text, "tls-auth")
        val tlsCryptPem = extractInlineBlock(text, "tls-crypt")

        var insideBlock = false
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) continue
            if (line.startsWith("</")) {
                insideBlock = false
                continue
            }
            if (line.startsWith("<")) {
                insideBlock = true
                continue
            }
            if (insideBlock) continue
            val parts = line.split(Regex("""\s+""")).filter { it.isNotBlank() }
            if (parts.isEmpty()) continue
            when (parts[0].lowercase()) {
                "remote" -> if (parts.size >= 2 && host.isBlank()) {
                    host = parts[1].trim()
                    if (parts.size >= 3) {
                        port = parts[2].toIntOrNull()?.takeIf { it in 1..65535 } ?: 443
                    }
                    if (parts.size >= 4) {
                        val p = parts[3].lowercase()
                        if (p.startsWith("tcp")) proto = "tcp"
                        else if (p.startsWith("udp")) proto = "udp"
                    }
                }
                "proto" -> if (parts.size >= 2) {
                    val p = parts[1].lowercase()
                    proto = if (p.startsWith("tcp")) "tcp" else "udp"
                }
                "port" -> if (parts.size >= 2) {
                    port = parts[1].toIntOrNull()?.takeIf { it in 1..65535 } ?: port
                }
                "cipher" -> if (parts.size >= 2) cipher = parts[1].trim()
                "data-ciphers" -> if (parts.size >= 2) {
                    parts.drop(1).joinToString(":").split(':').map { it.trim() }.filter { it.isNotBlank() }
                        .forEach { if (it !in dataCiphers) dataCiphers.add(it) }
                }
                "auth" -> if (parts.size >= 2) auth = parts[1].trim()
                "key-direction" -> if (parts.size >= 2) keyDirection = parts[1].trim()
                "ca" -> if (caPem.isBlank() && parts.size >= 2) {
                    caPem = lookupExternal(parts[1], externalFiles)
                }
                "cert" -> if (certPem.isBlank() && parts.size >= 2) {
                    certPem = lookupExternal(parts[1], externalFiles)
                }
                "key" -> if (keyPem.isBlank() && parts.size >= 2) {
                    keyPem = lookupExternal(parts[1], externalFiles)
                }
            }
        }

        if (host.isBlank()) return null
        if (caPem.isBlank()) caPem = fallbackCa
        if (certPem.isBlank()) certPem = fallbackCert
        if (keyPem.isBlank()) keyPem = fallbackKey

        val cleanDisplayName = fileName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .removeSuffix(".ovpn")
            .removeSuffix(".OVPN")
            .replace("TunnelBear", "", ignoreCase = true)
            .replace('_', ' ')
            .replace('-', ' ')
            .trim()
            .ifBlank { host }

        val cc = CountryFlagHelper.extractCountryCode(cleanDisplayName)
            ?: CountryFlagHelper.extractCountryCode(host.substringBefore('.'))
            ?: ""

        val stableId = (cleanDisplayName + "_" + host + "_" + port)
            .lowercase()
            .replace(Regex("""[^a-z0-9_]+"""), "_")
            .trim('_')
            .take(64)

        return TunnelBearServerOption(
            id = stableId.ifBlank { host },
            name = cleanDisplayName,
            countryCode = cc,
            host = host,
            port = port,
            proto = proto,
            cipher = cipher,
            dataCiphers = dataCiphers,
            auth = auth,
            caPem = caPem.trim(),
            certPem = certPem.trim(),
            keyPem = keyPem.trim(),
            tlsAuthPem = tlsAuthPem.trim(),
            tlsCryptPem = tlsCryptPem.trim(),
            keyDirection = keyDirection,
        )
    }

    private fun lookupExternal(rawRef: String, externalFiles: Map<String, String>): String {
        val base = rawRef.trim('"', '\'').replace('\\', '/').substringAfterLast('/')
        return externalFiles[base]
            ?: externalFiles.entries.firstOrNull { it.key.equals(base, ignoreCase = true) }?.value
            ?: ""
    }

    private fun extractInlineBlock(text: String, tag: String): String {
        val regex = Regex("""<$tag>\s*(.*?)\s*</$tag>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        return regex.find(text)?.groupValues?.getOrNull(1)?.trim().orEmpty()
    }

    fun buildSingBoxOpenVpnConfig(
        server: TunnelBearServerOption,
        username: String,
        password: String,
        localSocksPort: Int,
        allowLan: Boolean = false,
        httpProxyPort: Int = 0,
        upstreamSocksPort: Int? = null,
        protocolOverride: String = "auto",
        caPath: String = "",
        clientCertPath: String = "",
        clientKeyPath: String = "",
        resolvedServerIp: String? = null,
        upstreamSupportsUdp: Boolean = false,
        dnsServerIp: String = "1.1.1.1",
        @Suppress("UNUSED_PARAMETER") ipv6Enabled: Boolean = false,
    ): String {
        // When chained over a local SOCKS5 proxy (WARP MASQUE MTU=1280 or OpenRung), default "auto"
        // to TCP 443 so the outer netstack cleanly segments OpenVPN frames instead of blackholing
        // large TLS/HTTPS packets (>1280B) over UDP. Explicit user "udp" override is still respected
        // when the upstream supports UDP ASSOCIATE (WARP).
        val effectiveNetwork = when {
            upstreamSocksPort != null && !upstreamSupportsUdp -> "tcp"
            protocolOverride.equals("tcp", ignoreCase = true) -> "tcp"
            protocolOverride.equals("udp", ignoreCase = true) -> "udp"
            upstreamSocksPort != null -> "tcp"
            else -> if (server.proto.equals("tcp", ignoreCase = true)) "tcp" else "udp"
        }
        val safeInTunnelDns = dnsServerIp.trim().takeIf {
            Regex("""^\d{1,3}(\.\d{1,3}){3}$""").matches(it)
        } ?: "1.1.1.1"

        val tlsObj: JsonObject = buildJsonObject {
            if (caPath.isNotBlank()) put("certificate_path", caPath)
            // Official TunnelBear openvpn.zip ships UserCertificate.crt without PrivateKey.key;
            // emitting an unpaired client_certificate_path causes sing-box TLS initialization to fail.
            if (clientCertPath.isNotBlank() && clientKeyPath.isNotBlank()) {
                put("client_certificate_path", clientCertPath)
                put("client_key_path", clientKeyPath)
            }
            val wrapKey = server.tlsCryptPem.ifBlank { server.tlsAuthPem }
            if (wrapKey.isNotBlank()) {
                put(
                    "control_wrap",
                    buildJsonObject {
                        put("type", if (server.tlsCryptPem.isNotBlank()) "tls_crypt" else "tls_auth")
                        put("key", wrapKey)
                    },
                )
            }
        }

        val effectiveServerAddr = resolvedServerIp?.trim()?.takeIf {
            it.isNotBlank() && Regex("^\\d{1,3}(\\.\\d{1,3}){3}$").matches(it)
        } ?: server.host
        val endpointObj: JsonObject = buildJsonObject {
            put("type", "openvpn-client")
            put("tag", "ovpn-out")
            put("mode", "tls")
            put("server", effectiveServerAddr)
            put("server_port", server.port)
            put("network", effectiveNetwork)
            put("system", false)
            if (username.isNotBlank()) put("username", username)
            if (password.isNotBlank()) put("password", password)
            if (server.cipher.isNotBlank()) put("cipher", server.cipher)
            val effectiveDataCiphers = if (server.dataCiphers.isNotEmpty()) {
                server.dataCiphers
            } else if (server.cipher.isNotBlank()) {
                listOf("AES-256-GCM", "AES-128-GCM", "CHACHA20-POLY1305", server.cipher).distinct()
            } else {
                emptyList()
            }
            if (effectiveDataCiphers.isNotEmpty()) {
                put("data_ciphers", JsonArray(effectiveDataCiphers.map { JsonPrimitive(it) }))
            }
            if (server.auth.isNotBlank()) put("auth", server.auth)
            if (upstreamSocksPort != null) put("detour", "upstream-socks")
            put("domain_resolver", "bootstrap-dns")
            put("tls", tlsObj)
        }

        val listenHost = if (allowLan) "0.0.0.0" else "127.0.0.1"
        val inbounds = buildJsonArray {
            add(
                buildJsonObject {
                    put("type", "socks")
                    put("tag", "socks-in")
                    put("listen", listenHost)
                    put("listen_port", localSocksPort)
                },
            )
            if (allowLan && httpProxyPort > 0) {
                add(
                    buildJsonObject {
                        put("type", "http")
                        put("tag", "http-in")
                        put("listen", listenHost)
                        put("listen_port", httpProxyPort)
                    },
                )
            }
        }

        val outbounds = buildJsonArray {
            if (upstreamSocksPort != null) {
                add(
                    buildJsonObject {
                        put("type", "socks")
                        put("tag", "upstream-socks")
                        put("server", "127.0.0.1")
                        put("server_port", upstreamSocksPort)
                    },
                )
            }
            add(
                buildJsonObject {
                    put("type", "direct")
                    put("tag", "direct")
                },
            )
        }

        val bootstrapDnsServer: JsonObject = if (upstreamSocksPort != null) {
            buildJsonObject {
                put("type", "https")
                put("tag", "bootstrap-dns")
                put("server", "1.1.1.1")
                put("server_port", 443)
                put("path", "/dns-query")
                put(
                    "tls",
                    buildJsonObject {
                        put("enabled", true)
                        put("server_name", "cloudflare-dns.com")
                    },
                )
                put("detour", "upstream-socks")
            }
        } else {
            // Use Cloudflare IP-literal DoH (1.1.1.1:443) instead of 8.8.8.8:443 (which some Iran ISPs
            // like Fanap Telecom actively TCP-RST) and avoid plain UDP/53 poisoning (10.10.34.x).
            buildJsonObject {
                put("type", "https")
                put("tag", "bootstrap-dns")
                put("server", "1.1.1.1")
                put("server_port", 443)
                put("path", "/dns-query")
                put(
                    "tls",
                    buildJsonObject {
                        put("enabled", true)
                        put("server_name", "cloudflare-dns.com")
                    },
                )
            }
        }

        val root = buildJsonObject {
            put(
                "log",
                buildJsonObject {
                    put("level", "warn")
                    put("timestamp", true)
                },
            )
            put(
                "dns",
                buildJsonObject {
                    put(
                        "servers",
                        buildJsonArray {
                            add(bootstrapDnsServer)
                            add(
                                buildJsonObject {
                                    // Fast in-tunnel UDP/53 DNS inside the already-encrypted OpenVPN tunnel:
                                    // avoids TLS-inside-OpenVPN-inside-WARP MTU blackholing & 10s DoH timeouts.
                                    put("type", "udp")
                                    put("tag", "ovpn-dns")
                                    put("server", safeInTunnelDns)
                                    put("server_port", 53)
                                    put("detour", "ovpn-out")
                                },
                            )
                        },
                    )
                    put("strategy", "ipv4_only")
                    put("final", "ovpn-dns")
                },
            )
            put("inbounds", inbounds)
            put("endpoints", buildJsonArray { add(endpointObj) })
            put("outbounds", outbounds)
            put(
                "route",
                buildJsonObject {
                    put("default_domain_resolver", "bootstrap-dns")
                    put(
                        "rules",
                        buildJsonArray {
                            add(
                                buildJsonObject {
                                    put("action", "sniff")
                                },
                            )
                            add(
                                buildJsonObject {
                                    put("ip_version", 6)
                                    put("action", "reject")
                                },
                            )
                            add(
                                buildJsonObject {
                                    put("ip_is_private", true)
                                    put("action", "route")
                                    put("outbound", "direct")
                                },
                            )
                        },
                    )
                    put("final", "ovpn-out")
                },
            )
        }
        return prettyJson.encodeToString(JsonObject.serializer(), root)
    }
}
