package ir.pnifox.core.network

import ir.pnifox.core.model.ProxyProfile
import ir.pnifox.core.model.AetherNoizeProfile
import ir.pnifox.core.model.AetherProtocol
import ir.pnifox.core.model.AetherScanMode
import ir.pnifox.core.model.AetherSettings
import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.model.ExitDialMode
import ir.pnifox.core.model.ExitNode
import ir.pnifox.core.model.IpVersionMode
import ir.pnifox.core.model.MasqueTransport
import ir.pnifox.core.model.OneTapPreset
import ir.pnifox.core.model.ProxyProtocol
import ir.pnifox.core.model.PsiphonChainMode
import ir.pnifox.core.model.TlsFingerprint
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.net.URLEncoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.net.URLDecoder
import java.util.UUID
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Parses real proxy URIs (`vless://`, `vmess://`, `trojan://`, `ss://`, `hy2://`, `wg://`),
 * Base64 / `sub://` subscription payloads, Clash/Mihomo YAML (`proxies:`), Sing-box JSON,
 * and full Xray/MASQUE JSON config objects into [ProxyProfile].
 */
object ShareLinkParser {

    private val json = Json { ignoreUnknownKeys = true }
    private val proxySchemes = listOf(
        "vless://",
        "vmess://",
        "trojan://",
        "ss://",
        "hy2://",
        "hysteria2://",
        "tuic://",
        "anytls://",
        "wg://",
        "wireguard://",
        "aether://",
    )

    fun parseBatch(rawInput: String, groupId: String = "manual"): List<ProxyProfile> =
        parseBatchInternal(rawInput, groupId, depth = 0)
            .distinctBy { "${it.protocol}:${it.address}:${it.port}:${it.secret}:${it.name}" }

    private fun parseBatchInternal(rawInput: String, groupId: String, depth: Int): List<ProxyProfile> {
        if (depth > 3) return emptyList()
        val trimmed = stripBomAndNoise(rawInput)
        if (trimmed.isEmpty()) return emptyList()

        // 0. sub:// Base64 or plain URL wrapper
        if (trimmed.startsWith("sub://", ignoreCase = true)) {
            val payload = trimmed.substringAfter("sub://").substringBefore('#').trim()
            val inner = if (payload.startsWith("http://", ignoreCase = true) || payload.startsWith("https://", ignoreCase = true)) {
                payload
            } else {
                decodeBase64Safe(payload)
            }
            if (!inner.isNullOrBlank() && !inner.startsWith("http://", ignoreCase = true) && !inner.startsWith("https://", ignoreCase = true)) {
                val subParsed = parseBatchInternal(inner, groupId, depth + 1)
                if (subParsed.isNotEmpty()) return subParsed
            }
        }

        // 1. Direct full Xray / Sing-box JSON object or JSON array of configs
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            val fromJson = parseJsonBatch(trimmed, groupId)
            if (fromJson.isNotEmpty()) return fromJson
        }

        // 2. Clash / Mihomo YAML subscription (`proxies:`)
        if (looksLikeClashYaml(trimmed)) {
            val fromYaml = parseClashYaml(trimmed, groupId)
            if (fromYaml.isNotEmpty()) return fromYaml
        }

        // 3. Direct URI lines / inline JSON objects (note: ignore comment lines when checking!)
        val directResults = mutableListOf<ProxyProfile>()
        val nonCommentLines = trimmed.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("#") && !it.startsWith("//") }
            .toList()

        for (line in nonCommentLines) {
            when {
                hasProxyScheme(line) -> parseSingle(line, groupId)?.let(directResults::add)
                line.startsWith("{") -> directResults += parseJsonBatch(line, groupId)
            }
        }
        if (directResults.isNotEmpty()) return directResults

        // 4. Base64-encoded subscription payload (handles header comments like `#profile-title`
        //    even if a comment line contained `https://...`, and supports multi-line or double base64)
        val candidateB64 = nonCommentLines
            .filterNot { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
            .joinToString("")
        val decoded = decodeBase64Safe(candidateB64)
        if (!decoded.isNullOrBlank() && decoded != trimmed) {
            val nested = parseBatchInternal(decoded, groupId, depth + 1)
            if (nested.isNotEmpty()) return nested
        }

        // 5. Fallback: scan individual Base64 lines
        val b64LineResults = mutableListOf<ProxyProfile>()
        for (line in nonCommentLines) {
            if (line.length >= 24 && !line.contains("://")) {
                val decLine = decodeBase64Safe(line)
                if (!decLine.isNullOrBlank()) {
                    b64LineResults += parseBatchInternal(decLine, groupId, depth + 1)
                }
            }
        }
        return b64LineResults
    }

    private fun stripBomAndNoise(input: String): String {
        var s = input.replace("\uFEFF", "").trim()
        if (s.startsWith("```") && s.endsWith("```") && s.length > 6) {
            s = s.substringAfter('\n').substringBeforeLast("```").trim()
        }
        return s
    }

    private fun hasProxyScheme(line: String): Boolean {
        val low = line.lowercase()
        return proxySchemes.any { low.startsWith(it) }
    }

    private fun parseJsonBatch(rawJson: String, groupId: String): List<ProxyProfile> = runCatching {
        val now = System.currentTimeMillis()
        when (val elem = json.parseToJsonElement(rawJson)) {
            is JsonObject -> parseJsonElementProfiles(elem, groupId, now)
            is JsonArray -> elem.flatMap { item ->
                if (item is JsonObject) parseJsonElementProfiles(item, groupId, now) else emptyList()
            }
            else -> emptyList()
        }
    }.getOrDefault(emptyList())

    private fun parseJsonElementProfiles(obj: JsonObject, groupId: String, now: Long): List<ProxyProfile> {
        for (wrapperKey in listOf("configs", "servers", "profiles")) {
            val nested = obj[wrapperKey] as? JsonArray
            if (nested != null) {
                return nested.flatMap { el ->
                    (el as? JsonObject)?.let { parseJsonElementProfiles(it, groupId, now) } ?: emptyList()
                }
            }
        }
        val singBoxProfiles = parseSingBoxOutbounds(obj, groupId, now)
        if (singBoxProfiles.isNotEmpty()) return singBoxProfiles
        return listOfNotNull(parseXrayJsonObject(obj, groupId, now))
    }

    private fun parseSingBoxOutbounds(obj: JsonObject, groupId: String, now: Long): List<ProxyProfile> {
        val results = mutableListOf<ProxyProfile>()
        // sing-box 1.11+/1.14+ stores WireGuard configs under top-level `endpoints[]`
        val endpoints = (obj["endpoints"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        for (ep in endpoints) {
            val type = ep["type"]?.jsonPrimitive?.content?.lowercase().orEmpty()
            if (type != "wireguard") continue
            val peer = (ep["peers"] as? JsonArray)?.firstOrNull() as? JsonObject
            val server = peer?.get("address")?.jsonPrimitive?.content?.trim()
                ?: ep["server"]?.jsonPrimitive?.content?.trim()
                ?: ""
            val port = peer?.get("port")?.jsonPrimitive?.intOrNull
                ?: ep["server_port"]?.jsonPrimitive?.intOrNull
                ?: 2408
            if (server.isBlank() || port !in 1..65535) continue
            val privKey = ep["private_key"]?.jsonPrimitive?.content.orEmpty()
            val pubKey = peer?.get("public_key")?.jsonPrimitive?.content.orEmpty()
            val tag = ep["tag"]?.jsonPrimitive?.content?.trim()?.ifBlank { null }
                ?: "WireGuard • $server:$port"
            val fingerprintId = "$groupId|WIREGUARD|$server|$port|$privKey|$tag"
            results += ProxyProfile(
                id = UUID.nameUUIDFromBytes(fingerprintId.toByteArray()).toString(),
                groupId = groupId,
                name = tag,
                protocol = ProxyProtocol.WIREGUARD,
                address = server,
                port = port,
                secret = privKey,
                realityPublicKey = pubKey,
                transport = "wireguard",
                rawUri = "",
                updatedAtEpochMs = now,
            )
        }

        val outbounds = (obj["outbounds"] as? JsonArray)?.mapNotNull { it as? JsonObject }
            ?: if (obj.containsKey("type") && obj.containsKey("server")) listOf(obj) else emptyList()
        if (outbounds.isEmpty() || outbounds.none { it["type"] != null && it["protocol"] == null }) {
            return results
        }

        val skipTypes = setOf("direct", "block", "dns", "selector", "urltest", "url-test")
        results += outbounds.mapNotNull { ob ->
            val type = ob["type"]?.jsonPrimitive?.content?.lowercase().orEmpty()
            if (type.isBlank() || type in skipTypes) return@mapNotNull null
            val server = ob["server"]?.jsonPrimitive?.content?.trim().orEmpty()
            val port = ob["server_port"]?.jsonPrimitive?.intOrNull ?: 443
            if (server.isBlank() || port !in 1..65535) return@mapNotNull null

            val proto = when (type) {
                "vless" -> ProxyProtocol.VLESS
                "vmess" -> ProxyProtocol.VMESS
                "trojan" -> ProxyProtocol.TROJAN
                "shadowsocks" -> ProxyProtocol.SHADOWSOCKS
                "hysteria2", "hy2" -> ProxyProtocol.HYSTERIA2
                "tuic" -> ProxyProtocol.TUIC
                "anytls" -> ProxyProtocol.ANYTLS
                "wireguard" -> ProxyProtocol.WIREGUARD
                "masque" -> ProxyProtocol.MASQUE
                else -> return@mapNotNull null
            }

            val secret = when (proto) {
                ProxyProtocol.SHADOWSOCKS -> {
                    val m = ob["method"]?.jsonPrimitive?.content ?: "aes-256-gcm"
                    val p = ob["password"]?.jsonPrimitive?.content.orEmpty()
                    "$m:$p"
                }
                ProxyProtocol.TUIC -> {
                    val u = ob["uuid"]?.jsonPrimitive?.content.orEmpty()
                    val p = ob["password"]?.jsonPrimitive?.content.orEmpty()
                    if (p.isNotBlank()) "$u:$p" else u
                }
                ProxyProtocol.WIREGUARD -> ob["private_key"]?.jsonPrimitive?.content.orEmpty()
                else -> ob["uuid"]?.jsonPrimitive?.content
                    ?: ob["password"]?.jsonPrimitive?.content
                    ?: ""
            }
            val tlsObj = ob["tls"] as? JsonObject
            val realityObj = tlsObj?.get("reality") as? JsonObject
            val utlsObj = tlsObj?.get("utls") as? JsonObject
            val transportObj = ob["transport"] as? JsonObject
            val headersObj = transportObj?.get("headers") as? JsonObject
            val sni = tlsObj?.get("server_name")?.jsonPrimitive?.content
                ?: headersObj?.get("Host")?.jsonPrimitive?.content
                ?: ""
            val transport = transportObj?.get("type")?.jsonPrimitive?.content ?: "tcp"
            val path = transportObj?.get("path")?.jsonPrimitive?.content
                ?: transportObj?.get("service_name")?.jsonPrimitive?.content
                ?: ""
            val fp = utlsObj?.get("fingerprint")?.jsonPrimitive?.content ?: "chrome"
            val pbk = realityObj?.get("public_key")?.jsonPrimitive?.content
                ?: ob["peer_public_key"]?.jsonPrimitive?.content
                ?: ""
            val sid = realityObj?.get("short_id")?.jsonPrimitive?.content.orEmpty()
            val tag = ob["tag"]?.jsonPrimitive?.content?.trim()?.ifBlank { null }
                ?: "${proto.displayName} • $server:$port"

            val fingerprintId = "$groupId|$proto|$server|$port|$secret|$tag"
            ProxyProfile(
                id = UUID.nameUUIDFromBytes(fingerprintId.toByteArray()).toString(),
                groupId = groupId,
                name = tag,
                protocol = proto,
                address = server,
                port = port,
                secret = secret,
                sni = sni,
                transport = transport,
                pathOrServiceName = path,
                tlsFingerprint = fp,
                realityPublicKey = pbk,
                realityShortId = sid,
                rawUri = "",
                updatedAtEpochMs = now,
            )
        }
        return results
    }

    private fun parseXrayJsonObject(obj: JsonObject, groupId: String, now: Long): ProxyProfile? {
        val outbounds = (obj["outbounds"] as? JsonArray)?.mapNotNull { it as? JsonObject }
            ?: listOfNotNull(obj["outbound"] as? JsonObject)
        if (outbounds.isEmpty()) return null

        val nonProxyTags = setOf("freedom", "blackhole", "dns", "loopback")
        val primary = outbounds.firstOrNull {
            it["tag"]?.jsonPrimitive?.content.equals("proxy", ignoreCase = true)
        } ?: outbounds.firstOrNull {
            val proto = it["protocol"]?.jsonPrimitive?.content?.lowercase().orEmpty()
            proto.isNotBlank() && proto !in nonProxyTags
        } ?: outbounds.first()

        val protoName = primary["protocol"]?.jsonPrimitive?.content?.lowercase().orEmpty()
        val protocol = when (protoName) {
            "masque" -> ProxyProtocol.MASQUE
            "vless" -> ProxyProtocol.VLESS
            "vmess" -> ProxyProtocol.VMESS
            "trojan" -> ProxyProtocol.TROJAN
            "shadowsocks" -> ProxyProtocol.SHADOWSOCKS
            "wireguard" -> ProxyProtocol.WIREGUARD
            "hysteria2", "hy2" -> ProxyProtocol.HYSTERIA2
            else -> ProxyProtocol.VLESS
        }

        val settings = primary["settings"] as? JsonObject
        val vnextFirst = (settings?.get("vnext") as? JsonArray)?.firstOrNull() as? JsonObject
        val serversFirst = (settings?.get("servers") as? JsonArray)?.firstOrNull() as? JsonObject
        val wgPeerEndpoint = (settings?.get("peers") as? JsonArray)?.firstOrNull()
            ?.let { it as? JsonObject }?.get("endpoint")?.jsonPrimitive?.content

        val wgEndpointHasPort = wgPeerEndpoint != null && (
            wgPeerEndpoint.startsWith("[") && wgPeerEndpoint.contains("]:") ||
                wgPeerEndpoint.count { it == ':' } == 1
            )
        var address = settings?.get("address")?.jsonPrimitive?.content
            ?: vnextFirst?.get("address")?.jsonPrimitive?.content
            ?: serversFirst?.get("address")?.jsonPrimitive?.content
            ?: (if (wgEndpointHasPort) wgPeerEndpoint?.substringBeforeLast(':') else wgPeerEndpoint)
            ?: "xray-json"
        if (address.startsWith("[") && address.endsWith("]")) {
            address = address.trim('[', ']')
        }

        val port = settings?.get("port")?.jsonPrimitive?.intOrNull
            ?: vnextFirst?.get("port")?.jsonPrimitive?.intOrNull
            ?: serversFirst?.get("port")?.jsonPrimitive?.intOrNull
            ?: (if (wgEndpointHasPort) wgPeerEndpoint?.substringAfterLast(':')?.toIntOrNull() else null)
            ?: 443

        val stream = primary["streamSettings"] as? JsonObject
        val tlsSettings = stream?.get("tlsSettings") as? JsonObject
        val realitySettings = stream?.get("realitySettings") as? JsonObject
        val wsHeaders = (stream?.get("wsSettings") as? JsonObject)?.get("headers") as? JsonObject
        val sni = tlsSettings?.get("serverName")?.jsonPrimitive?.content
            ?: realitySettings?.get("serverName")?.jsonPrimitive?.content
            ?: wsHeaders?.get("Host")?.jsonPrimitive?.content
            ?: ""

        val transport = stream?.get("network")?.jsonPrimitive?.content
            ?: stream?.get("method")?.jsonPrimitive?.content
            ?: if (protocol == ProxyProtocol.MASQUE) "masque" else "tcp"

        val remark = obj["remarks"]?.jsonPrimitive?.content?.trim()
            ?.ifBlank { null }
            ?: obj["ps"]?.jsonPrimitive?.content?.trim()?.ifBlank { null }
            ?: "${protocol.displayName} JSON • $address:$port"

        val canonical = obj.toString()
        return ProxyProfile(
            id = UUID.nameUUIDFromBytes(canonical.toByteArray()).toString(),
            groupId = groupId,
            name = remark,
            protocol = protocol,
            address = address,
            port = port,
            sni = sni,
            transport = transport,
            tlsFingerprint = tlsSettings?.get("fingerprint")?.jsonPrimitive?.content
                ?: realitySettings?.get("fingerprint")?.jsonPrimitive?.content
                ?: "chrome",
            realityPublicKey = realitySettings?.get("publicKey")?.jsonPrimitive?.content.orEmpty(),
            realityShortId = realitySettings?.get("shortId")?.jsonPrimitive?.content.orEmpty(),
            rawUri = canonical,
            updatedAtEpochMs = now,
        )
    }

    private fun looksLikeClashYaml(text: String): Boolean =
        text.contains("proxies:", ignoreCase = true) ||
            (text.contains("server:", ignoreCase = true) && text.contains("type:", ignoreCase = true))

    private fun parseClashYaml(yaml: String, groupId: String): List<ProxyProfile> {
        val now = System.currentTimeMillis()
        val lines = yaml.lines()
        val results = mutableListOf<ProxyProfile>()
        val inProxiesSection = lines.any { it.trim().startsWith("proxies:") }
        var started = !inProxiesSection
        var curMap: MutableMap<String, String>? = null

        fun flushCur() {
            val map = curMap ?: return
            curMap = null
            clashMapToProfile(map, groupId, now)?.let(results::add)
        }

        for (rawLine in lines) {
            val commentStripped = stripYamlInlineComment(rawLine).trimEnd()
            val trimmed = commentStripped.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
            if (!started) {
                if (trimmed.startsWith("proxies:")) started = true
                continue
            }
            if (!rawLine.startsWith(" ") && !rawLine.startsWith("\t") && !trimmed.startsWith("-") &&
                trimmed.endsWith(":") && !trimmed.startsWith("proxies:")
            ) {
                flushCur()
                break
            }
            if (trimmed.startsWith("- {") || trimmed.startsWith("-{")) {
                flushCur()
                val inside = trimmed.substringAfter('{').substringBeforeLast('}')
                val map = parseInlineClashObject(inside)
                clashMapToProfile(map, groupId, now)?.let(results::add)
                continue
            }
            if (trimmed.startsWith("- ")) {
                flushCur()
                curMap = linkedMapOf()
                val rest = trimmed.removePrefix("- ").trim()
                val colon = rest.indexOf(':')
                if (colon > 0) {
                    val k = rest.substring(0, colon).trim().lowercase()
                    val v = rest.substring(colon + 1).trim().trim('"', '\'')
                    curMap!![k] = v
                }
                continue
            }
            val map = curMap
            if (map != null) {
                val colon = trimmed.indexOf(':')
                if (colon > 0) {
                    val k = trimmed.substring(0, colon).trim().lowercase()
                    val v = trimmed.substring(colon + 1).trim().trim('"', '\'')
                    if (k.isNotBlank() && v.isNotBlank() && !v.startsWith("{")) {
                        map[k] = v
                    }
                    if (v.isNotBlank() && (k == "servername" || k == "sni" || k == "host" || k == "public-key" || k == "short-id" || k == "path" || k == "client-fingerprint")) {
                        map[k] = v
                    }
                    // Also handle nested flow map like ws-opts: {path: /ws, headers: {Host: foo}}
                    if (k == "ws-opts" || k == "grpc-opts" || k == "reality-opts") {
                        val inner = v.removeSurrounding("{", "}")
                        parseInlineClashObject(inner).forEach { (ik, iv) ->
                            map.putIfAbsent(ik, iv)
                        }
                    }
                }
            }
        }
        flushCur()
        return results
    }

    private fun stripYamlInlineComment(line: String): String {
        var inSingle = false
        var inDouble = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                inSingle -> if (ch == '\'') inSingle = false
                inDouble -> {
                    if (ch == '\\' && i + 1 < line.length) {
                        i++
                    } else if (ch == '"') {
                        inDouble = false
                    }
                }
                ch == '\'' -> inSingle = true
                ch == '"' -> inDouble = true
                ch == '#' && (i == 0 || line[i - 1] == ' ' || line[i - 1] == '\t') -> {
                    return line.substring(0, i)
                }
            }
            i++
        }
        return line
    }

    private fun parseInlineClashObject(inside: String): MutableMap<String, String> {
        val map = linkedMapOf<String, String>()
        val tokens = mutableListOf<String>()
        val cur = StringBuilder()
        var braceDepth = 0
        var inQuote = false
        var quoteChar = '"'
        for (ch in inside) {
            when {
                inQuote -> {
                    cur.append(ch)
                    if (ch == quoteChar) inQuote = false
                }
                ch == '"' || ch == '\'' -> {
                    inQuote = true
                    quoteChar = ch
                    cur.append(ch)
                }
                ch == '{' || ch == '[' -> {
                    braceDepth++
                    cur.append(ch)
                }
                ch == '}' || ch == ']' -> {
                    if (braceDepth > 0) braceDepth--
                    cur.append(ch)
                }
                ch == ',' && braceDepth == 0 -> {
                    tokens += cur.toString()
                    cur.clear()
                }
                else -> cur.append(ch)
            }
        }
        if (cur.isNotEmpty()) tokens += cur.toString()

        for (tok in tokens) {
            val colon = tok.indexOf(':')
            if (colon <= 0) continue
            val k = tok.substring(0, colon).trim().lowercase()
            val vRaw = tok.substring(colon + 1).trim()
            if (vRaw.startsWith("{") && vRaw.endsWith("}")) {
                parseInlineClashObject(vRaw.removeSurrounding("{", "}")).forEach { (ik, iv) ->
                    map.putIfAbsent(ik, iv)
                }
            } else {
                map[k] = vRaw.trim('"', '\'', ' ')
            }
        }
        return map
    }

    private fun clashMapToProfile(map: Map<String, String>, groupId: String, now: Long): ProxyProfile? {
        val type = map["type"]?.lowercase() ?: return null
        val protocol = when (type) {
            "vless" -> ProxyProtocol.VLESS
            "vmess" -> ProxyProtocol.VMESS
            "trojan" -> ProxyProtocol.TROJAN
            "ss", "shadowsocks" -> ProxyProtocol.SHADOWSOCKS
            "hysteria2", "hy2" -> ProxyProtocol.HYSTERIA2
            "tuic" -> ProxyProtocol.TUIC
            "anytls" -> ProxyProtocol.ANYTLS
            "wireguard" -> ProxyProtocol.WIREGUARD
            else -> return null
        }
        val server = map["server"]?.trim().orEmpty()
        val port = map["port"]?.toIntOrNull() ?: return null
        if (server.isBlank() || port !in 1..65535) return null
        val name = map["name"]?.trim()?.ifBlank { null } ?: "${protocol.displayName} • $server:$port"
        val secret = when (protocol) {
            ProxyProtocol.SHADOWSOCKS -> "${map["cipher"] ?: "aes-256-gcm"}:${map["password"].orEmpty()}"
            ProxyProtocol.TUIC -> {
                val u = map["uuid"].orEmpty()
                val p = map["password"].orEmpty()
                if (p.isNotBlank()) "$u:$p" else u
            }
            ProxyProtocol.WIREGUARD -> map["private-key"].orEmpty()
            else -> map["uuid"] ?: map["password"] ?: ""
        }
        val sni = map["servername"] ?: map["sni"] ?: map["host"] ?: ""
        val net = map["network"] ?: "tcp"
        val path = map["path"] ?: map["grpc-service-name"] ?: map["servicename"] ?: ""
        val fp = map["client-fingerprint"] ?: map["fingerprint"] ?: "chrome"
        val pbk = map["public-key"] ?: ""
        val sid = map["short-id"] ?: ""
        val idKey = "$groupId|$protocol|$server|$port|$secret|$name"
        return ProxyProfile(
            id = UUID.nameUUIDFromBytes(idKey.toByteArray()).toString(),
            groupId = groupId,
            name = name,
            protocol = protocol,
            address = server,
            port = port,
            secret = secret,
            sni = sni,
            transport = net,
            pathOrServiceName = path,
            tlsFingerprint = fp,
            realityPublicKey = pbk,
            realityShortId = sid,
            rawUri = "",
            updatedAtEpochMs = now,
        )
    }

    fun parseSingle(uriText: String, groupId: String = "manual"): ProxyProfile? {
        val raw = uriText.trim()
        val now = System.currentTimeMillis()
        return when {
            raw.startsWith("vless://", ignoreCase = true) -> parseStandardUri(raw, ProxyProtocol.VLESS, groupId, now)
            raw.startsWith("trojan://", ignoreCase = true) -> parseStandardUri(raw, ProxyProtocol.TROJAN, groupId, now)
            raw.startsWith("hy2://", ignoreCase = true) ||
                raw.startsWith("hysteria2://", ignoreCase = true) -> parseStandardUri(raw, ProxyProtocol.HYSTERIA2, groupId, now)
            raw.startsWith("tuic://", ignoreCase = true) -> parseStandardUri(raw, ProxyProtocol.TUIC, groupId, now)
            raw.startsWith("anytls://", ignoreCase = true) -> parseStandardUri(raw, ProxyProtocol.ANYTLS, groupId, now)
            raw.startsWith("vmess://", ignoreCase = true) -> parseVmess(raw, groupId, now)
            raw.startsWith("ss://", ignoreCase = true) -> parseShadowsocks(raw, groupId, now)
            raw.startsWith("wg://", ignoreCase = true) ||
                raw.startsWith("wireguard://", ignoreCase = true) -> parseStandardUri(raw, ProxyProtocol.WIREGUARD, groupId, now)
            raw.startsWith("aether://", ignoreCase = true) -> parseAetherUri(raw, groupId, now)
            else -> null
        }
    }

    fun toggleSoldierSniSpoof(profile: ProxyProfile): ProxyProfile {
        val next = !profile.spoofLocalhost40443
        return profile.copy(
            spoofLocalhost40443 = next,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
    }

    private fun parseStandardUri(
        raw: String,
        protocol: ProxyProtocol,
        groupId: String,
        now: Long,
    ): ProxyProfile? = runCatching {
        // Parse resiliently without letting spaces/Unicode/pipes in `#fragment` break java.net.URI
        val afterScheme = raw.substringAfter("://")
        val rawFragment = afterScheme.substringAfter('#', "")
        val withoutFragment = afterScheme.substringBefore('#')
        val rawQuery = withoutFragment.substringAfter('?', "")
        val authorityAndPath = withoutFragment.substringBefore('?')
        val authority = authorityAndPath.substringBefore('/')

        val atIdx = authority.lastIndexOf('@')
        val userInfo = if (atIdx >= 0) decodeUrl(authority.substring(0, atIdx)) else ""
        val hostPort = if (atIdx >= 0) authority.substring(atIdx + 1) else authority

        val host: String
        val port: Int
        if (hostPort.startsWith("[")) {
            val closeIdx = hostPort.indexOf(']')
            if (closeIdx <= 1) return null
            host = hostPort.substring(1, closeIdx).trim()
            val afterBracket = hostPort.substring(closeIdx + 1)
            port = afterBracket.removePrefix(":").toIntOrNull() ?: 443
        } else {
            val colonIdx = hostPort.lastIndexOf(':')
            if (colonIdx > 0) {
                host = hostPort.substring(0, colonIdx).trim()
                port = hostPort.substring(colonIdx + 1).toIntOrNull() ?: 443
            } else {
                host = hostPort.trim()
                port = 443
            }
        }
        if (host.isBlank() || port !in 1..65535) return null

        val params = parseQueryParams(rawQuery)
        val paramsLower = params.entries.associate { it.key.lowercase() to it.value }
        val fragment = decodeUrl(rawFragment).trim()
        val displayName = fragment.ifBlank { "${protocol.displayName} • $host:$port" }

        ProxyProfile(
            id = UUID.nameUUIDFromBytes("$groupId|$raw".toByteArray()).toString(),
            groupId = groupId,
            name = displayName,
            protocol = protocol,
            address = host,
            port = port,
            secret = userInfo,
            sni = paramsLower["sni"].orEmpty().ifBlank { paramsLower["host"].orEmpty() },
            transport = when (val t = paramsLower["type"].orEmpty().ifBlank { "tcp" }.lowercase()) {
                "splithttp" -> "xhttp"
                else -> t
            },
            pathOrServiceName = paramsLower["path"].orEmpty().ifBlank { paramsLower["servicename"].orEmpty() },
            tlsFingerprint = paramsLower["fp"].orEmpty().ifBlank { "chrome" },
            realityPublicKey = paramsLower["pbk"].orEmpty()
                .ifBlank { paramsLower["publickey"].orEmpty() }
                .ifBlank { paramsLower["public_key"].orEmpty() }
                .ifBlank { paramsLower["peer_public_key"].orEmpty() },
            realityShortId = paramsLower["sid"].orEmpty(),
            rawUri = raw,
            updatedAtEpochMs = now,
        )
    }.getOrNull()

    private fun parseVmess(raw: String, groupId: String, now: Long): ProxyProfile? = runCatching {
        val b64 = raw.substringAfter("vmess://").substringBefore('#').trim()
        val jsonText = decodeBase64Safe(b64) ?: return null
        val obj = json.parseToJsonElement(jsonText).jsonObject
        val address = obj["add"]?.jsonPrimitive?.content?.trim() ?: return null
        val port = obj["port"]?.jsonPrimitive?.intOrNull
            ?: obj["port"]?.jsonPrimitive?.content?.toIntOrNull()
            ?: 443
        if (address.isBlank() || port !in 1..65535) return null
        val ps = obj["ps"]?.jsonPrimitive?.content?.trim()?.ifBlank { null } ?: "VMess • $address:$port"
        val rawNet = obj["net"]?.jsonPrimitive?.content?.trim()?.lowercase().orEmpty().ifBlank { "tcp" }
        val normNet = if (rawNet == "splithttp") "xhttp" else rawNet
        val hostVal = obj["host"]?.jsonPrimitive?.content?.trim().orEmpty()
        val sniVal = obj["sni"]?.jsonPrimitive?.content?.trim().orEmpty().ifBlank { hostVal }
        ProxyProfile(
            id = UUID.nameUUIDFromBytes("$groupId|$raw".toByteArray()).toString(),
            groupId = groupId,
            name = ps,
            protocol = ProxyProtocol.VMESS,
            address = address,
            port = port,
            secret = obj["id"]?.jsonPrimitive?.content.orEmpty(),
            sni = sniVal,
            transport = normNet,
            pathOrServiceName = obj["path"]?.jsonPrimitive?.content.orEmpty(),
            tlsFingerprint = obj["fp"]?.jsonPrimitive?.content?.trim().orEmpty().ifBlank { "chrome" },
            realityPublicKey = obj["pbk"]?.jsonPrimitive?.content?.trim().orEmpty(),
            realityShortId = obj["sid"]?.jsonPrimitive?.content?.trim().orEmpty(),
            rawUri = raw,
            updatedAtEpochMs = now,
        )
    }.getOrNull()

    private fun parseShadowsocks(raw: String, groupId: String, now: Long): ProxyProfile? = runCatching {
        val withoutScheme = raw.substringAfter("ss://").trim()
        val remark = withoutScheme.substringAfter("#", "").let { decodeUrl(it) }.trim()
        val mainRaw = withoutScheme.substringBefore("#").trim()

        val mainPart = if (!mainRaw.contains('@')) {
            // Legacy SIP001: ss://base64(method:password@host:port)#remark
            val b64Only = mainRaw.substringBefore('?')
            decodeBase64Safe(b64Only) ?: mainRaw
        } else {
            mainRaw
        }
        val atIdx = mainPart.lastIndexOf('@')
        if (atIdx <= 0) return null
        val userPart = mainPart.substring(0, atIdx)
        val hostPort = mainPart.substring(atIdx + 1).substringBefore('?').substringBefore('/')
        val ssHasPort = (hostPort.startsWith("[") && hostPort.contains("]:")) || hostPort.count { it == ':' } == 1
        val host = if (hostPort.startsWith("[")) {
            hostPort.substringAfter('[').substringBefore(']')
        } else if (ssHasPort) {
            hostPort.substringBeforeLast(':')
        } else {
            hostPort
        }
        val port = (if (ssHasPort) hostPort.substringAfterLast(':').toIntOrNull() else null) ?: 8388
        if (host.isBlank() || port !in 1..65535) return null

        val decodedUser = decodeBase64Safe(userPart)
        val secret = if (decodedUser != null && decodedUser.contains(':')) decodedUser else decodeUrl(userPart)

        ProxyProfile(
            id = UUID.nameUUIDFromBytes("$groupId|$raw".toByteArray()).toString(),
            groupId = groupId,
            name = remark.ifBlank { "Shadowsocks • $host:$port" },
            protocol = ProxyProtocol.SHADOWSOCKS,
            address = host,
            port = port,
            secret = secret,
            rawUri = raw,
            updatedAtEpochMs = now,
        )
    }.getOrNull()

    private fun parseQueryParams(query: String?): Map<String, String> {
        if (query.isNullOrBlank()) return emptyMap()
        return query.split('&')
            .mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) null
                else decodeUrl(part.substring(0, idx)) to decodeUrl(part.substring(idx + 1))
            }
            .toMap()
    }

    private val prettyJson = Json { ignoreUnknownKeys = true; prettyPrint = true }

    fun applyQuickEdit(
        existing: ProxyProfile,
        name: String,
        address: String,
        port: Int,
        secret: String,
        sni: String,
        transport: String,
        pathOrServiceName: String,
        tlsFingerprint: String,
        realityPublicKey: String,
        realityShortId: String,
        fragmentEnabled: Boolean,
        spoofLocalhost40443: Boolean,
        spoofFakeSni: String,
    ): ProxyProfile {
        val cleanName = name.trim().ifBlank { existing.name }
        val cleanAddr = address.trim().ifBlank { existing.address }
        val cleanPort = port.coerceIn(1, 65535)
        val cleanSni = sni.trim()
        val cleanSecret = secret.trim()
        val cleanTransport = transport.trim().ifBlank { "tcp" }
        val cleanPath = pathOrServiceName.trim()
        val cleanFp = tlsFingerprint.trim().ifBlank { "chrome" }
        val cleanPbk = realityPublicKey.trim()
        val cleanSid = realityShortId.trim()
        val updatedRawUri = if (existing.rawUri.trimStart().startsWith("{")) {
            patchRawXrayJson(
                rawJson = existing.rawUri,
                remarks = cleanName,
                address = cleanAddr,
                port = cleanPort,
                secret = cleanSecret,
                sni = cleanSni,
                transport = cleanTransport,
                pathOrServiceName = cleanPath,
                tlsFingerprint = cleanFp,
                realityPublicKey = cleanPbk,
                realityShortId = cleanSid,
            ) ?: existing.rawUri
        } else {
            patchNonJsonRawUri(
                rawUri = existing.rawUri,
                remarks = cleanName,
                address = cleanAddr,
                port = cleanPort,
                secret = cleanSecret,
                sni = cleanSni,
                transport = cleanTransport,
                pathOrServiceName = cleanPath,
                tlsFingerprint = cleanFp,
                realityPublicKey = cleanPbk,
                realityShortId = cleanSid,
            )
        }
        return existing.copy(
            name = cleanName,
            address = cleanAddr,
            port = cleanPort,
            secret = secret.trim(),
            sni = cleanSni,
            transport = transport.trim().ifBlank { "tcp" },
            pathOrServiceName = pathOrServiceName.trim(),
            tlsFingerprint = tlsFingerprint.trim().ifBlank { "chrome" },
            realityPublicKey = realityPublicKey.trim(),
            realityShortId = realityShortId.trim(),
            fragmentEnabled = fragmentEnabled,
            spoofLocalhost40443 = spoofLocalhost40443,
            spoofFakeSni = spoofFakeSni.trim(),
            rawUri = updatedRawUri,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
    }

    fun applyRawJsonEdit(existing: ProxyProfile, rawJsonText: String): Result<ProxyProfile> = runCatching {
        val obj = json.parseToJsonElement(rawJsonText.trim()) as? JsonObject
            ?: error("JSON root must be an object { ... }")
        val parsed = parseXrayJsonObject(obj, existing.groupId, System.currentTimeMillis())
            ?: error("JSON must contain at least one proxy outbound")
        parsed.copy(
            id = existing.id,
            groupId = existing.groupId,
            isPinned = existing.isPinned,
            lastPingMs = existing.lastPingMs,
            fragmentEnabled = existing.fragmentEnabled,
            spoofLocalhost40443 = existing.spoofLocalhost40443,
            spoofFakeSni = existing.spoofFakeSni,
        )
    }

    fun formatPrettyJson(rawJson: String): String = runCatching {
        val el = json.parseToJsonElement(rawJson.trim())
        prettyJson.encodeToString(JsonElement.serializer(), el)
    }.getOrDefault(rawJson)

    @OptIn(ExperimentalEncodingApi::class)
    private fun patchNonJsonRawUri(
        rawUri: String,
        remarks: String,
        address: String,
        port: Int,
        secret: String,
        sni: String,
        transport: String,
        pathOrServiceName: String,
        tlsFingerprint: String,
        realityPublicKey: String,
        realityShortId: String,
    ): String {
        val trimmed = rawUri.trim()
        if (trimmed.isEmpty()) return trimmed
        val schemeIdx = trimmed.indexOf("://")
        if (schemeIdx <= 0) return trimmed
        val scheme = trimmed.substring(0, schemeIdx).lowercase()
        if (scheme == "vmess") {
            return runCatching {
                val b64 = trimmed.substringAfter("://").substringBefore('#').trim()
                val decoded = decodeBase64Safe(b64) ?: return trimmed
                val m = json.parseToJsonElement(decoded).jsonObject.toMutableMap()
                m["ps"] = kotlinx.serialization.json.JsonPrimitive(remarks)
                m["add"] = kotlinx.serialization.json.JsonPrimitive(address)
                m["port"] = kotlinx.serialization.json.JsonPrimitive(port)
                if (secret.isNotBlank()) m["id"] = kotlinx.serialization.json.JsonPrimitive(secret)
                if (sni.isNotBlank()) {
                    m["sni"] = kotlinx.serialization.json.JsonPrimitive(sni)
                    m["host"] = kotlinx.serialization.json.JsonPrimitive(sni)
                }
                if (transport.isNotBlank()) m["net"] = kotlinx.serialization.json.JsonPrimitive(transport)
                if (pathOrServiceName.isNotBlank()) m["path"] = kotlinx.serialization.json.JsonPrimitive(pathOrServiceName)
                if (tlsFingerprint.isNotBlank()) m["fp"] = kotlinx.serialization.json.JsonPrimitive(tlsFingerprint)
                val encoded = Base64.Default.encode(JsonObject(m).toString().toByteArray(Charsets.UTF_8))
                "vmess://$encoded"
            }.getOrDefault(trimmed)
        }
        if (scheme !in setOf("vless", "trojan", "hy2", "hysteria2", "tuic", "wg", "wireguard")) {
            return trimmed
        }
        return runCatching {
            val withoutFrag = trimmed.substringBefore('#')
            val baseAndQuery = withoutFrag.substringAfter("://")
            val queryIdx = baseAndQuery.indexOf('?')
            val authority = if (queryIdx >= 0) baseAndQuery.substring(0, queryIdx) else baseAndQuery
            val rawQuery = if (queryIdx >= 0) baseAndQuery.substring(queryIdx + 1) else ""
            val existingUser = if (authority.contains('@')) authority.substringBefore('@') else ""
            val userPart = if (secret.isNotBlank()) {
                java.net.URLEncoder.encode(secret, "UTF-8").replace("+", "%20")
            } else {
                existingUser
            }
            val hostFormatted = if (address.contains(':') && !address.startsWith("[")) "[$address]" else address
            val params = LinkedHashMap<String, String>()
            if (rawQuery.isNotBlank()) {
                rawQuery.split('&').forEach { part ->
                    val eq = part.indexOf('=')
                    if (eq > 0) {
                        params[part.substring(0, eq)] = part.substring(eq + 1)
                    } else if (part.isNotBlank()) {
                        params[part] = ""
                    }
                }
            }
            fun setParam(key: String, value: String) {
                val existingKey = params.keys.firstOrNull { it.equals(key, ignoreCase = true) } ?: key
                if (value.isNotBlank()) {
                    params[existingKey] = java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")
                }
            }
            setParam("sni", sni)
            if (params.keys.any { it.equals("host", ignoreCase = true) }) setParam("host", sni)
            setParam("type", transport)
            if (transport.equals("grpc", ignoreCase = true)) {
                setParam("serviceName", pathOrServiceName)
            } else if (pathOrServiceName.isNotBlank()) {
                setParam("path", pathOrServiceName)
            }
            setParam("fp", tlsFingerprint)
            if (realityPublicKey.isNotBlank()) setParam("pbk", realityPublicKey)
            if (realityShortId.isNotBlank()) setParam("sid", realityShortId)
            val qStr = params.entries.joinToString("&") { (k, v) -> if (v.isEmpty()) k else "$k=$v" }
            val frag = java.net.URLEncoder.encode(remarks, "UTF-8").replace("+", "%20")
            val authPrefix = if (userPart.isNotBlank()) "$userPart@" else ""
            buildString {
                append(scheme).append("://").append(authPrefix).append(hostFormatted).append(':').append(port)
                if (qStr.isNotBlank()) append('?').append(qStr)
                if (frag.isNotBlank()) append('#').append(frag)
            }
        }.getOrDefault(trimmed)
    }

    private fun patchRawXrayJson(
        rawJson: String,
        remarks: String,
        address: String,
        port: Int,
        secret: String,
        sni: String,
        transport: String,
        pathOrServiceName: String,
        tlsFingerprint: String = "",
        realityPublicKey: String = "",
        realityShortId: String = "",
    ): String? = runCatching {
        val root = json.parseToJsonElement(rawJson).jsonObject.toMutableMap()
        root["remarks"] = kotlinx.serialization.json.JsonPrimitive(remarks)
        val nonProxyTags = setOf("freedom", "blackhole", "dns", "loopback")
        val outboundsArr = root["outbounds"] as? JsonArray ?: return@runCatching null
        var patchedPrimary = false
        val newOutbounds = outboundsArr.map { el ->
            val ob = el as? JsonObject ?: return@map el
            val tag = ob["tag"]?.jsonPrimitive?.content.orEmpty()
            val proto = ob["protocol"]?.jsonPrimitive?.content?.lowercase().orEmpty()
            val isTarget = !patchedPrimary && (
                tag.equals("proxy", ignoreCase = true) ||
                    (proto.isNotBlank() && proto !in nonProxyTags)
                )
            if (!isTarget) return@map el
            patchedPrimary = true
            val obMap = ob.toMutableMap()
            val settingsMap = (ob["settings"] as? JsonObject)?.toMutableMap() ?: mutableMapOf()
            if (settingsMap.containsKey("address") || proto == "masque") {
                settingsMap["address"] = kotlinx.serialization.json.JsonPrimitive(address)
                settingsMap["port"] = kotlinx.serialization.json.JsonPrimitive(port)
            }
            (settingsMap["vnext"] as? JsonArray)?.let { arr ->
                val list = arr.mapIndexed { idx, item ->
                    val entry = item as? JsonObject ?: return@mapIndexed item
                    if (idx != 0) return@mapIndexed item
                    val m = entry.toMutableMap()
                    m["address"] = kotlinx.serialization.json.JsonPrimitive(address)
                    m["port"] = kotlinx.serialization.json.JsonPrimitive(port)
                    if (secret.isNotBlank()) {
                        (m["users"] as? JsonArray)?.let { users ->
                            m["users"] = JsonArray(
                                users.mapIndexed { uIdx, uEl ->
                                    val uObj = uEl as? JsonObject ?: return@mapIndexed uEl
                                    if (uIdx != 0) uEl
                                    else JsonObject(uObj.toMutableMap().apply { put("id", kotlinx.serialization.json.JsonPrimitive(secret)) })
                                },
                            )
                        }
                    }
                    JsonObject(m)
                }
                settingsMap["vnext"] = JsonArray(list)
            }
            (settingsMap["servers"] as? JsonArray)?.let { arr ->
                val list = arr.mapIndexed { idx, item ->
                    val entry = item as? JsonObject ?: return@mapIndexed item
                    if (idx != 0) return@mapIndexed item
                    val m = entry.toMutableMap()
                    m["address"] = kotlinx.serialization.json.JsonPrimitive(address)
                    m["port"] = kotlinx.serialization.json.JsonPrimitive(port)
                    if (secret.isNotBlank() && m.containsKey("password")) {
                        m["password"] = kotlinx.serialization.json.JsonPrimitive(secret)
                    }
                    JsonObject(m)
                }
                settingsMap["servers"] = JsonArray(list)
            }
            if (proto == "wireguard") {
                if (secret.isNotBlank()) {
                    settingsMap["secretKey"] = kotlinx.serialization.json.JsonPrimitive(secret)
                }
                (settingsMap["peers"] as? JsonArray)?.let { peers ->
                    settingsMap["peers"] = JsonArray(
                        peers.mapIndexed { idx, item ->
                            val peer = item as? JsonObject ?: return@mapIndexed item
                            if (idx != 0) return@mapIndexed item
                            val pm = peer.toMutableMap()
                            val epHost = if (address.contains(':') && !address.startsWith("[")) "[$address]" else address
                            pm["endpoint"] = kotlinx.serialization.json.JsonPrimitive("$epHost:$port")
                            if (realityPublicKey.isNotBlank()) {
                                pm["publicKey"] = kotlinx.serialization.json.JsonPrimitive(realityPublicKey)
                            }
                            JsonObject(pm)
                        },
                    )
                }
            }
            obMap["settings"] = JsonObject(settingsMap)

            val streamMap = (ob["streamSettings"] as? JsonObject)?.toMutableMap()
            if (streamMap != null) {
                (streamMap["tlsSettings"] as? JsonObject)?.let { tlsObj ->
                    val tm = tlsObj.toMutableMap()
                    if (sni.isNotBlank()) tm["serverName"] = kotlinx.serialization.json.JsonPrimitive(sni)
                    if (tlsFingerprint.isNotBlank()) tm["fingerprint"] = kotlinx.serialization.json.JsonPrimitive(tlsFingerprint)
                    streamMap["tlsSettings"] = JsonObject(tm)
                }
                (streamMap["realitySettings"] as? JsonObject)?.let { realObj ->
                    val rm = realObj.toMutableMap()
                    if (sni.isNotBlank()) rm["serverName"] = kotlinx.serialization.json.JsonPrimitive(sni)
                    if (tlsFingerprint.isNotBlank()) rm["fingerprint"] = kotlinx.serialization.json.JsonPrimitive(tlsFingerprint)
                    if (realityPublicKey.isNotBlank()) rm["publicKey"] = kotlinx.serialization.json.JsonPrimitive(realityPublicKey)
                    if (realityShortId.isNotBlank()) rm["shortId"] = kotlinx.serialization.json.JsonPrimitive(realityShortId)
                    streamMap["realitySettings"] = JsonObject(rm)
                }
                if (transport.isNotBlank() && streamMap.containsKey("network")) {
                    streamMap["network"] = kotlinx.serialization.json.JsonPrimitive(transport)
                }
                if (pathOrServiceName.isNotBlank()) {
                    (streamMap["wsSettings"] as? JsonObject)?.let { wsObj ->
                        streamMap["wsSettings"] = JsonObject(
                            wsObj.toMutableMap().apply { put("path", kotlinx.serialization.json.JsonPrimitive(pathOrServiceName)) },
                        )
                    }
                    (streamMap["grpcSettings"] as? JsonObject)?.let { grpcObj ->
                        streamMap["grpcSettings"] = JsonObject(
                            grpcObj.toMutableMap().apply { put("serviceName", kotlinx.serialization.json.JsonPrimitive(pathOrServiceName)) },
                        )
                    }
                }
                obMap["streamSettings"] = JsonObject(streamMap)
            }
            JsonObject(obMap)
        }
        root["outbounds"] = JsonArray(newOutbounds)
        JsonObject(root).toString()
    }.getOrNull()

    private fun decodeUrl(value: String): String =
        runCatching { URLDecoder.decode(value.replace("+", "%2B"), "UTF-8") }.getOrDefault(value)

    @OptIn(ExperimentalEncodingApi::class)
    private fun decodeBase64Safe(raw: String): String? = runCatching {
        val cleaned = raw.trim().replace("\n", "").replace("\r", "").replace(" ", "")
        if (cleaned.length < 4) return null
        val urlSafe = cleaned.contains('-') || cleaned.contains('_')
        val decoder = if (urlSafe) Base64.UrlSafe else Base64.Default
        val unpadded = cleaned.trimEnd('=')
        val padded = unpadded.let { s ->
            val rem = s.length % 4
            if (rem == 0) s else s + "=".repeat(4 - rem)
        }
        val bytes = decoder.decode(padded)
        val str = bytes.decodeToString()
        if (str.any { it.code < 0x09 }) return null
        str
    }.getOrNull()

    private val aetherShareJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val aetherCompactJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    @Serializable
    private data class AetherCompactV2(
        val v: Int,
        val p: Int,
        val m: Int,
        val ip: String = "",
        val pt: Int = 443,
        val sni: String = "",
        val iv: Int = IpVersionMode.V4.ordinal,
        val sm: Int = AetherScanMode.TURBO.ordinal,
        val sc: Boolean = true,
        val nz: Int = AetherNoizeProfile.FIREWALL.ordinal,
        val fp: Int = TlsFingerprint.CHROME.ordinal,
        val fg: Boolean = false,
        val fs: String = "8-16",
        val fd: String = "2-10",
        val ec: Boolean = false,
        val ed: String = "cloudflare-ech.com",
        val q2: Boolean = false,
        val dm: Int = ExitDialMode.FREEDOM.ordinal,
        val pe: Boolean = true,
        val pm: Int = PsiphonChainMode.WARP_TO_PSIPHON.ordinal,
        val pc: String = "AUTO",
        val ci: String = "",
        val cs: String = "",
        val ct: String = "",
        val tr: Boolean = false,
        val pr: Int = OneTapPreset.WARP_FAST_MASQUE_H2.ordinal,
        val ex: Int = ExitNode.DEFAULT.ordinal,
        val ie: String = "",
        val hv: String = "",
        val gn: String = "",
        val edn: String = "",
        val eb: String = "",
        val se: Boolean = true,
        val tb: String = "",
    ) {
        fun toPayload(): AetherSharePayload = AetherSharePayload(
            v = v,
            protocol = AetherProtocol.entries.getOrElse(p) { AetherProtocol.MASQUE },
            masqueTransport = MasqueTransport.entries.getOrElse(m) { MasqueTransport.HTTP3 },
            endpointIp = ip,
            endpointPort = pt,
            sni = sni,
            ipVersion = IpVersionMode.entries.getOrElse(iv) { IpVersionMode.V4 },
            scanMode = AetherScanMode.entries.getOrElse(sm) { AetherScanMode.TURBO },
            scanForEndpoint = sc,
            noizeProfile = AetherNoizeProfile.entries.getOrElse(nz) { AetherNoizeProfile.FIREWALL },
            tlsFingerprint = TlsFingerprint.entries.getOrElse(fp) { TlsFingerprint.CHROME },
            fragmentEnabled = fg,
            fragmentSizeBytes = fs,
            fragmentDelayMs = fd,
            echEnabled = ec,
            echDomain = ed,
            quicV2Enabled = q2,
            exitDialMode = ExitDialMode.entries.getOrElse(dm) { ExitDialMode.FREEDOM },
            psiphonEnabled = pe,
            psiphonMode = PsiphonChainMode.entries.getOrElse(pm) { PsiphonChainMode.WARP_TO_PSIPHON },
            psiphonExitCountry = pc,
            psiphonCdnFrontingIps = ci,
            psiphonCdnSniHostnames = cs,
            psiphonCdnSets = ct,
            torEnabled = tr,
            activePreset = OneTapPreset.entries.getOrElse(pr) { OneTapPreset.WARP_FAST_MASQUE_H2 },
            exitNode = ExitNode.entries.getOrElse(ex) { ExitNode.DEFAULT },
            innerEndpointPeer = ie,
            h3HandshakeVia = hv,
            goolNat64Country = gn,
            echDns = edn,
            echBase64Override = eb,
            smartEchBootstrap = se,
            customTorBridges = tb,
        )

        companion object {
            fun fromPayload(src: AetherSharePayload): AetherCompactV2 = AetherCompactV2(
                v = 2,
                p = src.protocol.ordinal,
                m = src.masqueTransport.ordinal,
                ip = src.endpointIp,
                pt = src.endpointPort,
                sni = src.sni,
                iv = src.ipVersion.ordinal,
                sm = src.scanMode.ordinal,
                sc = src.scanForEndpoint,
                nz = src.noizeProfile.ordinal,
                fp = src.tlsFingerprint.ordinal,
                fg = src.fragmentEnabled,
                fs = src.fragmentSizeBytes,
                fd = src.fragmentDelayMs,
                ec = src.echEnabled,
                ed = src.echDomain,
                q2 = src.quicV2Enabled,
                dm = src.exitDialMode.ordinal,
                pe = src.psiphonEnabled,
                pm = src.psiphonMode.ordinal,
                pc = src.psiphonExitCountry,
                ci = src.psiphonCdnFrontingIps,
                cs = src.psiphonCdnSniHostnames,
                ct = src.psiphonCdnSets,
                tr = src.torEnabled,
                pr = src.activePreset.ordinal,
                ex = src.exitNode.ordinal,
                ie = src.innerEndpointPeer,
                hv = src.h3HandshakeVia,
                gn = src.goolNat64Country,
                edn = src.echDns,
                eb = src.echBase64Override,
                se = src.smartEchBootstrap,
                tb = src.customTorBridges,
            )
        }
    }

    private fun rawDeflate(input: ByteArray): ByteArray {
        val deflater = java.util.zip.Deflater(java.util.zip.Deflater.BEST_COMPRESSION, true)
        return try {
            deflater.setInput(input)
            deflater.finish()
            val out = java.io.ByteArrayOutputStream(input.size)
            val buf = ByteArray(512)
            while (!deflater.finished()) {
                val n = deflater.deflate(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
            }
            out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    private fun rawInflate(input: ByteArray): ByteArray? {
        val inflater = java.util.zip.Inflater(true)
        return try {
            inflater.setInput(input)
            val out = java.io.ByteArrayOutputStream(input.size * 2)
            val buf = ByteArray(512)
            var total = 0
            while (!inflater.finished()) {
                val n = inflater.inflate(buf)
                if (n <= 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    total += n
                    if (total > 16384) return null
                    out.write(buf, 0, n)
                }
            }
            out.toByteArray()
        } catch (_: Throwable) {
            null
        } finally {
            inflater.end()
        }
    }

    @Serializable
    data class AetherSharePayload(
        val v: Int = 1,
        val protocol: AetherProtocol = AetherProtocol.MASQUE,
        val masqueTransport: MasqueTransport = MasqueTransport.HTTP3,
        val endpointIp: String = "",
        val endpointPort: Int = 443,
        val sni: String = "",
        val ipVersion: IpVersionMode = IpVersionMode.V4,
        val scanMode: AetherScanMode = AetherScanMode.TURBO,
        val scanForEndpoint: Boolean = true,
        val noizeProfile: AetherNoizeProfile = AetherNoizeProfile.FIREWALL,
        val tlsFingerprint: TlsFingerprint = TlsFingerprint.CHROME,
        val fragmentEnabled: Boolean = false,
        val fragmentSizeBytes: String = "8-16",
        val fragmentDelayMs: String = "2-10",
        val echEnabled: Boolean = false,
        val echDomain: String = "cloudflare-ech.com",
        val quicV2Enabled: Boolean = false,
        val exitDialMode: ExitDialMode = ExitDialMode.FREEDOM,
        val psiphonEnabled: Boolean = true,
        val psiphonMode: PsiphonChainMode = PsiphonChainMode.WARP_TO_PSIPHON,
        val psiphonExitCountry: String = "AUTO",
        val psiphonCdnFrontingIps: String = "",
        val psiphonCdnSniHostnames: String = "",
        val psiphonCdnSets: String = "",
        val torEnabled: Boolean = false,
        val activePreset: OneTapPreset = OneTapPreset.WARP_FAST_MASQUE_H2,
        val exitNode: ExitNode = ExitNode.DEFAULT,
        val innerEndpointPeer: String = "",
        val h3HandshakeVia: String = "",
        val goolNat64Country: String = "",
        val echDns: String = "",
        val echBase64Override: String = "",
        val smartEchBootstrap: Boolean = true,
        val customTorBridges: String = "",
    ) {
        private fun cleanField(raw: String, maxLen: Int = 256): String =
            raw.replace(Regex("[\\r\\n\\t\\u0000]"), "").trim().take(maxLen)

        private fun cleanCliField(raw: String, maxLen: Int = 256): String {
            val cleaned = cleanField(raw, maxLen)
            return if (cleaned.startsWith("-") || cleaned.any { it.isWhitespace() }) "" else cleaned
        }

        private fun cleanRangeField(raw: String, fallback: String): String {
            val cleaned = cleanField(raw, 32)
            return if (Regex("^\\d{1,5}(?:-\\d{1,5})?$").matches(cleaned)) cleaned else fallback
        }

        private fun cleanCsvField(raw: String, maxLen: Int = 512): String = raw
            .split(',', ';', '\n', '\r', '\t', ' ')
            .map { it.replace(Regex("[\\u0000]"), "").trim() }
            .filter { it.isNotBlank() && !it.startsWith("-") && !it.startsWith("#") }
            .distinct()
            .joinToString(",")
            .take(maxLen)

        fun applyTo(baseAether: AetherSettings, baseApp: AppSettings): Pair<AetherSettings, AppSettings> {
            val cleanIp = cleanCliField(endpointIp, 128)
            val cleanSni = cleanCliField(sni, 128)
            val cleanFragSize = cleanRangeField(fragmentSizeBytes, "8-16")
            val cleanFragDelay = cleanRangeField(fragmentDelayMs, "2-10")
            val cleanEchDomain = cleanCliField(echDomain, 128).ifBlank { "cloudflare-ech.com" }
            val rawCountry = cleanField(psiphonExitCountry, 16).uppercase()
            val cleanCountry = if (rawCountry == "AUTO" || Regex("^[A-Z]{2,3}$").matches(rawCountry)) rawCountry else "AUTO"
            val rawGoolCc = cleanField(goolNat64Country, 16).uppercase()
            val cleanGoolCc = if (Regex("^[A-Z]{2,3}$").matches(rawGoolCc)) rawGoolCc else ""
            val cleanTorBridges = customTorBridges.lineSequence()
                .map { it.replace(Regex("[\\r\\t\\u0000]"), "").trim() }
                .filter { it.isNotBlank() && !it.startsWith("-") && !it.startsWith("#") }
                .take(16)
                .joinToString("\n")
                .take(2048)
            val tunedAether = baseAether.copy(
                protocol = protocol,
                masqueTransport = masqueTransport,
                endpointIp = cleanIp,
                endpointPort = endpointPort.coerceIn(1, 65535),
                sni = cleanSni,
                ipVersion = ipVersion,
                scanMode = scanMode,
                scanForEndpoint = if (cleanIp.isNotBlank()) false else scanForEndpoint,
                noizeProfile = noizeProfile,
                tlsFingerprint = tlsFingerprint,
                fragmentEnabled = fragmentEnabled,
                fragmentSizeBytes = cleanFragSize,
                fragmentDelayMs = cleanFragDelay,
                echEnabled = echEnabled,
                echDomain = cleanEchDomain,
                echDns = cleanCliField(echDns, 128),
                echBase64Override = cleanCliField(echBase64Override, 1024),
                smartEchBootstrap = smartEchBootstrap,
                quicV2Enabled = quicV2Enabled,
                exitDialMode = exitDialMode,
                psiphonEnabled = psiphonEnabled,
                psiphonMode = psiphonMode,
                psiphonExitCountry = cleanCountry,
                psiphonCdnFrontingIps = cleanCsvField(psiphonCdnFrontingIps, 512),
                psiphonCdnSniHostnames = cleanCsvField(psiphonCdnSniHostnames, 512),
                psiphonCdnSets = cleanCsvField(psiphonCdnSets, 256),
                torEnabled = torEnabled,
                customTorBridges = cleanTorBridges,
                innerEndpointPeer = cleanCliField(innerEndpointPeer, 128),
                h3HandshakeVia = cleanCliField(h3HandshakeVia, 128),
                goolNat64Country = cleanGoolCc,
            )
            val tunedApp = baseApp.copy(
                activePreset = activePreset,
                exitNode = exitNode,
            )
            return tunedAether to tunedApp
        }
    }

    @OptIn(ExperimentalEncodingApi::class)
    fun encodeAetherShareUri(
        aether: AetherSettings,
        app: AppSettings = AppSettings(),
        name: String = "",
    ): String {
        val payload = AetherSharePayload(
            protocol = aether.protocol,
            masqueTransport = aether.masqueTransport,
            endpointIp = aether.endpointIp.trim(),
            endpointPort = aether.endpointPort.coerceIn(1, 65535),
            sni = aether.sni.trim(),
            ipVersion = aether.ipVersion,
            scanMode = aether.scanMode,
            scanForEndpoint = aether.scanForEndpoint,
            noizeProfile = aether.noizeProfile,
            tlsFingerprint = aether.tlsFingerprint,
            fragmentEnabled = aether.fragmentEnabled,
            fragmentSizeBytes = aether.fragmentSizeBytes,
            fragmentDelayMs = aether.fragmentDelayMs,
            echEnabled = aether.echEnabled,
            echDomain = aether.echDomain,
            quicV2Enabled = aether.quicV2Enabled,
            exitDialMode = aether.exitDialMode,
            psiphonEnabled = aether.psiphonEnabled,
            psiphonMode = aether.psiphonMode,
            psiphonExitCountry = aether.psiphonExitCountry,
            psiphonCdnFrontingIps = aether.psiphonCdnFrontingIps.trim(),
            psiphonCdnSniHostnames = aether.psiphonCdnSniHostnames.trim(),
            psiphonCdnSets = aether.psiphonCdnSets.trim(),
            torEnabled = aether.torEnabled,
            activePreset = app.activePreset,
            exitNode = app.exitNode,
            innerEndpointPeer = aether.innerEndpointPeer.trim(),
            h3HandshakeVia = aether.h3HandshakeVia.trim(),
            goolNat64Country = aether.goolNat64Country.trim(),
            echDns = aether.echDns.trim(),
            echBase64Override = aether.echBase64Override.trim(),
            smartEchBootstrap = aether.smartEchBootstrap,
            customTorBridges = aether.customTorBridges.trim(),
        )
        val compactJson = aetherCompactJson.encodeToString(AetherCompactV2.fromPayload(payload))
        val rawBytes = compactJson.encodeToByteArray()
        val plainB64 = Base64.UrlSafe.encode(rawBytes).trimEnd('=')
        val b64 = if (rawBytes.size > 110) {
            val zB64 = "z" + Base64.UrlSafe.encode(rawDeflate(rawBytes)).trimEnd('=')
            if (zB64.length < plainB64.length) zB64 else plainB64
        } else {
            plainB64
        }
        val autoLabel = name.trim().ifBlank {
            buildString {
                append("Aether")
                when {
                    payload.psiphonEnabled && payload.psiphonMode == PsiphonChainMode.STANDALONE_CDN -> append(" Akamai")
                    payload.torEnabled -> append(" Tor")
                    payload.protocol == AetherProtocol.WIREGUARD_OVER_MASQUE -> append(" DualHop")
                    else -> append(" ${payload.masqueTransport.name}")
                }
                if (payload.psiphonEnabled && payload.psiphonExitCountry.isNotBlank() && payload.psiphonExitCountry != "AUTO") {
                    append(" ${payload.psiphonExitCountry}")
                }
                if (payload.endpointIp.isNotBlank()) {
                    append(" ${payload.endpointIp}:${payload.endpointPort}")
                }
            }
        }
        val tag = runCatching { URLEncoder.encode(autoLabel, "UTF-8").replace("+", "%20") }.getOrDefault("Aether")
        return "aether://$b64#$tag"
    }

    @OptIn(ExperimentalEncodingApi::class)
    fun decodeAetherSharePayload(rawUri: String): AetherSharePayload? = runCatching {
        val trimmed = rawUri.trim()
        if (!trimmed.startsWith("aether://", ignoreCase = true)) return null
        val encoded = trimmed.substringAfter("://").substringBefore('#').substringBefore('?').trim()
        if (encoded.isEmpty() || encoded.length > 4096) return null
        val decoded = if (encoded.startsWith("z") && encoded.length > 2) {
            val body = encoded.substring(1)
            val padded = body + "=".repeat((4 - body.length % 4) % 4)
            val compressed = runCatching { Base64.UrlSafe.decode(padded) }.getOrNull() ?: return null
            val inflated = rawInflate(compressed) ?: return null
            inflated.toString(Charsets.UTF_8)
        } else {
            decodeBase64Safe(encoded) ?: return null
        }
        val trimmedJson = decoded.trim()
        if (!trimmedJson.startsWith("{")) return null
        val versionNum = runCatching {
            aetherCompactJson.parseToJsonElement(trimmedJson).jsonObject["v"]?.jsonPrimitive?.content?.toIntOrNull()
        }.getOrNull()
        if (versionNum == 2) {
            aetherCompactJson.decodeFromString<AetherCompactV2>(trimmedJson).toPayload()
        } else {
            aetherShareJson.decodeFromString<AetherSharePayload>(trimmedJson)
        }
    }.getOrNull()

    private fun parseAetherUri(raw: String, groupId: String, now: Long): ProxyProfile? = runCatching {
        val payload = decodeAetherSharePayload(raw) ?: return null
        val rawFrag = raw.substringAfter('#', "")
        val label = if (rawFrag.isNotBlank()) decodeUrl(rawFrag).trim().take(80) else ""
        val summaryTransport = when {
            payload.psiphonEnabled && payload.psiphonMode == PsiphonChainMode.STANDALONE_CDN -> "akamai"
            payload.torEnabled -> "tor"
            payload.protocol == AetherProtocol.WIREGUARD_OVER_MASQUE -> "warp-wg"
            else -> "masque-${payload.masqueTransport.name.lowercase()}"
        }
        val displayAddr = payload.endpointIp.trim().ifBlank {
            payload.psiphonCdnFrontingIps.substringBefore(',').trim()
                .ifBlank { if (payload.psiphonEnabled) "psiphon.${payload.psiphonExitCountry.lowercase()}" else "auto.aether.pnifox" }
        }
        val displayName = label.ifBlank {
            "Aether • $summaryTransport • ${payload.psiphonExitCountry}"
        }
        val canonicalRaw = raw.trim()
        val cfgHash = java.security.MessageDigest.getInstance("SHA-256")
            .digest(canonicalRaw.substringBefore('#').toByteArray(Charsets.UTF_8))
            .take(8)
            .joinToString("") { "%02x".format(it) }
        ProxyProfile(
            id = UUID.nameUUIDFromBytes("aether|$groupId|$cfgHash|$displayName".toByteArray()).toString(),
            groupId = groupId,
            name = displayName,
            protocol = ProxyProtocol.AETHER,
            address = displayAddr,
            port = payload.endpointPort.coerceIn(1, 65535),
            secret = "aether-$cfgHash",
            sni = payload.sni.trim().ifBlank { payload.psiphonCdnSniHostnames.substringBefore(',').trim() },
            transport = summaryTransport,
            pathOrServiceName = payload.psiphonExitCountry,
            tlsFingerprint = payload.tlsFingerprint.name.lowercase(),
            fragmentEnabled = payload.fragmentEnabled,
            rawUri = canonicalRaw,
            updatedAtEpochMs = now,
        )
    }.getOrNull()

    /**
     * Toggles Psiphon chaining and exit country directly on a saved `aether://` (MASQUE/WARP)
     * server profile while preserving 100% of its saved endpoint IP, port, SNI, transport,
     * fragment, noize, ECH, and fingerprint settings.
     */
    fun withUpdatedAetherPsiphonChain(
        profile: ProxyProfile,
        psiphonEnabled: Boolean,
        exitCountry: String = "AUTO",
        nowEpochMs: Long = System.currentTimeMillis(),
    ): ProxyProfile? {
        if (profile.protocol != ProxyProtocol.AETHER) return null
        val payload = decodeAetherSharePayload(profile.rawUri) ?: return null
        if (payload.psiphonMode.isStandalone) return null
        val cleanCountry = exitCountry.trim().uppercase().ifBlank { "AUTO" }
        val (baseAether, baseApp) = payload.applyTo(AetherSettings(), AppSettings())
        val nextAether = baseAether.copy(
            psiphonEnabled = psiphonEnabled,
            psiphonMode = if (psiphonEnabled) PsiphonChainMode.WARP_TO_PSIPHON else baseAether.psiphonMode,
            psiphonExitCountry = cleanCountry,
            torEnabled = if (psiphonEnabled) false else baseAether.torEnabled,
        )
        val nextPreset = when {
            psiphonEnabled -> OneTapPreset.WARP_TO_PSIPHON
            baseApp.activePreset == OneTapPreset.WARP_TO_PSIPHON -> when {
                nextAether.protocol == AetherProtocol.WIREGUARD_OVER_MASQUE -> OneTapPreset.WG_OVER_MASQUE
                nextAether.protocol == AetherProtocol.MASQUE_IN_MASQUE || nextAether.protocol == AetherProtocol.WARP_IN_WARP -> OneTapPreset.WARP_IN_WARP_UDP
                else -> OneTapPreset.WARP_FAST_MASQUE_H2
            }
            else -> baseApp.activePreset
        }
        val nextApp = baseApp.copy(
            activePreset = nextPreset,
            exitNode = if (psiphonEnabled) ExitNode.PSIPHON else ExitNode.DEFAULT,
        )
        val updatedRawUri = encodeAetherShareUri(
            aether = nextAether,
            app = nextApp,
            name = profile.name,
        )
        return profile.copy(
            rawUri = updatedRawUri,
            pathOrServiceName = if (psiphonEnabled) cleanCountry else "AUTO",
            updatedAtEpochMs = nowEpochMs,
        )
    }
}
