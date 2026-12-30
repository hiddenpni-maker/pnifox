package ir.pnifox.core.vpn

import ir.pnifox.core.model.AetherIdentityTarget
import ir.pnifox.core.model.AetherProtocol
import ir.pnifox.core.model.AetherSettings
import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.model.DnsTunnelMode
import ir.pnifox.core.model.DnsTunnelSettings
import ir.pnifox.core.model.ExitNode
import ir.pnifox.core.model.MasqueTransport
import ir.pnifox.core.model.OneTapPreset
import ir.pnifox.core.model.ParsedRuleKind
import ir.pnifox.core.model.PnifoxRulesetsCatalog
import ir.pnifox.core.model.PsiphonChainMode
import ir.pnifox.core.model.TransportMode
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Generates authentic CLI arguments verified against `patterniha/Aether/aether/src/cli.rs`
 * and `Mygod/dnstt/dnstt-client/main.go`.
 */
@Singleton
class AetherArgBuilder @Inject constructor() {

    fun buildRegisterArgs(
        target: AetherIdentityTarget,
        aether: AetherSettings,
        workDir: File,
    ): List<String> = buildList {
        val baseToml = File(workDir, "aether.toml").absolutePath
        add("--config")
        add(baseToml)
        add("--wg-config")
        add(File(workDir, "aether-wg.toml").absolutePath)
        add("--masque-config")
        add(File(workDir, "aether-masque.toml").absolutePath)

        add("--register")
        add(target.cliValue)

        if (aether.warpApiCustomAddress.isNotBlank()) {
            add("--api-address")
            add(aether.warpApiCustomAddress.trim())
        }
        if (aether.warpApiSni.isNotBlank()) {
            add("--api-sni")
            add(aether.warpApiSni.trim())
        }
        if (aether.warpApiPrimaryHost.isNotBlank()) {
            add("--api-host")
            add(aether.warpApiPrimaryHost.trim())
        }
        if (aether.warpApiUseFragment) {
            add("--fragment")
            add("--fragment-size")
            add(aether.fragmentSizeBytes.ifBlank { "8-16" })
            add("--fragment-delay")
            add(aether.fragmentDelayMs.ifBlank { "2-10" })
        }
        if (aether.warpApiUseEch) {
            add("--ech")
            add(aether.echBase64Override.trim().ifBlank { "auto" })
            if (aether.echDns.isNotBlank()) {
                add("--ech-dns")
                add(aether.echDns.trim())
            }
            if (aether.echDomain.isNotBlank()) {
                add("--ech-domain")
                add(aether.echDomain.trim())
            }
        }
        add("--log-level")
        add("info")
    }

    fun normalizeCliCsvTokens(raw: String): String = raw
        .split(',', ';', '\n', '\r', '\t', ' ')
        .map { it.trim() }
        .filter { it.isNotBlank() && !it.startsWith("#") }
        .distinct()
        .joinToString(",")

    fun isPsiphonActive(appSettings: AppSettings, aether: AetherSettings): Boolean =
        aether.psiphonEnabled ||
            appSettings.exitNode == ExitNode.PSIPHON ||
            appSettings.activePreset == OneTapPreset.WARP_TO_PSIPHON ||
            appSettings.activePreset == OneTapPreset.PSIPHON_AKAMAI_CDN

    fun effectivePsiphonMode(appSettings: AppSettings, aether: AetherSettings): PsiphonChainMode =
        if (appSettings.activePreset == OneTapPreset.PSIPHON_AKAMAI_CDN &&
            !aether.psiphonMode.isStandalone && !aether.psiphonMode.isReverse &&
            aether.psiphonMode != PsiphonChainMode.CDN_FRONTING
        ) {
            PsiphonChainMode.STANDALONE_CDN
        } else {
            aether.psiphonMode
        }

    fun isStandaloneCdnActive(appSettings: AppSettings, aether: AetherSettings): Boolean =
        isPsiphonActive(appSettings, aether) && effectivePsiphonMode(appSettings, aether).isStandalone

    /**
     * Strips any Psiphon, Tor, or CDN-fronting state carried over from the Unblock tab
     * so pure WARP Gaming / DNS Auto-Tunnel launches never mix into Psiphon/CDN.
     */
    fun isolatedWarpAetherSettings(
        base: AetherSettings,
        masqueTransport: MasqueTransport = base.masqueTransport,
        quicV2Enabled: Boolean = base.quicV2Enabled,
    ): AetherSettings = base.copy(
        protocol = AetherProtocol.MASQUE,
        masqueTransport = masqueTransport,
        quicV2Enabled = quicV2Enabled,
        psiphonEnabled = false,
        psiphonMode = PsiphonChainMode.WARP_TO_PSIPHON,
        psiphonCdnFrontingIps = "",
        psiphonCdnSniHostnames = "",
        psiphonCdnSets = "",
        torEnabled = false,
    )

    fun isTorActive(appSettings: AppSettings, aether: AetherSettings): Boolean =
        !isPsiphonActive(appSettings, aether) && (
            aether.torEnabled ||
                appSettings.exitNode == ExitNode.TOR ||
                appSettings.activePreset == OneTapPreset.WARP_TO_TOR
            )

    fun buildRunArgs(
        appSettings: AppSettings,
        aether: AetherSettings,
        nativeDir: String,
        workDir: File,
        psiphonServersDatPath: String? = null,
        routesFile: File? = null,
        exposeLocalHttpProxy: Boolean = false,
        forceFreshScan: Boolean = false,
        hasGlobalIpv6: Boolean = true,
    ): List<String> = buildList {
        add("--config")
        add(File(workDir, "aether.toml").absolutePath)
        add("--wg-config")
        add(File(workDir, "aether-wg.toml").absolutePath)
        add("--masque-config")
        add(File(workDir, "aether-masque.toml").absolutePath)

        val usePsiphon = isPsiphonActive(appSettings, aether)
        val useTor = isTorActive(appSettings, aether)

        // When chaining Tor or Psiphon, Aether itself listens on inner port and Tor/Psiphon
        // exposes the final SOCKS5 proxy directly on localSocksPort (127.0.0.1:10820 or 0.0.0.0 when allowLan=true).
        // When psiphonMode.isStandalone, Psiphon exposes localSocksPort directly without WARP outer hop.
        // When psiphonMode.isReverse, Psiphon listens on innerAetherBindPort and WARP dials through it to serve localSocksPort.
        val publicBindHost = if (appSettings.allowLan) "0.0.0.0" else "127.0.0.1"
        val enableHttpProxy = exposeLocalHttpProxy || appSettings.allowLan
        val effectivePsiphonMode = effectivePsiphonMode(appSettings, aether)
        val psiphonStandalone = usePsiphon && effectivePsiphonMode.isStandalone
        val psiphonReverse = usePsiphon && effectivePsiphonMode.isReverse
        if (usePsiphon) {
            when {
                psiphonStandalone -> {
                    add("--bind")
                    add("$publicBindHost:${aether.localSocksPort}")
                    add("--psiphon-only")
                    if (enableHttpProxy) {
                        add("--psiphon-http")
                        add("$publicBindHost:${appSettings.httpProxyPort}")
                    }
                }
                psiphonReverse -> {
                    add("--bind")
                    add("$publicBindHost:${aether.localSocksPort}")
                    if (enableHttpProxy) {
                        add("--http-proxy")
                        add("$publicBindHost:${appSettings.httpProxyPort}")
                    }
                    add("--psiphon-reverse")
                    add("--psiphon-bind")
                    add("127.0.0.1:${aether.innerAetherBindPort}")
                }
                else -> {
                    add("--bind")
                    add("127.0.0.1:${aether.innerAetherBindPort}")
                    add("--psiphon")
                    add("--psiphon-bind")
                    add("$publicBindHost:${aether.localSocksPort}")
                    if (enableHttpProxy) {
                        add("--psiphon-http")
                        add("$publicBindHost:${appSettings.httpProxyPort}")
                    }
                }
            }
            add("--psiphon-mode")
            add(effectivePsiphonMode.cliMode)
            add("--psiphon-dir")
            add(File(workDir, "psiphon-cache").absolutePath)
            val psiphonBin = listOf("psiphon-tunnel-core.exe", "psiphon-tunnel-core", "libpsiphon.so")
                .map { File(nativeDir, it) }
                .firstOrNull { it.exists() }
            if (psiphonBin != null) {
                add("--psiphon-bin")
                add(psiphonBin.absolutePath)
            }
            if (aether.psiphonUseBundledServersDat && !psiphonServersDatPath.isNullOrBlank() && File(psiphonServersDatPath).exists()) {
                add("--psiphon-server-entries")
                add(psiphonServersDatPath)
            }
            // Standalone Akamai/CDN auto-selects reachable CDN egresses (e.g. GB/US); passing
            // incompatible WARP exit codes like CA rejects valid CDN nodes and causes 90s timeouts.
            if (!psiphonStandalone && aether.psiphonExitCountry != "AUTO" && aether.psiphonExitCountry.isNotBlank()) {
                add("--psiphon-region")
                add(aether.psiphonExitCountry.trim())
            }
            if (psiphonStandalone || psiphonReverse || effectivePsiphonMode == PsiphonChainMode.CDN_FRONTING) {
                val cleanCdnIps = normalizeCliCsvTokens(aether.psiphonCdnFrontingIps)
                if (cleanCdnIps.isNotBlank()) {
                    add("--psiphon-cdn-ips")
                    add(cleanCdnIps)
                }
                val cleanCdnSni = normalizeCliCsvTokens(aether.psiphonCdnSniHostnames)
                if (cleanCdnSni.isNotBlank()) {
                    add("--psiphon-cdn-sni")
                    add(cleanCdnSni)
                }
                val explicitCdnSets = normalizeCliCsvTokens(aether.psiphonCdnSets)
                if (explicitCdnSets.isNotBlank()) {
                    add("--psiphon-cdn-sets")
                    add(explicitCdnSets)
                }
            }
        } else if (useTor) {
            add("--bind")
            add("127.0.0.1:${aether.innerAetherBindPort}")
            add("--tor")
            add("--tor-bind")
            add("$publicBindHost:${aether.localSocksPort}")
            if (enableHttpProxy) {
                add("--tor-http")
                add("$publicBindHost:${appSettings.httpProxyPort}")
            }
            add("--tor-dir")
            add(File(workDir, "tor-cache").absolutePath)
            val lyrebirdBin = listOf("lyrebird.exe", "lyrebird", "liblyrebird.so")
                .map { File(nativeDir, it) }
                .firstOrNull { it.exists() }
            if (lyrebirdBin != null) {
                add("--tor-pt")
                add("obfs4=${lyrebirdBin.absolutePath}")
            }
            if (aether.torUseBridgesImmediately) {
                add("--tor-bridges")
            }
            aether.customTorBridges.lineSequence()
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.startsWith("#") }
                .forEach { bridgeLine ->
                    add("--tor-bridge")
                    add(bridgeLine)
                }
        } else {
            add("--bind")
            add("$publicBindHost:${aether.localSocksPort}")
            if (enableHttpProxy) {
                add("--http-proxy")
                add("$publicBindHost:${appSettings.httpProxyPort}")
            }
        }

        if (psiphonStandalone) {
            add("--dns")
            add(appSettings.effectiveDnsIpFor(ir.pnifox.core.model.ActiveSectionEngine.AETHER))
            if (routesFile != null && routesFile.exists()) {
                add("--routes")
                add(routesFile.absolutePath)
            }
            add("--log-level")
            add("info")
            return@buildList
        }

        // Honor user-selected protocol & MASQUE transport directly so users can combine
        // Protocol + Transport + optional Psiphon/Tor chain without preset overrides fighting them.
        val effectiveProto = if (psiphonReverse) {
            AetherProtocol.MASQUE
        } else {
            aether.protocol
        }
        add(effectiveProto.cliFlag)

        val usesMasque = effectiveProto == AetherProtocol.MASQUE ||
            effectiveProto == AetherProtocol.MASQUE_IN_MASQUE ||
            effectiveProto == AetherProtocol.WIREGUARD_OVER_MASQUE

        if (usesMasque) {
            val transport = if (psiphonReverse) {
                MasqueTransport.HTTP2
            } else {
                aether.masqueTransport
            }
            add(transport.cliFlag)
        }

        val effectiveMasqueTransport = if (psiphonReverse) MasqueTransport.HTTP2 else aether.masqueTransport
        // Only force --peer when the user explicitly entered a manual endpointIp;
        // otherwise let Aether verify its own cached gateway and rescan automatically if it stalls.
        val manualIp = aether.endpointIp.trim()
        add("--ip")
        val wantsIpv6 = (!forceFreshScan && manualIp.contains(':')) ||
            (appSettings.ipv6Enabled && aether.ipVersion == ir.pnifox.core.model.IpVersionMode.V4) ||
            aether.ipVersion == ir.pnifox.core.model.IpVersionMode.V6 ||
            aether.ipVersion == ir.pnifox.core.model.IpVersionMode.BOTH
        val resolvedIpVersion = when {
            wantsIpv6 && !hasGlobalIpv6 -> "v4"
            !forceFreshScan && manualIp.contains(':') -> "v6"
            appSettings.ipv6Enabled && aether.ipVersion == ir.pnifox.core.model.IpVersionMode.V4 -> "both"
            else -> aether.ipVersion.cliValue
        }
        add(resolvedIpVersion)
        val rawCachedPort = aether.endpointPort
        val isH2Masque = usesMasque && effectiveMasqueTransport == MasqueTransport.HTTP2
        val isWgDirect = effectiveProto == AetherProtocol.WIREGUARD || effectiveProto == AetherProtocol.WARP_IN_WARP
        val isAutoCachedEndpoint = manualIp.isNotBlank() && manualIp == aether.lastScannedEndpointIp
        // HTTP/2 MASQUE only runs over TCP 443 (or 8443); never feed a cached H3/WG UDP port
        // (4443/8095/4500/500/1701/2408) into --peer / --h2-peer, which causes Connection refused (111).
        val h2PortIncompatible = isH2Masque && rawCachedPort !in setOf(443, 8443)
        // Cloudflare MASQUE edges (162.159.197.x / 162.159.198.x and ports 443/8443/4443/8095) do not accept
        // WireGuard UDP; force a fresh --scan when switching from an auto-cached MASQUE endpoint to WireGuard.
        val wgPortIncompatible = isWgDirect && (rawCachedPort in setOf(443, 8443, 4443, 8095, 8096, 8097) || rawCachedPort <= 0)
        val cachedIp = manualIp
        val wgIpIncompatible = isWgDirect && (cachedIp.startsWith("162.159.197.") || cachedIp.startsWith("162.159.198."))
        val cachedPort = when {
            isH2Masque && h2PortIncompatible -> 443
            usesMasque && (rawCachedPort in setOf(2408, 500, 1701, 4500) || rawCachedPort <= 0) -> 443
            wgPortIncompatible -> 2408
            else -> rawCachedPort.coerceIn(1, 65535)
        }
        val ipv6EndpointUnavailable = cachedIp.contains(':') && !hasGlobalIpv6
        val shouldScanFresh = forceFreshScan ||
            cachedIp.isBlank() ||
            ipv6EndpointUnavailable ||
            (isAutoCachedEndpoint && h2PortIncompatible) ||
            (isAutoCachedEndpoint && (wgPortIncompatible || wgIpIncompatible))
        if (shouldScanFresh) {
            add("--scan")
            add(aether.scanMode.cliValue)
            if (forceFreshScan) {
                add("--no-quick-reconnect")
            }
            if (usesMasque || isWgDirect) {
                add("--startup-secs")
                add("30")
            }
        } else {
            val cleanHost = cachedIp.removePrefix("[").removeSuffix("]")
            val peerSpec = if (cleanHost.contains(':')) "[$cleanHost]:$cachedPort" else "$cleanHost:$cachedPort"
            when (effectiveProto) {
                AetherProtocol.MASQUE -> {
                    add("--peer")
                    add(peerSpec)
                    if (effectiveMasqueTransport == MasqueTransport.HTTP2) {
                        add("--h2-peer")
                        add(peerSpec)
                    }
                }
                AetherProtocol.WIREGUARD -> {
                    add("--wg-peer")
                    add(peerSpec)
                }
                AetherProtocol.MASQUE_IN_MASQUE -> {
                    add("--mim-outer")
                    add(peerSpec)
                    if (effectiveMasqueTransport == MasqueTransport.HTTP2) {
                        add("--h2-peer")
                        add(peerSpec)
                    }
                    if (aether.innerEndpointPeer.isNotBlank()) {
                        add("--mim-inner")
                        add(aether.innerEndpointPeer.trim())
                    }
                }
                AetherProtocol.WARP_IN_WARP -> {
                    add("--wiw-outer")
                    add(peerSpec)
                    if (aether.innerEndpointPeer.isNotBlank()) {
                        add("--wiw-inner")
                        add(aether.innerEndpointPeer.trim())
                    }
                }
                AetherProtocol.WIREGUARD_OVER_MASQUE -> {
                    add("--peer")
                    add(peerSpec)
                    if (effectiveMasqueTransport == MasqueTransport.HTTP2) {
                        add("--h2-peer")
                        add(peerSpec)
                    }
                    if (aether.innerEndpointPeer.isNotBlank()) {
                        add("--gool-peer")
                        add(aether.innerEndpointPeer.trim())
                    }
                }
            }
        }

        if (usesMasque && aether.sni.isNotBlank()) {
            add("--masque-sni")
            add(aether.sni.trim())
        }

        // Aether v2.5.0: HTTP/3 QUIC Connection Migration foreign IP (--h3 --handshake-via <CC|proxy>)
        if (usesMasque && effectiveMasqueTransport == MasqueTransport.HTTP3 && aether.h3HandshakeVia.isNotBlank()) {
            add("--handshake-via")
            add(aether.h3HandshakeVia.trim())
        }

        // Aether v2.5.0: Gool NAT64 exit country selector (--gool --nat64 NL|GB|FI|US)
        if (effectiveProto == AetherProtocol.WIREGUARD_OVER_MASQUE && aether.goolNat64Country.isNotBlank()) {
            add("--nat64")
            add(aether.goolNat64Country.trim().uppercase())
        }

        val effectiveNoize = if (usesMasque) {
            when (aether.noizeProfile.cliValue.lowercase()) {
                "off" -> "off"
                "aggressive", "gfw" -> "gfw"
                else -> "firewall"
            }
        } else {
            aether.noizeProfile.cliValue
        }
        add("--noize")
        add(effectiveNoize)

        if (aether.fragmentEnabled) {
            add("--fragment")
            add("--fragment-size")
            add(aether.fragmentSizeBytes.ifBlank { "8-16" })
            add("--fragment-delay")
            add(aether.fragmentDelayMs.ifBlank { "2-10" })
        }

        if (aether.echEnabled) {
            add("--ech")
            add(aether.echBase64Override.trim().ifBlank { "auto" })
            if (aether.echDns.isNotBlank()) {
                add("--ech-dns")
                add(aether.echDns.trim())
            }
            if (aether.echDomain.isNotBlank()) {
                add("--ech-domain")
                add(aether.echDomain.trim())
            }
        }

        val aetherDns = appSettings.effectiveDnsIpFor(ir.pnifox.core.model.ActiveSectionEngine.AETHER)
        val hasAetherOverride = !appSettings.perEngineDnsOverrides[ir.pnifox.core.model.ActiveSectionEngine.AETHER.name].isNullOrBlank()
        if ((appSettings.localDns.isNotBlank() || hasAetherOverride) && aetherDns.isNotBlank()) {
            add("--dns")
            add(aetherDns)
        }

        if (routesFile != null && routesFile.exists()) {
            add("--routes")
            add(routesFile.absolutePath)
        }

        add("--log-level")
        add("info")
    }

    /**
     * Generates a `--routes` ruleset file (`[block]` and `[direct]` sections) supported by
     * `libaether.so`, covering Iran domain bypass, private LAN bypass, AdBlock, and custom rules.
     */
    fun buildRoutesFileContent(appSettings: AppSettings): String? {
        val blockLines = buildList {
            if (appSettings.blockAdsEnabled) {
                PnifoxRulesetsCatalog.adBlockKeywords.forEach { add("keyword:$it") }
                addAll(PnifoxRulesetsCatalog.adBlockDomains)
            }
            PnifoxRulesetsCatalog.parseCustomRules(appSettings.customBlockRules).forEach { entry ->
                add(formatAetherEntry(entry.kind, entry.value, entry.rawToken))
            }
        }.distinct()

        val directLines = buildList {
            if (appSettings.bypassPrivateLanEnabled) {
                add("private")
            }
            if (appSettings.bypassIranEnabled) {
                add("ir")
                add("regexp:\\.ir$")
                addAll(PnifoxRulesetsCatalog.iranPopularNonIrDomains)
            }
            PnifoxRulesetsCatalog.parseCustomRules(appSettings.customDirectRules).forEach { entry ->
                add(formatAetherEntry(entry.kind, entry.value, entry.rawToken))
            }
        }.distinct()

        if (blockLines.isEmpty() && directLines.isEmpty()) return null
        return buildString {
            if (blockLines.isNotEmpty()) {
                appendLine("[block]")
                blockLines.forEach(::appendLine)
            }
            if (directLines.isNotEmpty()) {
                if (blockLines.isNotEmpty()) appendLine()
                appendLine("[direct]")
                directLines.forEach(::appendLine)
            }
        }
    }

    private fun formatAetherEntry(kind: ParsedRuleKind, value: String, rawToken: String): String = when (kind) {
        ParsedRuleKind.IP_OR_CIDR -> value
        ParsedRuleKind.DOMAIN_EXACT -> "full:$value"
        ParsedRuleKind.DOMAIN_KEYWORD -> "keyword:$value"
        ParsedRuleKind.DOMAIN_REGEX -> "regexp:$value"
        ParsedRuleKind.DOMAIN_SUFFIX -> value
    }.ifBlank { rawToken }

    fun writeRoutesFileIfNeeded(appSettings: AppSettings, workDir: File): File? {
        val file = File(workDir, "aether-routes.txt")
        val content = buildRoutesFileContent(appSettings)
        if (content.isNullOrBlank()) {
            runCatching { if (file.exists()) file.delete() }
            return null
        }
        file.writeText(content)
        return file
    }

    /**
     * Resolves a plain IP address for `libaether.so --dns <list>` from a DNS preset or DoH/DoT URL.
     */
    fun extractAetherDnsServer(dns: DnsTunnelSettings): String {
        val raw = dns.resolverAddress.trim()
        val hostPart = raw
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("quic://")
            .removePrefix("tls://")
            .substringBefore('/')
            .substringBefore(':')
            .trim()
        val ipv4 = Regex("""^\d{1,3}(?:\.\d{1,3}){3}$""")
        if (ipv4.matches(hostPart)) return hostPart
        return when {
            hostPart.contains("google", ignoreCase = true) -> "8.8.8.8"
            hostPart.contains("adguard", ignoreCase = true) -> "94.140.14.14"
            hostPart.contains("quad9", ignoreCase = true) -> "9.9.9.9"
            hostPart.contains("mullvad", ignoreCase = true) -> "194.242.2.2"
            hostPart.contains("shecan", ignoreCase = true) -> "178.22.122.100"
            hostPart.contains("403", ignoreCase = true) || hostPart.contains("electro", ignoreCase = true) -> "78.157.42.100"
            else -> "1.1.1.1"
        }
    }

    fun buildDnsttArgs(
        dns: DnsTunnelSettings,
        localSocksPort: Int = 10820,
        bindHost: String = "127.0.0.1",
    ): List<String> = buildList {
        val addr = dns.resolverAddress.trim()
        when (dns.mode) {
            DnsTunnelMode.DOH -> {
                add("-doh")
                add(if (addr.startsWith("http")) addr else "https://$addr/dns-query")
            }
            DnsTunnelMode.DOT, DnsTunnelMode.PDOQ -> {
                add("-dot")
                add(addr.removePrefix("quic://").removePrefix("tls://").removePrefix("https://"))
            }
            DnsTunnelMode.UDP, DnsTunnelMode.SUPER_DNS, DnsTunnelMode.FAST_DNS -> {
                add("-udp")
                val udpAddr = when {
                    addr.startsWith("[") && addr.contains("]:") -> addr
                    addr.startsWith("[") && addr.endsWith("]") -> "$addr:53"
                    addr.count { it == ':' } > 1 -> "[$addr]:53"
                    addr.contains(':') -> addr
                    else -> "$addr:53"
                }
                add(udpAddr)
            }
        }
        if (dns.publicKeyHex.isNotBlank()) {
            add("-pubkey")
            add(dns.publicKeyHex.trim())
        }
        add(dns.nameserver.trim())
        add("$bindHost:$localSocksPort")
    }

    fun formatCommandPreview(
        appSettings: AppSettings,
        aether: AetherSettings,
        psiphonServersDatPath: String? = null,
    ): String {
        val dummyDir = File("/data/local/aether")
        val args = buildRunArgs(appSettings, aether, "/data/app/lib/arm64", dummyDir, psiphonServersDatPath)
        return buildString {
            append("libaether.so")
            for (token in args) {
                append(' ')
                if (token.any { it.isWhitespace() || it == '=' }) append('"').append(token).append('"')
                else append(token)
            }
        }
    }

    companion object {
        /**
         * Returns true when this host has at least one UP, non-loopback global unicast IPv6
         * address (`2000::/3`). Prevents passing `--ip v6` to Aether on IPv4-only ISPs, which
         * otherwise loops forever with "host has no IPv6 route".
         */
        fun hasRoutableGlobalIpv6(): Boolean = runCatching {
            val ifaces = java.net.NetworkInterface.getNetworkInterfaces() ?: return@runCatching false
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is java.net.Inet6Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress && !addr.isSiteLocalAddress) {
                        val b0 = addr.address.firstOrNull()?.toInt()?.and(0xFF) ?: 0
                        if ((b0 and 0xE0) == 0x20) return@runCatching true
                    }
                }
            }
            false
        }.getOrDefault(false)
    }
}
