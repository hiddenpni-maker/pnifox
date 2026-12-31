package ir.pnifox.desktop.core

import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.model.IranPresetsCatalog
import ir.pnifox.core.model.ParsedRuleKind
import ir.pnifox.core.model.PnifoxRulesetsCatalog
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Generates Windows `sing-box` 1.14+ configurations for both:
 * 1. Full VPN / Wintun Layer-3 TUN (`buildTunBridgeConfig`)
 * 2. Local System Proxy Dual-Stack Gateway (`buildSystemGatewayConfig`)
 * Both expose authenticated local Controller API (`/traffic`) on `127.0.0.1:clashApiPort` so download/upload
 * speeds, totals, AdBlock, and Iran whitelist rulesets work identically across all engines & modes.
 */
object WindowsTunConfigBuilder {

    fun buildTunBridgeConfig(
        appSettings: AppSettings,
        socksPort: Int = 10818,
        clashApiPort: Int = 19090,
        clashSecret: String = "",
        bypassTargetIps: List<String> = emptyList(),
        dnsChangerOnly: Boolean = false,
        overrideResolver: String? = null,
        secondaryOverrideResolver: String? = null,
        rejectQuic: Boolean = false,
    ): String {
        val excludeCidrs = linkedSetOf<String>()
        if (appSettings.bypassPrivateLanEnabled) {
            excludeCidrs += listOf(
                "10.0.0.0/8",
                "172.16.0.0/12",
                "192.168.0.0/16",
                "169.254.0.0/16",
            )
            if (appSettings.ipv6Enabled) {
                // Exclude link-local and ULA ranges except fdfe::/16 (used by pnifox-tun IPv6 address)
                excludeCidrs += listOf(
                    "fe80::/10",
                    "fc00::/8",
                    "fd00::/9",
                    "fd80::/10",
                    "fdc0::/11",
                    "fde0::/12",
                    "fdf0::/13",
                    "fdf8::/14",
                    "fdfc::/15",
                    "fdff::/16",
                )
            }
        }
        // Always exclude Cloudflare WARP/MASQUE tunnel endpoint prefixes from WinTUN's /1 split routes
        // so pnifox-core / aether QUIC UDP sockets stay pinned directly to the physical NIC and never
        // get hijacked or re-NATted when pnifox-tun activates.
        excludeCidrs += listOf(
            "162.159.192.0/20",
            "188.114.96.0/21",
        )
        val ipv4Regex = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
        val ipv6Regex = Regex("""^[0-9a-fA-F:]+(%[^/\s]+)?$""")
        bypassTargetIps.map { raw ->
            val t = raw.trim()
            when {
                t.startsWith("[") -> t.substringAfter("[").substringBefore("]")
                t.count { it == ':' } == 1 -> t.substringBefore(':')
                else -> t
            }
        }.forEach { ip ->
            when {
                ipv4Regex.matches(ip) -> excludeCidrs += "$ip/32"
                ip.contains(':') && ipv6Regex.matches(ip) ->
                    excludeCidrs += "${ip.substringBefore('%')}/128"
            }
        }

        val routeRules = buildRouteRules(appSettings, bypassTargetIps, isTunMode = true, rejectQuic = rejectQuic)
        val inbounds = buildJsonArray {
            add(
                buildJsonObject {
                    put("type", "tun")
                    put("tag", "tun-in")
                    put("interface_name", "pnifox-tun")
                    putJsonArray("address") {
                        // Use RFC 2544 benchmarking /30 outside 172.16.0.0/12 so private LAN bypass never excludes TUN
                        add(JsonPrimitive("198.18.0.1/30"))
                        if (appSettings.ipv6Enabled) {
                            add(JsonPrimitive("fdfe:dcba:9876::1/126"))
                        }
                    }
                    put("mtu", appSettings.mtu.coerceIn(1280, 1500))
                    put("auto_route", true)
                    // strict_route=true makes unsupported IPv6 immediately Network Unreachable on Windows
                    // (zero IPv6 leak AND avoids sing-box#4507 TCP RST hang when IPv6 is not tunneled)
                    // and blocks port-53 DNS leaks outside pnifox-tun.
                    put("strict_route", true)
                    put("stack", "mixed")
                    // Split default routes (/1 > /0) so Windows Ethernet/Wi-Fi default route can never
                    // hijack public traffic outside pnifox-tun. Only attach IPv6 prefixes when ipv6Enabled.
                    putJsonArray("route_address") {
                        add(JsonPrimitive("0.0.0.0/1"))
                        add(JsonPrimitive("128.0.0.0/1"))
                        // Always capture public IPv6 into TUN so when ipv6Enabled=false the reject rule blocks direct ISP leaks.
                        add(JsonPrimitive("::/1"))
                        add(JsonPrimitive("8000::/1"))
                    }
                    if (excludeCidrs.isNotEmpty()) {
                        putJsonArray("route_exclude_address") {
                            excludeCidrs.forEach { add(JsonPrimitive(it)) }
                        }
                    }
                },
            )
        }
        return assembleConfig(
            appSettings = appSettings,
            upstreamSocksPort = socksPort,
            clashApiPort = clashApiPort,
            clashSecret = clashSecret,
            inbounds = inbounds,
            routeRules = routeRules,
            isTunMode = true,
            dnsChangerOnly = dnsChangerOnly,
            overrideResolver = overrideResolver,
            secondaryOverrideResolver = secondaryOverrideResolver,
        )
    }

    fun buildSystemGatewayConfig(
        appSettings: AppSettings,
        socksListenPort: Int = 10820,
        httpListenPort: Int = 10821,
        upstreamSocksPort: Int = 10818,
        clashApiPort: Int = 19090,
        clashSecret: String = "",
        bypassTargetIps: List<String> = emptyList(),
        dnsChangerOnly: Boolean = false,
        overrideResolver: String? = null,
        secondaryOverrideResolver: String? = null,
    ): String {
        val listenAddr = if (appSettings.allowLan) "0.0.0.0" else "127.0.0.1"
        val safeHttpPort = if (httpListenPort == socksListenPort) socksListenPort + 1 else httpListenPort
        val routeRules = buildRouteRules(appSettings, bypassTargetIps, isTunMode = false)
        val inbounds = buildJsonArray {
            add(
                buildJsonObject {
                    put("type", "socks")
                    put("tag", "socks-in")
                    put("listen", listenAddr)
                    put("listen_port", socksListenPort)
                },
            )
            add(
                buildJsonObject {
                    put("type", "http")
                    put("tag", "http-in")
                    put("listen", listenAddr)
                    put("listen_port", safeHttpPort)
                },
            )
        }
        return assembleConfig(
            appSettings = appSettings,
            upstreamSocksPort = upstreamSocksPort,
            clashApiPort = clashApiPort,
            clashSecret = clashSecret,
            inbounds = inbounds,
            routeRules = routeRules,
            isTunMode = false,
            dnsChangerOnly = dnsChangerOnly,
            overrideResolver = overrideResolver,
            secondaryOverrideResolver = secondaryOverrideResolver,
        )
    }

    private fun assembleConfig(
        appSettings: AppSettings,
        upstreamSocksPort: Int,
        clashApiPort: Int,
        clashSecret: String,
        inbounds: JsonArray,
        routeRules: List<JsonObject>,
        isTunMode: Boolean,
        dnsChangerOnly: Boolean = false,
        overrideResolver: String? = null,
        secondaryOverrideResolver: String? = null,
    ): String {
        val rawPrimary = overrideResolver?.ifBlank { null } ?: appSettings.localDns
        val sanitizedPrimary = if (rawPrimary.trim().equals("quic", ignoreCase = true)) {
            "10.202.10.10"
        } else {
            rawPrimary
        }
        val resolvedDns = buildSingBoxDnsServer(
            raw = sanitizedPrimary,
            detourTag = if (dnsChangerOnly) null else "socks-out",
        )
        val perAppProcs = if (isTunMode && !dnsChangerOnly && appSettings.perAppProxyEnabled) {
            appSettings.perAppPackages
                .map { it.trim().trim('"', '\'').trim() }
                .filter { it.isNotBlank() }
                .distinct()
        } else {
            emptyList()
        }
        val perAppSplit = splitPerAppEntries(perAppProcs)
        val perAppWhitelistActive = perAppSplit.isNotEmpty() && appSettings.perAppWhitelistMode
        val dnsRules = buildDnsRules(
            appSettings = appSettings,
            dnsChangerOnly = dnsChangerOnly,
            perAppSplit = perAppSplit,
            perAppWhitelistActive = perAppWhitelistActive,
        )
        val root = buildJsonObject {
            putJsonObject("log") {
                put("level", "warn")
            }
            putJsonObject("experimental") {
                putJsonObject("clash_api") {
                    put("external_controller", "127.0.0.1:$clashApiPort")
                    if (clashSecret.isNotBlank()) {
                        put("secret", clashSecret)
                    }
                }
            }
            putJsonObject("dns") {
                val rawFallback = if (dnsChangerOnly && !secondaryOverrideResolver.isNullOrBlank()) {
                    secondaryOverrideResolver
                } else {
                    appSettings.antiSanctionDns
                }
                val fallbackDirectIp = IranPresetsCatalog.sanitizeGamingDnsIp(rawFallback, fallback = "178.22.122.100")
                putJsonArray("servers") {
                    add(resolvedDns)
                    add(
                        buildJsonObject {
                            put("tag", "dns-direct")
                            put("type", "udp")
                            put("server", fallbackDirectIp)
                        },
                    )
                }
                if (dnsRules.isNotEmpty()) {
                    put("rules", JsonArray(dnsRules))
                }
                if (!dnsChangerOnly && !appSettings.ipv6Enabled) {
                    put("strategy", "ipv4_only")
                }
                put("final", if (perAppWhitelistActive) "dns-direct" else "dns-remote")
            }
            put("inbounds", inbounds)
            putJsonArray("outbounds") {
                add(
                    buildJsonObject {
                        put("type", "socks")
                        put("tag", "socks-out")
                        put("server", "127.0.0.1")
                        put("server_port", upstreamSocksPort)
                    },
                )
                add(
                    buildJsonObject {
                        put("type", "direct")
                        put("tag", "direct")
                    },
                )
            }
            putJsonObject("route") {
                if (isTunMode) {
                    put("auto_detect_interface", true)
                }
                put("default_domain_resolver", "dns-direct")
                val finalRules = buildList {
                    addAll(routeRules)
                    val perAppOutbound = if (appSettings.perAppWhitelistMode) "socks-out" else "direct"
                    if (perAppSplit.names.isNotEmpty()) {
                        add(
                            buildJsonObject {
                                putJsonArray("process_name") {
                                    perAppSplit.names.forEach { add(JsonPrimitive(it)) }
                                }
                                put("action", "route")
                                put("outbound", perAppOutbound)
                            },
                        )
                    }
                    if (perAppSplit.paths.isNotEmpty()) {
                        add(
                            buildJsonObject {
                                putJsonArray("process_path") {
                                    perAppSplit.paths.forEach { add(JsonPrimitive(it)) }
                                }
                                put("action", "route")
                                put("outbound", perAppOutbound)
                            },
                        )
                    }
                    if (perAppSplit.dirRegexes.isNotEmpty()) {
                        add(
                            buildJsonObject {
                                putJsonArray("process_path_regex") {
                                    perAppSplit.dirRegexes.forEach { add(JsonPrimitive(it)) }
                                }
                                put("action", "route")
                                put("outbound", perAppOutbound)
                            },
                        )
                    }
                }
                put("rules", JsonArray(finalRules))
                put("final", if (dnsChangerOnly || perAppWhitelistActive) "direct" else "socks-out")
            }
        }
        return root.toString()
    }

    private data class PerAppSplit(
        val names: List<String>,
        val paths: List<String>,
        val dirRegexes: List<String>,
    ) {
        fun isNotEmpty(): Boolean = names.isNotEmpty() || paths.isNotEmpty() || dirRegexes.isNotEmpty()
    }

    private fun splitPerAppEntries(rawEntries: List<String>): PerAppSplit {
        val names = linkedSetOf<String>()
        val paths = linkedSetOf<String>()
        val dirRegexes = linkedSetOf<String>()
        val genericParentDirs = setOf(
            "c:", "c:\\", "c:\\windows", "c:\\windows\\system32", "c:\\windows\\syswow64",
            "c:\\program files", "c:\\program files (x86)", "c:\\users",
            "/", "/bin", "/sbin", "/usr", "/usr/bin", "/usr/local/bin", "/opt",
        )
        for (raw in rawEntries) {
            val clean = raw.trim().trim('"', '\'').trim()
            if (clean.isBlank()) continue
            val hasSep = clean.contains('\\') || clean.contains('/')
            if (!hasSep) {
                names += clean
            } else {
                paths += clean
                val sepIdx = maxOf(clean.lastIndexOf('\\'), clean.lastIndexOf('/'))
                if (sepIdx > 0) {
                    val parent = clean.substring(0, sepIdx).trimEnd('\\', '/')
                    val parentLower = parent.lowercase()
                    val sep = if (clean.contains('\\')) '\\' else '/'
                    if (parent.isNotBlank() && parentLower !in genericParentDirs && !parentLower.endsWith("\\appdata\\local\\programs")) {
                        val escaped = (parent + sep).replace(Regex("""([\\.^$|?*+()\[\]{}])""")) { "\\${it.value}" }
                        dirRegexes += "(?i)^$escaped.*"
                    }
                }
            }
        }
        return PerAppSplit(names.toList(), paths.toList(), dirRegexes.toList())
    }

    private fun buildDnsRules(
        appSettings: AppSettings,
        dnsChangerOnly: Boolean,
        perAppSplit: PerAppSplit,
        perAppWhitelistActive: Boolean,
    ): List<JsonObject> {
        if (dnsChangerOnly) return emptyList()
        val rules = mutableListOf<JsonObject>()
        if (!appSettings.ipv6Enabled) {
            rules += buildJsonObject {
                putJsonArray("query_type") { add(JsonPrimitive("AAAA")) }
                put("action", "predefined")
                put("rcode", "NOERROR")
            }
        }
        if (appSettings.bypassIranEnabled || appSettings.customDirectRules.isNotBlank()) {
            val suffixes = mutableListOf<String>()
            val exact = mutableListOf<String>()
            val keywords = mutableListOf<String>()
            val regexes = mutableListOf<String>()
            if (appSettings.bypassIranEnabled) {
                suffixes += ".ir"
                suffixes += PnifoxRulesetsCatalog.iranPopularNonIrDomains
            }
            PnifoxRulesetsCatalog.parseCustomRules(appSettings.customDirectRules).forEach { entry ->
                when (entry.kind) {
                    ParsedRuleKind.DOMAIN_SUFFIX -> suffixes += entry.value
                    ParsedRuleKind.DOMAIN_EXACT -> exact += entry.value
                    ParsedRuleKind.DOMAIN_KEYWORD -> keywords += entry.value
                    ParsedRuleKind.DOMAIN_REGEX -> regexes += entry.value
                    ParsedRuleKind.IP_OR_CIDR -> Unit
                }
            }
            // Emit separate rule objects per match field — in sing-box, multiple fields in one rule are ANDed!
            if (suffixes.isNotEmpty()) {
                rules += buildJsonObject {
                    putJsonArray("domain_suffix") { suffixes.distinct().forEach { add(JsonPrimitive(it)) } }
                    put("action", "route")
                    put("server", "dns-direct")
                }
            }
            if (exact.isNotEmpty()) {
                rules += buildJsonObject {
                    putJsonArray("domain") { exact.distinct().forEach { add(JsonPrimitive(it)) } }
                    put("action", "route")
                    put("server", "dns-direct")
                }
            }
            if (keywords.isNotEmpty()) {
                rules += buildJsonObject {
                    putJsonArray("domain_keyword") { keywords.distinct().forEach { add(JsonPrimitive(it)) } }
                    put("action", "route")
                    put("server", "dns-direct")
                }
            }
            if (regexes.isNotEmpty()) {
                rules += buildJsonObject {
                    putJsonArray("domain_regex") { regexes.distinct().forEach { add(JsonPrimitive(it)) } }
                    put("action", "route")
                    put("server", "dns-direct")
                }
            }
        }
        val perAppDnsServer = if (perAppWhitelistActive) "dns-remote" else "dns-direct"
        if (perAppSplit.names.isNotEmpty()) {
            rules += buildJsonObject {
                putJsonArray("process_name") {
                    perAppSplit.names.forEach { add(JsonPrimitive(it)) }
                }
                put("action", "route")
                put("server", perAppDnsServer)
            }
        }
        if (perAppSplit.paths.isNotEmpty()) {
            rules += buildJsonObject {
                putJsonArray("process_path") {
                    perAppSplit.paths.forEach { add(JsonPrimitive(it)) }
                }
                put("action", "route")
                put("server", perAppDnsServer)
            }
        }
        if (perAppSplit.dirRegexes.isNotEmpty()) {
            rules += buildJsonObject {
                putJsonArray("process_path_regex") {
                    perAppSplit.dirRegexes.forEach { add(JsonPrimitive(it)) }
                }
                put("action", "route")
                put("server", perAppDnsServer)
            }
        }
        // On Windows, app DNS queries go through Windows DNS Client (svchost.exe);
        // on Linux, through systemd-resolved / dnsmasq.
        // In Allow-Only mode, route their non-Iranian DNS queries to dns-remote
        // so tunneled apps (Electron/IDEs/browsers) don't receive poisoned 10.10.34.x IPs.
        if (perAppWhitelistActive) {
            rules += buildJsonObject {
                putJsonArray("process_name") {
                    add(JsonPrimitive("svchost.exe"))
                    add(JsonPrimitive("systemd-resolved"))
                    add(JsonPrimitive("dnsmasq"))
                }
                put("action", "route")
                put("server", "dns-remote")
            }
        }
        return rules
    }

    private fun buildSingBoxDnsServer(raw: String, detourTag: String?): JsonObject {
        val clean = raw.trim().ifBlank { "1.1.1.1" }
        var dohPath: String? = null
        fun splitHostPortSafe(raw: String, defaultPort: Int): Pair<String, Int> {
            val s = raw.trim()
            if (s.startsWith('[') && s.contains(']')) {
                val h = s.substringAfter('[').substringBefore(']')
                val p = s.substringAfter(']').removePrefix(":").toIntOrNull()?.takeIf { it in 1..65535 } ?: defaultPort
                return h to p
            }
            if (s.count { it == ':' } > 1) {
                return s to defaultPort
            }
            return s.substringBefore(':') to (s.substringAfter(':', "").toIntOrNull()?.takeIf { it in 1..65535 } ?: defaultPort)
        }
        val (type, host, port) = when {
            clean.startsWith("https://", ignoreCase = true) -> {
                val uri = runCatching { java.net.URI(clean) }.getOrNull()
                val rawHost = uri?.host?.removePrefix("[")?.removeSuffix("]")?.takeIf { it.isNotBlank() }
                    ?: splitHostPortSafe(clean.removePrefix("https://").substringBefore('/'), 443).first
                val rawPort = uri?.port?.takeIf { it in 1..65535 }
                    ?: splitHostPortSafe(clean.removePrefix("https://").substringBefore('/'), 443).second
                dohPath = uri?.rawPath?.takeIf { it.isNotBlank() && it != "/" }
                Triple("https", rawHost, rawPort)
            }
            clean.startsWith("quic://", ignoreCase = true) -> {
                val (h, p) = splitHostPortSafe(clean.removePrefix("quic://").substringBefore('/'), 853)
                Triple("quic", h, p)
            }
            clean.startsWith("tls://", ignoreCase = true) -> {
                val (h, p) = splitHostPortSafe(clean.removePrefix("tls://").substringBefore('/'), 853)
                Triple("tls", h, p)
            }
            else -> {
                val (rawHost, rawPort) = splitHostPortSafe(clean, 53)
                // OpenRung & many volunteer relays block outbound port 53 (both UDP & TCP).
                // Auto-upgrade IP-literal DoH resolvers (1.1.1.1 / 8.8.8.8 / 9.9.9.9) to HTTPS/443
                // when routed through socks-out so DNS never times out on port 53.
                if (detourTag != null && rawPort == 53 && rawHost in setOf(
                        "1.1.1.1", "1.0.0.1",
                        "8.8.8.8", "8.8.4.4",
                        "9.9.9.9", "149.112.112.112",
                        "94.140.14.14", "94.140.15.15",
                        "208.67.222.222", "208.67.220.220",
                        "76.76.2.0", "76.76.10.0",
                        "45.90.28.0", "45.90.30.0",
                        "194.242.2.2",
                    )
                ) {
                    dohPath = "/dns-query"
                    Triple("https", rawHost, 443)
                } else {
                    Triple(if (detourTag != null) "tcp" else "udp", rawHost, rawPort)
                }
            }
        }
        val isIpLiteral = Regex("""^\d{1,3}(\.\d{1,3}){3}$""").matches(host) || host.contains(':')
        return buildJsonObject {
            put("tag", "dns-remote")
            put("type", type)
            put("server", host)
            if (port != 53 && (type == "udp" || type == "tcp")) put("server_port", port)
            if (port != 443 && type == "https") put("server_port", port)
            if (port != 853 && (type == "tls" || type == "quic")) put("server_port", port)
            if (!dohPath.isNullOrBlank() && type == "https") put("path", dohPath)
            if (!isIpLiteral && (type == "https" || type == "tls" || type == "quic")) {
                put("domain_resolver", "dns-direct")
            }
            if (detourTag != null) put("detour", detourTag)
        }
    }

    private fun buildRouteRules(
        appSettings: AppSettings,
        bypassTargetIps: List<String>,
        isTunMode: Boolean,
        rejectQuic: Boolean = false,
    ): List<JsonObject> {
        val rules = mutableListOf<JsonObject>()

        // CRITICAL: Bypass local core daemons & JVM process BEFORE sniff and hijack-dns so their own
        // upstream sockets never loop back into WinTUN AND never pay the 300ms sniff timeout!
        val processBypass = listOf(
            "aether.exe",
            "xray.exe",
            "sing-box.exe",
            "pnisingbox.exe",
            "mhrv-rs.exe",
            "mhr-tunnel.exe",
            "dnstt-client.exe",
            "tor.exe",
            "psiphon-tunnel-core.exe",
            "firefox-vpn-core.exe",
            "pnifox-core.exe",
            "openrung-bridge.exe",
            "proton-bridge.exe",
            "opera-proxy.exe",
            "lyrebird.exe",
            "pnifox.exe",
            "aether",
            "xray",
            "sing-box",
            "pnisingbox",
            "mhrv-rs",
            "mhr-tunnel",
            "dnstt-client",
            "tor",
            "psiphon-tunnel-core",
            "psiphon-tunnel-",
            "firefox-vpn-core",
            "firefox-vpn-cor",
            "pnifox-core",
            "openrung-bridge",
            "proton-bridge",
            "opera-proxy",
            "lyrebird",
            "pnifox",
        )
        rules += buildJsonObject {
            putJsonArray("process_name") { processBypass.forEach { add(JsonPrimitive(it)) } }
            put("action", "route")
            put("outbound", "direct")
        }
        // Bypass only PNIFOX's own JVM executable path (not every unrelated Java IDE/game on the machine).
        val selfExePath = runCatching { ProcessHandle.current().info().command().orElse("") }.getOrDefault("")
        if (selfExePath.isNotBlank()) {
            rules += buildJsonObject {
                putJsonArray("process_path") { add(JsonPrimitive(selfExePath)) }
                put("action", "route")
                put("outbound", "direct")
            }
        }
        rules += buildJsonObject { put("action", "sniff") }

        if (isTunMode) {
            rules += buildJsonObject { put("protocol", "dns"); put("action", "hijack-dns") }
            if (rejectQuic) {
                rules += buildJsonObject { put("protocol", "quic"); put("action", "reject") }
                rules += buildJsonObject {
                    put("network", "udp")
                    putJsonArray("ip_cidr") {
                        add(JsonPrimitive("8.8.8.8/32"))
                        add(JsonPrimitive("8.8.4.4/32"))
                        add(JsonPrimitive("1.1.1.1/32"))
                        add(JsonPrimitive("1.0.0.1/32"))
                        add(JsonPrimitive("9.9.9.9/32"))
                    }
                    putJsonArray("port") {
                        add(JsonPrimitive(443))
                        add(JsonPrimitive(853))
                    }
                    put("action", "reject")
                }
            }
            // When IPv6 tunneling is disabled, reject public IPv6 inside TUN so it never leaks direct
            // and apps immediately fall back to tunneled IPv4.
            if (!appSettings.ipv6Enabled) {
                rules += buildJsonObject {
                    putJsonArray("ip_cidr") {
                        add(JsonPrimitive("::/1"))
                        add(JsonPrimitive("8000::/1"))
                    }
                    put("action", "reject")
                }
            }
        }

        val ipv4Regex = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
        val ipv6Regex = Regex("""^[0-9a-fA-F:]+(%[^/\s]+)?$""")
        val directHosts = mutableListOf<String>()
        val directCidrs = mutableListOf<String>()
        bypassTargetIps.map { raw ->
            val t = raw.trim()
            when {
                t.startsWith("[") -> t.substringAfter("[").substringBefore("]")
                t.count { it == ':' } == 1 -> t.substringBefore(':')
                else -> t
            }
        }.filter { it.isNotBlank() }.forEach { target ->
            when {
                ipv4Regex.matches(target) -> directCidrs += "$target/32"
                target.contains(':') && ipv6Regex.matches(target) -> directCidrs += "${target.substringBefore('%')}/128"
                else -> directHosts += target
            }
        }
        // Emit separate rule objects for ip_cidr and domain_suffix (sing-box ANDs fields in one rule!)
        if (directCidrs.isNotEmpty()) {
            rules += buildJsonObject {
                putJsonArray("ip_cidr") { directCidrs.distinct().forEach { add(JsonPrimitive(it)) } }
                put("action", "route")
                put("outbound", "direct")
            }
        }
        if (directHosts.isNotEmpty()) {
            rules += buildJsonObject {
                putJsonArray("domain_suffix") { directHosts.distinct().forEach { add(JsonPrimitive(it)) } }
                put("action", "route")
                put("outbound", "direct")
            }
        }

        fun normalizeCidr(raw: String): String = when {
            raw.contains('/') -> raw
            raw.contains(':') -> "$raw/128"
            else -> "$raw/32"
        }

        fun appendActionRules(
            suffixes: List<String>,
            exact: List<String>,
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
            addRule("domain_suffix", suffixes)
            addRule("domain", exact)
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
                    ParsedRuleKind.IP_OR_CIDR -> cidrs += normalizeCidr(entry.value)
                }
            }
            appendActionRules(suffixes, exact, keywords, regexes, cidrs, action = "reject")
        }

        val customDirect = PnifoxRulesetsCatalog.parseCustomRules(appSettings.customDirectRules)
        if (appSettings.bypassIranEnabled || appSettings.bypassPrivateLanEnabled || customDirect.isNotEmpty()) {
            val suffixes = mutableListOf<String>()
            val exact = mutableListOf<String>()
            val keywords = mutableListOf<String>()
            val regexes = mutableListOf<String>()
            val cidrs = mutableListOf<String>()
            if (appSettings.bypassIranEnabled) {
                suffixes += "ir"
                suffixes += PnifoxRulesetsCatalog.iranPopularNonIrDomains
            }
            customDirect.forEach { entry ->
                when (entry.kind) {
                    ParsedRuleKind.DOMAIN_SUFFIX -> suffixes += entry.value
                    ParsedRuleKind.DOMAIN_EXACT -> exact += entry.value
                    ParsedRuleKind.DOMAIN_KEYWORD -> keywords += entry.value
                    ParsedRuleKind.DOMAIN_REGEX -> regexes += entry.value
                    ParsedRuleKind.IP_OR_CIDR -> cidrs += normalizeCidr(entry.value)
                }
            }
            appendActionRules(suffixes, exact, keywords, regexes, cidrs, action = "route", outbound = "direct")
            if (appSettings.bypassPrivateLanEnabled) {
                rules += buildJsonObject {
                    put("ip_is_private", true)
                    put("action", "route")
                    put("outbound", "direct")
                }
            }
        }
        return rules
    }
}
