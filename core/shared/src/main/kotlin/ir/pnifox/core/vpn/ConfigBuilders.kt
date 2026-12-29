package ir.pnifox.core.vpn

import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.model.DnsTunnelMode
import ir.pnifox.core.model.DnsTunnelSettings
import ir.pnifox.core.model.ParsedRuleKind
import ir.pnifox.core.model.PnifoxRulesetsCatalog
import ir.pnifox.core.model.ProxyProfile
import ir.pnifox.core.model.ProxyProtocol
import ir.pnifox.core.model.TransportMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

object ConfigBuilders {

    private val parserJson = Json { ignoreUnknownKeys = true }

    /**
     * Standalone lenient pre-connect profile validator (pure Kotlin, minSdk 24 compatible).
     * Returns null when valid, or a human-readable error message when malformed.
     * Kept separate from buildXrayConfig/buildSingBoxConfig so pure config builders remain permissive.
     */
    fun validateProfile(profile: ProxyProfile): String? {
        if (profile.rawUri.trimStart().startsWith("{")) {
            return runCatching {
                val root = parserJson.parseToJsonElement(profile.rawUri.trim()) as? JsonObject
                    ?: return "Raw JSON config root must be an object { ... }"
                val outs = root["outbounds"] as? JsonArray
                if (outs == null || outs.isEmpty()) "Raw JSON config has no outbounds" else null
            }.getOrElse { "Invalid raw JSON syntax: ${it.message ?: "parse error"}" }
        }
        if (profile.address.isBlank()) return "Server address is empty"
        if (profile.port !in 1..65535) return "Invalid server port (${profile.port})"
        if (profile.protocol != ProxyProtocol.WIREGUARD && (profile.realityPublicKey.isNotBlank() || profile.realityShortId.isNotBlank())) {
            val pbk = profile.realityPublicKey.trim()
            if (pbk.isNotBlank()) {
                val decoded = decodeBase64PureKotlin(pbk)
                    ?: return "Reality publicKey is not valid Base64"
                if (decoded.size != 32) {
                    return "Reality publicKey must decode to 32 bytes (got ${decoded.size})"
                }
            }
            val sid = profile.realityShortId.trim()
            if (sid.isNotBlank()) {
                if (sid.length > 16 || sid.length % 2 != 0 || !sid.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
                    return "Reality shortId must be even-length hex (max 16 chars)"
                }
            }
        }
        if (profile.protocol == ProxyProtocol.WIREGUARD) {
            val priv = profile.secret.trim()
            if (priv.isNotBlank()) {
                val decoded = decodeBase64PureKotlin(priv)
                    ?: return "WireGuard private key is not valid Base64"
                if (decoded.size != 32) {
                    return "WireGuard private key must decode to 32 bytes (got ${decoded.size})"
                }
            }
            val pub = profile.realityPublicKey.trim()
            if (pub.isNotBlank()) {
                val decoded = decodeBase64PureKotlin(pub)
                    ?: return "WireGuard public key is not valid Base64"
                if (decoded.size != 32) {
                    return "WireGuard public key must decode to 32 bytes (got ${decoded.size})"
                }
            }
        }
        return null
    }

    private fun decodeBase64PureKotlin(input: String): ByteArray? {
        val clean = input.trim().replace('-', '+').replace('_', '/')
        if (clean.isEmpty()) return null
        val padded = when (clean.length % 4) {
            0 -> clean
            2 -> "$clean=="
            3 -> "$clean="
            else -> return null
        }
        val out = ByteArray((padded.length / 4) * 3)
        var outIdx = 0
        var i = 0
        while (i < padded.length) {
            val c0 = base64CharValue(padded[i])
            val c1 = base64CharValue(padded[i + 1])
            val c2 = if (padded[i + 2] == '=') -2 else base64CharValue(padded[i + 2])
            val c3 = if (padded[i + 3] == '=') -2 else base64CharValue(padded[i + 3])
            if (c0 < 0 || c1 < 0 || c2 == -1 || c3 == -1) return null
            val b0 = (c0 shl 2) or (c1 ushr 4)
            out[outIdx++] = b0.toByte()
            if (c2 != -2) {
                val b1 = ((c1 and 0x0F) shl 4) or (c2 ushr 2)
                out[outIdx++] = b1.toByte()
                if (c3 != -2) {
                    val b2 = ((c2 and 0x03) shl 6) or c3
                    out[outIdx++] = b2.toByte()
                }
            }
            i += 4
        }
        return out.copyOf(outIdx)
    }

    private fun base64CharValue(ch: Char): Int = when (ch) {
        in 'A'..'Z' -> ch - 'A'
        in 'a'..'z' -> ch - 'a' + 26
        in '0'..'9' -> ch - '0' + 52
        '+' -> 62
        '/' -> 63
        else -> -1
    }

    fun buildXrayConfig(
        profile: ProxyProfile,
        appSettings: AppSettings,
        socksPort: Int = 10820,
        errorLogPath: String? = null,
        hasGeoAssets: Boolean = true,
        exposeLocalHttpProxy: Boolean = false,
    ): String {
        val rawTrim = profile.rawUri.trimStart()
        if (rawTrim.startsWith("{")) {
            buildFromFullXrayJson(rawTrim, appSettings, socksPort, errorLogPath, hasGeoAssets, exposeLocalHttpProxy)?.let { return it }
        }
        val useFragment = !profile.spoofLocalhost40443 && (profile.fragmentEnabled || appSettings.transportMode == TransportMode.FRAGMENT)
        val targetHost = if (profile.spoofLocalhost40443) "127.0.0.1" else profile.address
        val targetPort = if (profile.spoofLocalhost40443) 40443 else profile.port

        val outbound = buildXrayOutbound(profile, targetHost, targetPort, useFragment)
        val outbounds = mutableListOf(outbound)
        if (useFragment) {
            outbounds += buildJsonObject {
                put("tag", "fragment")
                put("protocol", "freedom")
                putJsonObject("settings") {
                    put("domainStrategy", "UseIP")
                    putJsonObject("fragment") {
                        put("packets", "tlshello")
                        put("length", "10-20")
                        put("interval", "5-15")
                    }
                }
            }
        }
        outbounds += buildJsonObject {
            put("tag", "direct")
            put("protocol", "freedom")
        }
        outbounds += buildJsonObject {
            put("tag", "block")
            put("protocol", "blackhole")
        }

        val rulesetRules = buildXrayRulesetRules(appSettings, hasGeoAssets)
        val root = buildJsonObject {
            putJsonObject("log") {
                put("loglevel", "warning")
                if (!errorLogPath.isNullOrBlank()) {
                    put("error", errorLogPath)
                }
            }
            put("dns", buildXrayDnsObject(appSettings, hasGeoAssets))
            putJsonArray("inbounds") {
                add(buildSocksInbound(appSettings, socksPort))
                if ((appSettings.allowLan || exposeLocalHttpProxy) && appSettings.httpProxyPort != socksPort) {
                    add(buildHttpInbound(appSettings))
                }
            }
            put("outbounds", JsonArray(outbounds))
            putJsonObject("routing") {
                put("domainStrategy", if (rulesContainGeoOrIp(rulesetRules)) "IPIfNonMatch" else "AsIs")
                if (rulesetRules.isNotEmpty()) {
                    put("rules", JsonArray(rulesetRules))
                }
            }
        }
        return root.toString()
    }

    private fun buildXrayOutbound(
        profile: ProxyProfile,
        targetHost: String,
        targetPort: Int,
        useFragment: Boolean,
    ): JsonObject = when (profile.protocol) {
        ProxyProtocol.VLESS -> buildJsonObject {
            put("tag", "proxy")
            put("protocol", "vless")
            putJsonObject("settings") {
                putJsonArray("vnext") {
                    add(
                        buildJsonObject {
                            put("address", targetHost)
                            put("port", targetPort)
                            putJsonArray("users") {
                                add(
                                    buildJsonObject {
                                        put("id", profile.secret)
                                        put("encryption", "none")
                                        val uriParams = extractRawUriQueryParams(profile.rawUri)
                                        val explicitFlow = uriParams["flow"]?.trim().orEmpty()
                                        val net = profile.transport.trim().lowercase()
                                        if (explicitFlow.isNotEmpty() && (net.isEmpty() || net == "tcp" || net == "raw")) {
                                            put("flow", explicitFlow)
                                        }
                                    },
                                )
                            }
                        },
                    )
                }
            }
            put("streamSettings", buildStreamSettings(profile, useFragment))
        }
        ProxyProtocol.VMESS -> buildJsonObject {
            put("tag", "proxy")
            put("protocol", "vmess")
            putJsonObject("settings") {
                putJsonArray("vnext") {
                    add(
                        buildJsonObject {
                            put("address", targetHost)
                            put("port", targetPort)
                            putJsonArray("users") {
                                add(
                                    buildJsonObject {
                                        put("id", profile.secret)
                                        val vmessScy = parseVmessJsonField(profile.rawUri, "scy")?.ifBlank { null }
                                            ?: extractRawUriQueryParams(profile.rawUri)["encryption"]?.trim()?.ifBlank { null }
                                            ?: "auto"
                                        put("security", vmessScy)
                                    },
                                )
                            }
                        },
                    )
                }
            }
            put("streamSettings", buildStreamSettings(profile, useFragment))
        }
        ProxyProtocol.TROJAN -> buildJsonObject {
            put("tag", "proxy")
            put("protocol", "trojan")
            putJsonObject("settings") {
                putJsonArray("servers") {
                    add(
                        buildJsonObject {
                            put("address", targetHost)
                            put("port", targetPort)
                            put("password", profile.secret)
                        },
                    )
                }
            }
            put("streamSettings", buildStreamSettings(profile, useFragment))
        }
        ProxyProtocol.SHADOWSOCKS -> {
            val hasColon = ':' in profile.secret
            val method = if (hasColon) profile.secret.substringBefore(':').ifBlank { "aes-256-gcm" } else "aes-256-gcm"
            val pwd = if (hasColon) profile.secret.substringAfter(':') else profile.secret
            buildJsonObject {
                put("tag", "proxy")
                put("protocol", "shadowsocks")
                putJsonObject("settings") {
                    putJsonArray("servers") {
                        add(
                            buildJsonObject {
                                put("address", targetHost)
                                put("port", targetPort)
                                put("method", method)
                                put("password", pwd)
                            },
                        )
                    }
                }
                if (useFragment) {
                    put("streamSettings", buildStreamSettings(profile, useFragment = true))
                }
            }
        }
        else -> buildJsonObject {
            put("tag", "proxy")
            put("protocol", "blackhole")
        }
    }

    private fun buildFromFullXrayJson(
        rawJson: String,
        appSettings: AppSettings,
        socksPort: Int,
        errorLogPath: String?,
        hasGeoAssets: Boolean,
        exposeLocalHttpProxy: Boolean = false,
    ): String? = runCatching {
        val parsed = parserJson.parseToJsonElement(rawJson).jsonObject
        val origOutbounds = (parsed["outbounds"] as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?.toMutableList()
            ?: mutableListOf()

        if (origOutbounds.none { it["tag"]?.jsonPrimitive?.content == "direct" }) {
            origOutbounds += buildJsonObject { put("tag", "direct"); put("protocol", "freedom") }
        }
        if (origOutbounds.none { it["tag"]?.jsonPrimitive?.content == "block" }) {
            origOutbounds += buildJsonObject { put("tag", "block"); put("protocol", "blackhole") }
        }

        val rulesetRules = buildXrayRulesetRules(appSettings, hasGeoAssets)
        val origRouting = parsed["routing"] as? JsonObject
        val origStrategy = (origRouting?.get("domainStrategy") as? JsonPrimitive)?.content ?: "IPIfNonMatch"
        val sanitizedOrigRules = (origRouting?.get("rules") as? JsonArray)
            ?.mapNotNull { el -> (el as? JsonObject)?.let { sanitizeRuleForGeo(it, hasGeoAssets) } }
            ?: emptyList()
        val combinedRules = rulesetRules + sanitizedOrigRules

        val rebuilt = buildJsonObject {
            for ((k, v) in parsed) {
                when (k) {
                    "remarks", "log", "inbounds", "outbounds", "routing" -> continue
                    else -> put(k, v)
                }
            }
            val origLog = parsed["log"] as? JsonObject
            val logLevel = (origLog?.get("loglevel") as? JsonPrimitive)?.content ?: "warning"
            putJsonObject("log") {
                put("loglevel", logLevel)
                if (!errorLogPath.isNullOrBlank()) {
                    put("error", errorLogPath)
                }
            }
            putJsonArray("inbounds") {
                add(buildSocksInbound(appSettings, socksPort))
                if ((appSettings.allowLan || exposeLocalHttpProxy) && appSettings.httpProxyPort != socksPort) {
                    add(buildHttpInbound(appSettings))
                }
            }
            put("outbounds", JsonArray(origOutbounds))
            putJsonObject("routing") {
                put("domainStrategy", origStrategy)
                put("rules", JsonArray(combinedRules))
            }
        }
        rebuilt.toString()
    }.getOrNull()

    private fun buildHttpInbound(appSettings: AppSettings): JsonObject = buildJsonObject {
        put("tag", "http-in")
        put("listen", if (appSettings.allowLan) "0.0.0.0" else "127.0.0.1")
        put("port", appSettings.httpProxyPort)
        put("protocol", "http")
        putJsonObject("settings") {
            put("allowTransparent", false)
        }
        putJsonObject("sniffing") {
            put("enabled", true)
            putJsonArray("destOverride") {
                add(JsonPrimitive("http"))
                add(JsonPrimitive("tls"))
                add(JsonPrimitive("quic"))
            }
            put("routeOnly", true)
        }
    }

    private fun buildSocksInbound(appSettings: AppSettings, socksPort: Int): JsonObject = buildJsonObject {
        put("tag", "socks-in")
        put("listen", if (appSettings.allowLan) "0.0.0.0" else "127.0.0.1")
        put("port", socksPort)
        put("protocol", "socks")
        putJsonObject("settings") {
            put("auth", "noauth")
            put("udp", true)
        }
        putJsonObject("sniffing") {
            put("enabled", true)
            putJsonArray("destOverride") {
                add(JsonPrimitive("http"))
                add(JsonPrimitive("tls"))
                add(JsonPrimitive("quic"))
            }
            put("routeOnly", true)
        }
    }

    private fun buildXrayDnsObject(appSettings: AppSettings, hasGeoAssets: Boolean): JsonObject = buildJsonObject {
        val primaryDns = appSettings.effectiveDnsFor(ir.pnifox.core.model.ActiveSectionEngine.SERVER)
        putJsonArray("servers") {
            add(JsonPrimitive(primaryDns))
            val anti = appSettings.antiSanctionDns.trim()
            if (anti.isNotBlank() && !anti.equals(primaryDns.trim(), ignoreCase = true) && !primaryDns.startsWith("https://", ignoreCase = true)) {
                add(JsonPrimitive(anti))
            }
        }
        if (appSettings.blockAdsEnabled || appSettings.customBlockRules.isNotBlank()) {
            val hostsMap = buildXrayAdHostsMap(appSettings, hasGeoAssets)
            if (hostsMap.isNotEmpty()) {
                putJsonObject("hosts") {
                    hostsMap.forEach { (k, v) -> put(k, v) }
                }
            }
        }
    }

    private fun buildXrayAdHostsMap(appSettings: AppSettings, hasGeoAssets: Boolean): Map<String, String> {
        val hosts = linkedMapOf<String, String>()
        if (appSettings.blockAdsEnabled) {
            if (hasGeoAssets) {
                hosts["geosite:category-ads-all"] = "0.0.0.0"
            } else {
                PnifoxRulesetsCatalog.adBlockDomains.forEach { hosts["domain:$it"] = "0.0.0.0" }
            }
        }
        PnifoxRulesetsCatalog.parseCustomRules(appSettings.customBlockRules).forEach { entry ->
            when (entry.kind) {
                ParsedRuleKind.DOMAIN_EXACT -> hosts["full:${entry.value}"] = "0.0.0.0"
                ParsedRuleKind.DOMAIN_SUFFIX -> hosts["domain:${entry.value}"] = "0.0.0.0"
                else -> Unit
            }
        }
        return hosts
    }

    private fun buildXrayRulesetRules(appSettings: AppSettings, hasGeoAssets: Boolean): List<JsonObject> {
        val rules = mutableListOf<JsonObject>()

        // 1. Block Ads & custom block rules first
        val customBlock = PnifoxRulesetsCatalog.parseCustomRules(appSettings.customBlockRules)
        val blockDomains = mutableListOf<String>()
        val blockIps = mutableListOf<String>()
        if (appSettings.blockAdsEnabled) {
            if (hasGeoAssets) {
                blockDomains += "geosite:category-ads-all"
            } else {
                PnifoxRulesetsCatalog.adBlockDomains.forEach { blockDomains += "domain:$it" }
            }
        }
        customBlock.forEach { entry ->
            when (entry.kind) {
                ParsedRuleKind.IP_OR_CIDR -> blockIps += entry.value
                ParsedRuleKind.DOMAIN_EXACT -> blockDomains += "full:${entry.value}"
                ParsedRuleKind.DOMAIN_KEYWORD -> blockDomains += "keyword:${entry.value}"
                ParsedRuleKind.DOMAIN_REGEX -> blockDomains += "regexp:${entry.value}"
                ParsedRuleKind.DOMAIN_SUFFIX -> blockDomains += "domain:${entry.value}"
            }
        }
        if (blockDomains.isNotEmpty()) {
            rules += buildJsonObject {
                put("type", "field")
                putJsonArray("domain") { blockDomains.distinct().forEach { add(JsonPrimitive(it)) } }
                put("outboundTag", "block")
            }
        }
        if (blockIps.isNotEmpty()) {
            rules += buildJsonObject {
                put("type", "field")
                putJsonArray("ip") { blockIps.distinct().forEach { add(JsonPrimitive(it)) } }
                put("outboundTag", "block")
            }
        }

        // 2. Bypass private LAN
        if (appSettings.bypassPrivateLanEnabled) {
            rules += buildJsonObject {
                put("type", "field")
                putJsonArray("ip") {
                    if (hasGeoAssets) add(JsonPrimitive("geoip:private"))
                    else PnifoxRulesetsCatalog.privateCidrs.forEach { add(JsonPrimitive(it)) }
                }
                put("outboundTag", "direct")
            }
        }

        // 3. Whitelist Iran domestic sites & custom direct rules
        val customDirect = PnifoxRulesetsCatalog.parseCustomRules(appSettings.customDirectRules)
        val directDomains = mutableListOf<String>()
        val directIps = mutableListOf<String>()
        if (appSettings.bypassIranEnabled) {
            if (hasGeoAssets) {
                directDomains += "geosite:category-ir"
                directIps += "geoip:ir"
            }
            directDomains += "regexp:.*\\.ir$"
            PnifoxRulesetsCatalog.iranPopularNonIrDomains.forEach { directDomains += "domain:$it" }
        }
        customDirect.forEach { entry ->
            when (entry.kind) {
                ParsedRuleKind.IP_OR_CIDR -> directIps += entry.value
                ParsedRuleKind.DOMAIN_EXACT -> directDomains += "full:${entry.value}"
                ParsedRuleKind.DOMAIN_KEYWORD -> directDomains += "keyword:${entry.value}"
                ParsedRuleKind.DOMAIN_REGEX -> directDomains += "regexp:${entry.value}"
                ParsedRuleKind.DOMAIN_SUFFIX -> directDomains += "domain:${entry.value}"
            }
        }
        if (directDomains.isNotEmpty()) {
            rules += buildJsonObject {
                put("type", "field")
                putJsonArray("domain") { directDomains.distinct().forEach { add(JsonPrimitive(it)) } }
                put("outboundTag", "direct")
            }
        }
        if (directIps.isNotEmpty()) {
            rules += buildJsonObject {
                put("type", "field")
                putJsonArray("ip") { directIps.distinct().forEach { add(JsonPrimitive(it)) } }
                put("outboundTag", "direct")
            }
        }

        return rules
    }

    private fun sanitizeRuleForGeo(rule: JsonObject, hasGeoAssets: Boolean): JsonObject? {
        if (hasGeoAssets) return rule
        val ipArr = (rule["ip"] as? JsonArray)?.mapNotNull { it as? JsonPrimitive }
        val domArr = (rule["domain"] as? JsonArray)?.mapNotNull { it as? JsonPrimitive }

        val cleanIps = ipArr?.flatMap { prim ->
            val txt = prim.content
            when {
                txt.equals("geoip:private", ignoreCase = true) -> PnifoxRulesetsCatalog.privateCidrs
                txt.startsWith("geoip:", ignoreCase = true) -> emptyList()
                else -> listOf(txt)
            }
        }
        val cleanDomains = domArr?.flatMap { prim ->
            val txt = prim.content
            when {
                txt.equals("geosite:category-ir", ignoreCase = true) || txt.equals("geosite:ir", ignoreCase = true) ->
                    listOf("regexp:.*\\.ir$") + PnifoxRulesetsCatalog.iranPopularNonIrDomains.map { "domain:$it" }
                txt.startsWith("geosite:", ignoreCase = true) -> emptyList()
                else -> listOf(txt)
            }
        }
        if ((ipArr != null && cleanIps.isNullOrEmpty()) || (domArr != null && cleanDomains.isNullOrEmpty())) {
            return null
        }

        return buildJsonObject {
            for ((k, v) in rule) {
                when (k) {
                    "ip" -> if (!cleanIps.isNullOrEmpty()) {
                        putJsonArray("ip") { cleanIps.forEach { add(JsonPrimitive(it)) } }
                    }
                    "domain" -> if (!cleanDomains.isNullOrEmpty()) {
                        putJsonArray("domain") { cleanDomains.forEach { add(JsonPrimitive(it)) } }
                    }
                    else -> put(k, v)
                }
            }
        }
    }

    private fun rulesContainGeoOrIp(rules: List<JsonObject>): Boolean =
        rules.any { it.containsKey("ip") }

    private fun parseVmessJsonField(rawUri: String, key: String): String? {
        if (!rawUri.startsWith("vmess://", ignoreCase = true)) return null
        return runCatching {
            val b64 = rawUri.substringAfter("vmess://").substringBefore('#').trim()
            val decodedBytes = decodeBase64PureKotlin(b64) ?: return null
            val obj = parserJson.parseToJsonElement(decodedBytes.toString(Charsets.UTF_8)).jsonObject
            obj[key]?.jsonPrimitive?.content?.trim()
        }.getOrNull()
    }

    private fun parseVmessTlsField(rawUri: String): String? =
        parseVmessJsonField(rawUri, "tls")?.lowercase()

    private fun isExplicitPlaintext(profile: ProxyProfile): Boolean {
        if (profile.protocol == ProxyProtocol.VMESS) {
            val vmessTls = parseVmessTlsField(profile.rawUri)
            if (vmessTls != null) {
                return vmessTls.isEmpty() || vmessTls == "none" || vmessTls == "false"
            }
        }
        val raw = profile.rawUri.lowercase()
        if (raw.contains("security=none") || raw.contains("security=raw")) return true
        val plainPorts = setOf(80, 8080, 8880, 2052, 2082, 2086, 2095)
        if (profile.port in plainPorts && !raw.contains("security=tls") && !raw.contains("security=reality")) {
            return true
        }
        return false
    }

    private fun isExplicitTls(profile: ProxyProfile): Boolean {
        if (profile.protocol == ProxyProtocol.VMESS) {
            val vmessTls = parseVmessTlsField(profile.rawUri)
            if (vmessTls != null) {
                return vmessTls == "tls" || vmessTls == "true"
            }
        }
        val raw = profile.rawUri.lowercase()
        if (isExplicitPlaintext(profile)) return false
        if (raw.contains("security=tls")) return true
        val tlsPorts = setOf(443, 2053, 2083, 2087, 2096, 8443)
        return profile.port in tlsPorts || profile.sni.isNotBlank()
    }

    private fun buildStreamSettings(profile: ProxyProfile, useFragment: Boolean): JsonObject = buildJsonObject {
        val rawNet = profile.transport.lowercase().ifBlank { "tcp" }
        val net = if (rawNet == "splithttp") "xhttp" else rawNet
        val uriParams = extractRawUriQueryParams(profile.rawUri)
        val explicitHost = uriParams["host"]?.trim()?.ifBlank { null }
            ?: parseVmessJsonField(profile.rawUri, "host")?.ifBlank { null }
            ?: profile.sni.ifBlank { null }
        val uriAllowInsecure = isQueryFlagTrue(uriParams, "insecure", "allowinsecure", "allow_insecure")
        put("network", net)
        if (profile.realityPublicKey.isNotBlank()) {
            put("security", "reality")
            putJsonObject("realitySettings") {
                put("serverName", profile.sni.ifBlank { profile.address })
                put("fingerprint", profile.tlsFingerprint.ifBlank { "chrome" })
                put("publicKey", profile.realityPublicKey)
                put("shortId", profile.realityShortId)
            }
        } else if (isExplicitTls(profile)) {
            put("security", "tls")
            putJsonObject("tlsSettings") {
                val spoofRewritesSni = profile.spoofLocalhost40443 &&
                    profile.spoofFakeSni.isNotBlank() &&
                    !profile.spoofFakeSni.equals(profile.sni, ignoreCase = true)
                put("serverName", profile.sni.ifBlank { profile.address })
                put("fingerprint", profile.tlsFingerprint.ifBlank { "chrome" })
                put("allowInsecure", spoofRewritesSni || uriAllowInsecure)
                if (net == "ws") {
                    putJsonArray("alpn") { add(JsonPrimitive("http/1.1")) }
                }
            }
        }
        when (net) {
            "ws" -> putJsonObject("wsSettings") {
                put("path", profile.pathOrServiceName.ifBlank { "/" })
                if (!explicitHost.isNullOrBlank()) {
                    put("host", explicitHost)
                }
            }
            "grpc" -> putJsonObject("grpcSettings") {
                put("serviceName", profile.pathOrServiceName)
            }
            "xhttp" -> putJsonObject("xhttpSettings") {
                put("path", profile.pathOrServiceName.ifBlank { "/" })
                if (!explicitHost.isNullOrBlank()) put("host", explicitHost)
                put("mode", "auto")
            }
        }
        if (useFragment) {
            putJsonObject("sockopt") {
                put("dialerProxy", "fragment")
            }
        }
    }

    fun buildDnsChangerXrayConfig(
        dnsSettings: DnsTunnelSettings,
        appSettings: AppSettings,
        socksPort: Int = 10820,
        errorLogPath: String? = null,
        hasGeoAssets: Boolean = true,
        exposeLocalHttpProxy: Boolean = false,
    ): String {
        fun extractHostOnly(input: String): String {
            val s = input.trim()
            if (s.startsWith("[")) {
                return s.substringAfter("[").substringBefore("]")
            }
            val firstColon = s.indexOf(':')
            val lastColon = s.lastIndexOf(':')
            return if (firstColon != -1 && firstColon == lastColon) s.substring(0, firstColon) else s
        }
        fun formatHostForUrl(host: String): String =
            if (host.contains(':') && !host.startsWith("[")) "[$host]" else host
        fun formatDnsServer(rawInput: String): String {
            val r = rawInput.trim()
            val hostOnly = extractHostOnly(r)
            val urlHost = formatHostForUrl(hostOnly)
            return when {
                r.startsWith("http://", ignoreCase = true) ||
                    r.startsWith("https://", ignoreCase = true) ||
                    r.startsWith("quic://", ignoreCase = true) ||
                    r.startsWith("tls://", ignoreCase = true) -> r
                dnsSettings.mode == DnsTunnelMode.DOH -> {
                    val hostPort = if (r.contains(':') && !r.startsWith("[") && r.indexOf(':') != r.lastIndexOf(':')) "[$r]" else r
                    "https://$hostPort/dns-query"
                }
                dnsSettings.mode == DnsTunnelMode.DOT -> "tls://$urlHost"
                dnsSettings.mode == DnsTunnelMode.PDOQ -> "quic://$urlHost"
                else -> hostOnly
            }
        }
        val raw = dnsSettings.resolverAddress.trim().ifBlank { "1.1.1.1" }
        val formattedServer = formatDnsServer(raw)
        val rawSecondary = dnsSettings.secondaryResolverAddress.trim()
        val formattedSecondary = if (rawSecondary.isNotBlank()) formatDnsServer(rawSecondary) else null

        val adHosts = if (appSettings.blockAdsEnabled || appSettings.customBlockRules.isNotBlank()) {
            buildXrayAdHostsMap(appSettings, hasGeoAssets)
        } else {
            emptyMap()
        }

        val root = buildJsonObject {
            putJsonObject("log") {
                put("loglevel", "warning")
                if (!errorLogPath.isNullOrBlank()) {
                    put("error", errorLogPath)
                }
            }
            putJsonObject("dns") {
                putJsonArray("servers") {
                    add(JsonPrimitive(formattedServer))
                    if (!formattedSecondary.isNullOrBlank() && formattedSecondary != formattedServer) {
                        add(JsonPrimitive(formattedSecondary))
                    }
                }
                if (adHosts.isNotEmpty()) {
                    putJsonObject("hosts") {
                        adHosts.forEach { (k, v) -> put(k, v) }
                    }
                }
            }
            putJsonArray("inbounds") {
                add(buildSocksInbound(appSettings, socksPort))
                if ((appSettings.allowLan || exposeLocalHttpProxy) && appSettings.httpProxyPort != socksPort) {
                    add(buildHttpInbound(appSettings))
                }
            }
            putJsonArray("outbounds") {
                // Keep direct first as default outbound so non-53 fallback traffic is never blackholed
                add(buildJsonObject { put("tag", "direct"); put("protocol", "freedom") })
                add(buildJsonObject { put("tag", "dns-out"); put("protocol", "dns") })
                add(buildJsonObject { put("tag", "block"); put("protocol", "blackhole") })
            }
            val dnsRulesetRules = buildXrayRulesetRules(appSettings, hasGeoAssets)
            putJsonObject("routing") {
                put("domainStrategy", if (rulesContainGeoOrIp(dnsRulesetRules)) "IPIfNonMatch" else "AsIs")
                putJsonArray("rules") {
                    add(
                        buildJsonObject {
                            put("type", "field")
                            put("port", "53")
                            put("outboundTag", "dns-out")
                        },
                    )
                    dnsRulesetRules.forEach { add(it) }
                }
            }
        }
        return root.toString()
    }

    /**
     * Builds an Xray config that chains a VLESS profile through local DNSTT port [innerDnsttPort].
     */
    fun buildDnsttVlessXrayConfig(
        profile: ProxyProfile,
        innerDnsttPort: Int,
        appSettings: AppSettings,
        socksPort: Int = 10820,
        errorLogPath: String? = null,
        hasGeoAssets: Boolean = true,
        exposeLocalHttpProxy: Boolean = false,
    ): String {
        val hasReality = profile.realityPublicKey.isNotBlank()
        val originalUsesTls = !hasReality && isExplicitTls(profile)
        val routedProfile = profile.copy(
            address = "127.0.0.1",
            port = innerDnsttPort,
            sni = if (hasReality || originalUsesTls) profile.sni.ifBlank { profile.address } else profile.sni,
            spoofLocalhost40443 = false,
            rawUri = when {
                hasReality -> ""
                originalUsesTls -> "security=tls"
                else -> "security=none"
            },
        )
        return buildXrayConfig(
            profile = routedProfile,
            appSettings = appSettings,
            socksPort = socksPort,
            errorLogPath = errorLogPath,
            hasGeoAssets = hasGeoAssets,
            exposeLocalHttpProxy = exposeLocalHttpProxy,
        )
    }

    /**
     * Builds a sing-box config (v1.11+/v1.14+ schema) for DNSTT -> SSH tunneling
     * (commonly used with SlowDNS / DNSTT SSH servers).
     */
    fun buildSingBoxDnsttSshConfig(
        dnsSettings: DnsTunnelSettings,
        appSettings: AppSettings,
        innerDnsttPort: Int = 10823,
        socksPort: Int = 10820,
        exposeLocalHttpProxy: Boolean = false,
    ): String {
        val outbound = buildJsonObject {
            put("type", "ssh")
            put("tag", "proxy")
            put("server", "127.0.0.1")
            put("server_port", innerDnsttPort)
            put("user", dnsSettings.sshUsername.trim())
            if (dnsSettings.sshPassword.isNotEmpty()) {
                put("password", dnsSettings.sshPassword)
            }
        }
        return assembleSingBoxJson(outbound, appSettings, socksPort, exposeLocalHttpProxy, remoteDnsType = "tcp")
    }

    private fun extractRawUriQueryParams(rawUri: String): Map<String, String> {
        val withoutFragment = rawUri.substringBefore('#')
        val qIdx = withoutFragment.indexOf('?')
        if (qIdx < 0 || qIdx + 1 >= withoutFragment.length) return emptyMap()
        return withoutFragment.substring(qIdx + 1)
            .split('&')
            .mapNotNull { part ->
                val eq = part.indexOf('=')
                if (eq <= 0) return@mapNotNull null
                val k = part.substring(0, eq).trim().lowercase()
                val rawV = part.substring(eq + 1).trim()
                val v = runCatching { java.net.URLDecoder.decode(rawV, "UTF-8") }.getOrDefault(rawV)
                k to v
            }
            .toMap()
    }

    private fun isQueryFlagTrue(params: Map<String, String>, vararg keys: String): Boolean {
        for (k in keys) {
            val v = params[k]?.trim()?.lowercase() ?: continue
            if (v == "1" || v == "true" || v == "yes") return true
        }
        return false
    }

    fun buildSingBoxConfig(
        profile: ProxyProfile,
        appSettings: AppSettings,
        socksPort: Int = 10820,
        exposeLocalHttpProxy: Boolean = false,
    ): String {
        val uriParams = extractRawUriQueryParams(profile.rawUri)
        val allowInsecure = isQueryFlagTrue(uriParams, "insecure", "allowinsecure", "allow_insecure")
        val outbound = when (profile.protocol) {
            ProxyProtocol.HYSTERIA2 -> buildJsonObject {
                put("type", "hysteria2")
                put("tag", "proxy")
                put("server", profile.address)
                put("server_port", profile.port)
                put("password", profile.secret)
                val obfsType = uriParams["obfs"]?.trim().orEmpty()
                val obfsPass = uriParams["obfs-password"]?.trim().orEmpty()
                if (obfsType.isNotBlank() && !obfsType.equals("none", ignoreCase = true) && obfsPass.isNotBlank()) {
                    putJsonObject("obfs") {
                        put("type", obfsType)
                        put("password", obfsPass)
                    }
                }
                putJsonObject("tls") {
                    put("enabled", true)
                    put("server_name", profile.sni.ifBlank { profile.address })
                    if (allowInsecure) put("insecure", true)
                }
            }
            ProxyProtocol.TUIC -> {
                val uuid = profile.secret.substringBefore(':').trim()
                val pwd = profile.secret.substringAfter(':', "").trim()
                buildJsonObject {
                    put("type", "tuic")
                    put("tag", "proxy")
                    put("server", profile.address)
                    put("server_port", profile.port)
                    put("uuid", uuid)
                    if (pwd.isNotEmpty()) put("password", pwd)
                    put("congestion_control", uriParams["congestion_control"]?.ifBlank { null } ?: "bbr")
                    putJsonObject("tls") {
                        put("enabled", true)
                        put("server_name", profile.sni.ifBlank { profile.address })
                        putJsonArray("alpn") { add(JsonPrimitive("h3")) }
                        if (allowInsecure) put("insecure", true)
                    }
                }
            }
            ProxyProtocol.ANYTLS -> buildJsonObject {
                put("type", "anytls")
                put("tag", "proxy")
                put("server", profile.address)
                put("server_port", profile.port)
                put("password", profile.secret)
                putJsonObject("tls") {
                    put("enabled", true)
                    put("server_name", profile.sni.ifBlank { profile.address })
                    if (allowInsecure) put("insecure", true)
                }
            }
            ProxyProtocol.SHADOWSOCKS -> {
                val hasColon = ':' in profile.secret
                val method = if (hasColon) profile.secret.substringBefore(':').ifBlank { "2022-blake3-aes-128-gcm" } else "2022-blake3-aes-128-gcm"
                val pwd = if (hasColon) profile.secret.substringAfter(':') else profile.secret
                buildJsonObject {
                    put("type", "shadowsocks")
                    put("tag", "proxy")
                    put("server", profile.address)
                    put("server_port", profile.port)
                    put("method", method)
                    put("password", pwd)
                }
            }
            ProxyProtocol.WIREGUARD -> buildJsonObject {
                put("type", "wireguard")
                put("tag", "proxy")
                put("system", false)
                val wgAddrs = uriParams["address"]
                    ?.split(',')
                    ?.map { it.trim() }
                    ?.filter { it.isNotBlank() }
                    ?.map { addr -> if (addr.contains('/')) addr else if (addr.contains(':')) "$addr/128" else "$addr/32" }
                    ?.ifEmpty { null }
                    ?: listOf("172.16.0.2/32")
                putJsonArray("address") { wgAddrs.forEach { add(JsonPrimitive(it)) } }
                val wgMtu = uriParams["mtu"]?.toIntOrNull()?.takeIf { it in 1280..1500 }
                if (wgMtu != null) put("mtu", wgMtu)
                put("private_key", profile.secret)
                putJsonArray("peers") {
                    add(
                        buildJsonObject {
                            put("address", profile.address)
                            put("port", profile.port)
                            put("public_key", profile.realityPublicKey)
                            putJsonArray("allowed_ips") {
                                add(JsonPrimitive("0.0.0.0/0"))
                                add(JsonPrimitive("::/0"))
                            }
                        },
                    )
                }
            }
            else -> buildJsonObject {
                put("type", "block")
                put("tag", "proxy")
            }
        }
        return assembleSingBoxJson(
            outbound = outbound,
            appSettings = appSettings,
            socksPort = socksPort,
            exposeLocalHttpProxy = exposeLocalHttpProxy,
            isEndpoint = profile.protocol == ProxyProtocol.WIREGUARD,
        )
    }

    private fun assembleSingBoxJson(
        outbound: JsonObject,
        appSettings: AppSettings,
        socksPort: Int,
        exposeLocalHttpProxy: Boolean = false,
        isEndpoint: Boolean = false,
        remoteDnsType: String = "udp",
    ): String {
        val rules = buildSingBoxRouteRules(appSettings)
        val root = buildJsonObject {
            putJsonObject("log") { put("level", "info") }
            putJsonArray("inbounds") {
                add(
                    buildJsonObject {
                        put("type", "socks")
                        put("tag", "socks-in")
                        put("listen", if (appSettings.allowLan) "0.0.0.0" else "127.0.0.1")
                        put("listen_port", socksPort)
                    },
                )
                if (appSettings.allowLan || exposeLocalHttpProxy) {
                    add(
                        buildJsonObject {
                            put("type", "http")
                            put("tag", "http-in")
                            put("listen", if (appSettings.allowLan) "0.0.0.0" else "127.0.0.1")
                            put("listen_port", appSettings.httpProxyPort)
                        },
                    )
                }
            }
            if (isEndpoint) {
                putJsonArray("endpoints") {
                    add(outbound)
                }
            }
            val serverDnsIp = appSettings.effectiveDnsIpFor(ir.pnifox.core.model.ActiveSectionEngine.SERVER)
                .ifBlank { "1.1.1.1" }
            val antiDnsRaw = appSettings.antiSanctionDns.trim()
            val directDnsIp = if (antiDnsRaw.matches(Regex("^(\\d{1,3}\\.){3}\\d{1,3}$")) && antiDnsRaw.split('.').all { (it.toIntOrNull() ?: 999) in 0..255 }) {
                antiDnsRaw
            } else {
                "1.1.1.1"
            }
            putJsonObject("dns") {
                putJsonArray("servers") {
                    add(
                        buildJsonObject {
                            put("type", remoteDnsType)
                            put("tag", "dns-remote")
                            put("server", serverDnsIp)
                            put("detour", "proxy")
                        },
                    )
                    add(
                        buildJsonObject {
                            put("type", "udp")
                            put("tag", "dns-direct")
                            put("server", directDnsIp)
                        },
                    )
                }
                put("final", "dns-remote")
            }
            putJsonArray("outbounds") {
                if (!isEndpoint) {
                    add(outbound)
                }
                add(buildJsonObject { put("type", "direct"); put("tag", "direct") })
            }
            putJsonObject("route") {
                if (rules.isNotEmpty()) {
                    put("rules", JsonArray(rules))
                }
                put("default_domain_resolver", "dns-direct")
                put("final", "proxy")
            }
        }
        return root.toString()
    }

    private fun buildSingBoxRouteRules(appSettings: AppSettings): List<JsonObject> {
        val rules = mutableListOf<JsonObject>()
        fun appendRules(
            exact: List<String>,
            suffixes: List<String>,
            keywords: List<String>,
            regexes: List<String>,
            cidrs: List<String>,
            action: String,
            outbound: String? = null,
        ) {
            fun addRule(field: String, values: List<String>) {
                val clean = values.distinct()
                if (clean.isEmpty()) return
                rules += buildJsonObject {
                    putJsonArray(field) { clean.forEach { add(JsonPrimitive(it)) } }
                    put("action", action)
                    if (outbound != null) put("outbound", outbound)
                }
            }
            // Separate rule objects per match field so sing-box evaluates them as OR (not AND).
            addRule("domain", exact)
            addRule("domain_suffix", suffixes)
            addRule("domain_keyword", keywords)
            addRule("domain_regex", regexes)
            addRule("ip_cidr", cidrs)
        }
        if (appSettings.blockAdsEnabled || appSettings.customBlockRules.isNotBlank()) {
            val custom = PnifoxRulesetsCatalog.parseCustomRules(appSettings.customBlockRules)
            val suffixes = mutableListOf<String>()
            val exact = mutableListOf<String>()
            val keywords = mutableListOf<String>()
            val regexes = mutableListOf<String>()
            val cidrs = mutableListOf<String>()
            if (appSettings.blockAdsEnabled) {
                suffixes += PnifoxRulesetsCatalog.adBlockDomains
                keywords += PnifoxRulesetsCatalog.adBlockKeywords
            }
            custom.forEach { entry ->
                when (entry.kind) {
                    ParsedRuleKind.DOMAIN_SUFFIX -> suffixes += entry.value
                    ParsedRuleKind.DOMAIN_EXACT -> exact += entry.value
                    ParsedRuleKind.DOMAIN_KEYWORD -> keywords += entry.value
                    ParsedRuleKind.DOMAIN_REGEX -> regexes += entry.value
                    ParsedRuleKind.IP_OR_CIDR -> cidrs += if (entry.value.contains('/')) entry.value else if (entry.value.contains(':')) "${entry.value}/128" else "${entry.value}/32"
                }
            }
            appendRules(exact, suffixes, keywords, regexes, cidrs, action = "reject")
        }
        if (appSettings.bypassPrivateLanEnabled) {
            rules += buildJsonObject {
                put("ip_is_private", true)
                put("action", "route")
                put("outbound", "direct")
            }
        }
        if (appSettings.bypassIranEnabled || appSettings.customDirectRules.isNotBlank()) {
            val custom = PnifoxRulesetsCatalog.parseCustomRules(appSettings.customDirectRules)
            val suffixes = mutableListOf<String>()
            val exact = mutableListOf<String>()
            val keywords = mutableListOf<String>()
            val regexes = mutableListOf<String>()
            val cidrs = mutableListOf<String>()
            if (appSettings.bypassIranEnabled) {
                suffixes += ".ir"
                suffixes += PnifoxRulesetsCatalog.iranPopularNonIrDomains
            }
            custom.forEach { entry ->
                when (entry.kind) {
                    ParsedRuleKind.DOMAIN_SUFFIX -> suffixes += entry.value
                    ParsedRuleKind.DOMAIN_EXACT -> exact += entry.value
                    ParsedRuleKind.DOMAIN_KEYWORD -> keywords += entry.value
                    ParsedRuleKind.DOMAIN_REGEX -> regexes += entry.value
                    ParsedRuleKind.IP_OR_CIDR -> cidrs += if (entry.value.contains('/')) entry.value else if (entry.value.contains(':')) "${entry.value}/128" else "${entry.value}/32"
                }
            }
            appendRules(exact, suffixes, keywords, regexes, cidrs, action = "route", outbound = "direct")
        }
        return rules
    }
}
