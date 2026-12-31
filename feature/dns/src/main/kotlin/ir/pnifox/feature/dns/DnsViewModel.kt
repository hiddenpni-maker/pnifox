package ir.pnifox.feature.dns

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ir.pnifox.core.database.PreferencesRepository
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.model.DnsEngineType
import ir.pnifox.core.model.DnsInnerProtocol
import ir.pnifox.core.model.DnsResolverPreset
import ir.pnifox.core.model.DnsTunnelMode
import ir.pnifox.core.model.DnsTunnelSettings
import ir.pnifox.core.model.IranPresetsCatalog
import ir.pnifox.core.model.LogEntry
import ir.pnifox.core.model.LogLevel
import ir.pnifox.core.model.TelegramProxyEntry
import ir.pnifox.core.model.TunnelState
import ir.pnifox.core.vpn.BlackoutDiagnosisSummary
import ir.pnifox.core.vpn.DnsE2EResult
import ir.pnifox.core.vpn.DnsE2EScanner
import ir.pnifox.core.vpn.DnsRangePresetId
import ir.pnifox.core.vpn.DnsScanGoal
import ir.pnifox.core.vpn.DnsScanProtocol
import ir.pnifox.core.vpn.DnsWireCodec
import ir.pnifox.core.vpn.LanNetworkHelper
import ir.pnifox.core.vpn.LogRingBuffer
import ir.pnifox.core.vpn.SlipnetLinkParser
import ir.pnifox.core.vpn.TelegramProxyToolkit
import ir.pnifox.core.vpn.VpnController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class DnsUiState(
    val settings: DnsTunnelSettings = DnsTunnelSettings(),
    val appSettings: AppSettings = AppSettings(),
    val presets: List<DnsResolverPreset> = IranPresetsCatalog.dnsPresets,
    val tunnelState: TunnelState = TunnelState.Disconnected,
    val probeStatus: String? = null,
    val isProbing: Boolean = false,
    val isTestingPing: Boolean = false,
    val e2eResults: List<DnsE2EResult> = emptyList(),
    val isScanningE2e: Boolean = false,
    val e2eScanProgress: String = "",
    val blackoutDiagnosis: BlackoutDiagnosisSummary? = null,
    val lanIps: List<String> = emptyList(),
    val isProbingTelegramProxies: Boolean = false,
    val slipnetImportFeedback: String? = null,
    val rxSpeedBps: Long = 0L,
    val txSpeedBps: Long = 0L,
    val sessionRxBytes: Long = 0L,
    val sessionTxBytes: Long = 0L,
    val localSocksPort: Int = 10820,
    val logs: List<LogEntry> = emptyList(),
)

private data class DnsRuntimeFlags(
    val probeStatus: String? = null,
    val isProbing: Boolean = false,
    val isTestingPing: Boolean = false,
    val e2eResults: List<DnsE2EResult> = emptyList(),
    val isScanningE2e: Boolean = false,
    val e2eScanProgress: String = "",
    val blackoutDiagnosis: BlackoutDiagnosisSummary? = null,
    val lanIps: List<String> = emptyList(),
    val isProbingTelegramProxies: Boolean = false,
    val slipnetImportFeedback: String? = null,
)

private data class DnsTrafficTuple(
    val rxSpeedBps: Long,
    val txSpeedBps: Long,
    val sessionRxBytes: Long,
    val sessionTxBytes: Long,
)

@HiltViewModel
class DnsViewModel @Inject constructor(
    private val preferencesRepo: PreferencesRepository,
    private val vpnController: VpnController,
    private val logRingBuffer: LogRingBuffer,
) : ViewModel() {

    private val runtimeFlags = MutableStateFlow(DnsRuntimeFlags())

    init {
        refreshLanIps()
    }

    private val trafficFlow = combine(
        vpnController.rxSpeedBps,
        vpnController.txSpeedBps,
        vpnController.sessionRxBytes,
        vpnController.sessionTxBytes,
    ) { rx, tx, sRx, sTx ->
        DnsTrafficTuple(rx, tx, sRx, sTx)
    }

    val uiState: StateFlow<DnsUiState> = combine(
        preferencesRepo.dnsSettingsFlow,
        preferencesRepo.appSettingsFlow,
        vpnController.tunnelState,
        runtimeFlags,
        trafficFlow,
        logRingBuffer.logsFlow,
        preferencesRepo.aetherSettingsFlow,
    ) { values ->
        val dns = values[0] as DnsTunnelSettings
        val app = values[1] as AppSettings
        val tunnel = values[2] as TunnelState
        val rt = values[3] as DnsRuntimeFlags
        val traffic = values[4] as DnsTrafficTuple
        @Suppress("UNCHECKED_CAST")
        val logList = values[5] as List<LogEntry>
        val aether = values[6] as ir.pnifox.core.model.AetherSettings

        DnsUiState(
            settings = dns,
            localSocksPort = aether.localSocksPort,
            appSettings = app,
            presets = IranPresetsCatalog.dnsPresets,
            tunnelState = tunnel,
            probeStatus = rt.probeStatus,
            isProbing = rt.isProbing,
            isTestingPing = rt.isTestingPing,
            e2eResults = rt.e2eResults,
            isScanningE2e = rt.isScanningE2e,
            e2eScanProgress = rt.e2eScanProgress,
            blackoutDiagnosis = rt.blackoutDiagnosis,
            lanIps = rt.lanIps,
            isProbingTelegramProxies = rt.isProbingTelegramProxies,
            slipnetImportFeedback = rt.slipnetImportFeedback,
            rxSpeedBps = traffic.rxSpeedBps,
            txSpeedBps = traffic.txSpeedBps,
            sessionRxBytes = traffic.sessionRxBytes,
            sessionTxBytes = traffic.sessionTxBytes,
            logs = logList,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = DnsUiState(),
    )

    fun prepareVpnIntent(): Intent? = vpnController.prepareVpnPermissionIntent()

    fun toggleDnsConnection() {
        viewModelScope.launch {
            vpnController.connectOrToggle(ActiveSectionEngine.DNS)
        }
    }

    fun startDnsAfterPermission() {
        viewModelScope.launch {
            vpnController.startConnection(ActiveSectionEngine.DNS)
        }
    }

    fun reconnectDns() {
        viewModelScope.launch {
            val st = vpnController.tunnelState.value
            if (st is TunnelState.Connected || st is TunnelState.Connecting) {
                vpnController.disconnect()
                delay(400L)
            }
            vpnController.startConnection(ActiveSectionEngine.DNS)
        }
    }

    fun updateApp(transform: (AppSettings) -> AppSettings) = viewModelScope.launch {
        preferencesRepo.updateAppSettings(transform)
    }

    fun setEngineType(engineType: DnsEngineType) = viewModelScope.launch {
        preferencesRepo.updateDnsSettings { it.copy(engineType = engineType) }
    }

    fun setMode(mode: DnsTunnelMode) = viewModelScope.launch {
        preferencesRepo.updateDnsSettings { it.copy(mode = mode) }
    }

    fun applyPreset(preset: DnsResolverPreset) = viewModelScope.launch {
        preferencesRepo.updateDnsSettings {
            it.copy(selectedPresetId = preset.id, resolverAddress = preset.address, secondaryResolverAddress = DnsE2EScanner.pairedSecondaryFor(preset.address), mode = preset.mode)
        }
    }

    fun setTunnelFrequency(freq: Int) = viewModelScope.launch {
        preferencesRepo.updateDnsSettings { it.copy(tunnelFrequency = freq.coerceIn(1, 8)) }
    }

    fun setNameserver(value: String) = viewModelScope.launch {
        preferencesRepo.updateDnsSettings { it.copy(nameserver = value) }
    }

    fun setPublicKey(value: String) = viewModelScope.launch {
        preferencesRepo.updateDnsSettings { it.copy(publicKeyHex = value) }
    }

    fun setResolverAddress(value: String) = viewModelScope.launch {
        preferencesRepo.updateDnsSettings {
            it.copy(
                resolverAddress = value,
                selectedPresetId = IranPresetsCatalog.findMatchingDnsPreset(value)?.id.orEmpty(),
            )
        }
    }

    fun setSecondaryResolverAddress(value: String) = viewModelScope.launch {
        preferencesRepo.updateDnsSettings { it.copy(secondaryResolverAddress = value) }
    }

    fun setInnerProtocol(proto: DnsInnerProtocol) = viewModelScope.launch {
        preferencesRepo.updateDnsSettings { it.copy(innerProtocol = proto) }
    }

    fun setSshUsername(value: String) = viewModelScope.launch {
        preferencesRepo.updateDnsSettings { it.copy(sshUsername = value) }
    }

    fun setSshPassword(value: String) = viewModelScope.launch {
        preferencesRepo.updateDnsSettings { it.copy(sshPassword = value) }
    }

    fun setVlessUri(value: String) = viewModelScope.launch {
        preferencesRepo.updateDnsSettings { it.copy(vlessUri = value) }
    }

    fun testActiveRealPing() {
        if (runtimeFlags.value.isTestingPing) return
        viewModelScope.launch {
            runtimeFlags.update { it.copy(isTestingPing = true) }
            try {
                vpnController.refreshActiveRealDelay()
            } finally {
                runtimeFlags.update { it.copy(isTestingPing = false) }
            }
        }
    }

    fun runPort53Probe() {
        if (runtimeFlags.value.isProbing) return
        val settings = uiState.value.settings
        val rawResolver = settings.resolverAddress.trim()
        val cleaned = rawResolver
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("quic://")
            .removePrefix("tls://")
            .substringBefore('/')
            .trim()
        val defaultPort = if (settings.mode == DnsTunnelMode.DOT || settings.mode == DnsTunnelMode.PDOQ) 853 else 53
        val (parsedHost, parsedPort) = when {
            cleaned.startsWith("[") -> {
                val h = cleaned.substringAfter("[").substringBefore("]")
                val p = cleaned.substringAfter("]:", "").toIntOrNull()
                h to p
            }
            cleaned.indexOf(':') != -1 && cleaned.indexOf(':') == cleaned.lastIndexOf(':') -> {
                cleaned.substringBefore(':') to cleaned.substringAfter(':').toIntOrNull()
            }
            else -> cleaned to null
        }
        val hostIp = parsedHost.ifBlank { "1.1.1.1" }
        val port = parsedPort?.coerceIn(1, 65535) ?: defaultPort

        val nameserver = settings.nameserver.trim()
        viewModelScope.launch {
            runtimeFlags.update {
                it.copy(
                    isProbing = true,
                    probeStatus = "Testing ${settings.mode.label} reachability to $rawResolver...",
                )
            }
            try {
            logRingBuffer.append("DnsProbe", LogLevel.INFO, "Testing ${settings.mode.label} on $rawResolver...")
            val aOut = withContext(Dispatchers.IO) {
                when (settings.mode) {
                    DnsTunnelMode.DOH -> {
                        val urlHost = if (hostIp.contains(':') && !hostIp.startsWith("[")) "[$hostIp]" else hostIp
                        val dohUrl = if (rawResolver.startsWith("http", ignoreCase = true)) rawResolver else "https://$urlHost/dns-query"
                        DnsWireCodec.probeDohWire(dohUrl, "cloudflare.com", DnsWireCodec.QTYPE_A, timeoutMs = 3500)
                    }
                    DnsTunnelMode.DOT, DnsTunnelMode.PDOQ -> {
                        DnsWireCodec.probeDotWire(hostIp, "cloudflare.com", DnsWireCodec.QTYPE_A, port = port, timeoutMs = 3500)
                    }
                    DnsTunnelMode.UDP, DnsTunnelMode.SUPER_DNS, DnsTunnelMode.FAST_DNS -> {
                        DnsWireCodec.sendUdpDnsQuery(hostIp, "cloudflare.com", DnsWireCodec.QTYPE_A, port = port, timeoutMs = 3000)
                    }
                }
            }
            val txtOut = if (nameserver.isNotBlank() && settings.mode !in setOf(DnsTunnelMode.DOH, DnsTunnelMode.DOT, DnsTunnelMode.PDOQ)) {
                withContext(Dispatchers.IO) {
                    DnsWireCodec.sendUdpDnsQuery(hostIp, nameserver, DnsWireCodec.QTYPE_TXT, port = port, timeoutMs = 3000)
                }
            } else {
                null
            }
            val protoName = when (settings.mode) {
                DnsTunnelMode.DOH -> "DoH/443"
                DnsTunnelMode.DOT, DnsTunnelMode.PDOQ -> "${settings.mode.label}/$port"
                else -> "UDP/$port"
            }
            val status = buildString {
                val aDec = aOut.decoded
                when {
                    aDec == null -> {
                        logRingBuffer.append("DnsProbe", LogLevel.WARN, "$protoName blocked/timeout on $hostIp: ${aOut.errorMessage}")
                        append("$protoName timeout/blocked: ${aOut.errorMessage}")
                    }
                    !aDec.isSuccessNoError -> {
                        val rc = DnsWireCodec.rcodeLabel(aDec.rcode)
                        logRingBuffer.append("DnsProbe", LogLevel.WARN, "$protoName rejected query on $hostIp ($rc)")
                        append("$protoName rejected ($rc)")
                    }
                    aOut.isPoisoned -> {
                        logRingBuffer.append("DnsProbe", LogLevel.WARN, "$protoName POISONED on $hostIp -> ${aOut.firstIpv4}")
                        append("$protoName POISONED -> ${aOut.firstIpv4}")
                    }
                    aOut.firstIpv4.isNullOrBlank() -> {
                        logRingBuffer.append("DnsProbe", LogLevel.WARN, "$protoName returned empty A record on $hostIp")
                        append("$protoName empty A answer")
                    }
                    else -> {
                        logRingBuffer.append("DnsProbe", LogLevel.INFO, "$protoName open on $hostIp (${aOut.latencyMs}ms -> ${aOut.firstIpv4})")
                        append("$protoName OK ($hostIp: ${aOut.latencyMs}ms -> ${aOut.firstIpv4})")
                    }
                }
                if (txtOut != null) {
                    val txtDec = txtOut.decoded
                    if (txtDec == null) {
                        logRingBuffer.append("DnsProbe", LogLevel.WARN, "TXT probe '$nameserver' timed out via $hostIp: ${txtOut.errorMessage}")
                        append(" • TXT timeout/filtered!")
                    } else {
                        val rcodeNote = when (txtDec.rcode) {
                            0 -> if (txtDec.hasAuthorityOrTxtRecord) "NOERROR (TXT payload OK)" else "NOERROR (empty TXT)"
                            2 -> "SERVFAIL (NS unreachable or TXT dropped)"
                            3 -> "NXDOMAIN (NS domain error)"
                            5 -> "REFUSED"
                            else -> DnsWireCodec.rcodeLabel(txtDec.rcode)
                        }
                        logRingBuffer.append("DnsProbe", if (txtDec.rcode == 0) LogLevel.INFO else LogLevel.WARN, "TXT probe '$nameserver' via $hostIp: ${txtOut.latencyMs ?: "-"}ms, $rcodeNote")
                        append(" • TXT: ${txtOut.latencyMs ?: "-"}ms ($rcodeNote)")
                    }
                }
            }
            runtimeFlags.update { it.copy(probeStatus = status) }
            } finally {
                runtimeFlags.update { it.copy(isProbing = false) }
            }
        }
    }

    fun runE2eDnsScan(
        extraCsv: String = "",
        blackoutLeakCheck: Boolean = true,
        rangePreset: DnsRangePresetId = DnsRangePresetId.RECOMMENDED_ALL,
        scanGoal: DnsScanGoal? = null,
        protocol: DnsScanProtocol = DnsScanProtocol.UDP_53,
        customProbeDomain: String = "",
    ) {
        if (runtimeFlags.value.isScanningE2e) return
        viewModelScope.launch {
            val dns = uiState.value.settings
            val effectiveGoal = scanGoal ?: when {
                dns.engineType == DnsEngineType.DNS_CHANGER -> DnsScanGoal.ANTI_SANCTION_UNBLOCK
                blackoutLeakCheck -> DnsScanGoal.BLACKOUT_NS_LEAK
                else -> DnsScanGoal.CLEAN_E2E
            }
            runtimeFlags.update {
                it.copy(
                    isScanningE2e = true,
                    e2eScanProgress = "Scanning ${rangePreset.labelEn} (${protocol.labelEn})...",
                )
            }
            try {
                val results = DnsE2EScanner.scanPro(
                    rangePreset = rangePreset,
                    scanGoal = effectiveGoal,
                    protocol = protocol,
                    extraInput = extraCsv,
                    customProbeDomain = customProbeDomain,
                    tunnelNameserver = dns.nameserver,
                ) { done, total ->
                    runtimeFlags.update {
                        it.copy(e2eScanProgress = "Scanned $done/$total (${protocol.labelEn})...")
                    }
                }
                val clean = results.count { it.isReachable && !it.isPoisoned }
                val poisoned = results.count { it.isPoisoned }
                val diagnosis = DnsE2EScanner.diagnoseBlackout(
                    results = results,
                    hasCustomTunnel = dns.nameserver.isNotBlank() && dns.publicKeyHex.isNotBlank(),
                )
                logRingBuffer.append("DNS-E2E", LogLevel.INFO, "Pro scan (${rangePreset.name}/${protocol.name}): $clean clean, $poisoned poisoned. Verdict: ${diagnosis.titleEn}")
                runtimeFlags.update {
                    it.copy(
                        e2eResults = results,
                        blackoutDiagnosis = diagnosis,
                        e2eScanProgress = "Done: $clean clean, $poisoned poisoned (${results.size} tested)",
                    )
                }
            } finally {
                runtimeFlags.update { it.copy(isScanningE2e = false) }
            }
        }
    }

    fun refreshLanIps() {
        viewModelScope.launch {
            val ips = withContext(Dispatchers.IO) { LanNetworkHelper.detectLocalIpv4Addresses() }
            runtimeFlags.update { it.copy(lanIps = ips) }
        }
    }

    fun setAllowLan(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepo.updateAppSettings { it.copy(allowLan = enabled) }
            refreshLanIps()
        }
    }

    fun importSlipnetLink(rawLink: String, isFa: Boolean) {
        val parsed = SlipnetLinkParser.parse(rawLink)
        parsed.fold(
            onSuccess = { cfg ->
                viewModelScope.launch {
                    preferencesRepo.updateDnsSettings {
                        it.copy(
                            engineType = DnsEngineType.CUSTOM_DNSTT,
                            mode = cfg.tunnelMode,
                            selectedPresetId = IranPresetsCatalog.findMatchingDnsPreset(cfg.resolverAddress)?.id.orEmpty(),
                            resolverAddress = cfg.resolverAddress,
                            secondaryResolverAddress = DnsE2EScanner.pairedSecondaryFor(cfg.resolverAddress),
                            nameserver = cfg.nameserver,
                            publicKeyHex = cfg.publicKeyHex,
                            innerProtocol = cfg.innerProtocol,
                            sshUsername = cfg.sshUsername,
                            sshPassword = cfg.sshPassword,
                        )
                    }
                }
                val msg = if (isFa) "${cfg.name}: ${cfg.noteFa}" else "${cfg.name}: ${cfg.noteEn}"
                logRingBuffer.append("SlipNet", LogLevel.INFO, "Imported ${cfg.protocolKind} ns=${cfg.nameserver}")
                runtimeFlags.value = runtimeFlags.value.copy(slipnetImportFeedback = msg)
            },
            onFailure = { err ->
                runtimeFlags.value = runtimeFlags.value.copy(
                    slipnetImportFeedback = if (isFa) "خطا در خواندن لینک: ${err.message}" else "Import failed: ${err.message}",
                )
            },
        )
    }

    fun importTelegramProxies(rawText: String, probeImmediately: Boolean = true) {
        val parsed = TelegramProxyToolkit.parseProxies(rawText)
        if (parsed.isEmpty()) {
            runtimeFlags.value = runtimeFlags.value.copy(probeStatus = "No valid tg://proxy or t.me/proxy link found.")
            return
        }
        viewModelScope.launch {
            var mergedList: List<TelegramProxyEntry> = parsed
            preferencesRepo.updateDnsSettings { dns ->
                val merged = (parsed + dns.telegramProxies)
                    .distinctBy { "${it.server}:${it.port}:${it.secret}" }
                mergedList = merged
                dns.copy(telegramProxies = merged)
            }
            if (probeImmediately) {
                probeAllTelegramProxies(overrideList = mergedList)
            }
        }
    }

    fun probeAllTelegramProxies(overrideList: List<TelegramProxyEntry>? = null) {
        val list = overrideList ?: uiState.value.settings.telegramProxies
        if (list.isEmpty() || runtimeFlags.value.isProbingTelegramProxies) return
        viewModelScope.launch {
            runtimeFlags.update { it.copy(isProbingTelegramProxies = true) }
            try {
                val probed = withContext(Dispatchers.IO) {
                    list.map { entry -> TelegramProxyToolkit.probeProxy(entry) }
                }.sortedWith(
                    compareBy<TelegramProxyEntry>(
                        { it.isReachable != true },
                        { it.lastPingMs ?: Int.MAX_VALUE },
                    ),
                )
                val probedByKey = probed.associateBy { "${it.server}:${it.port}:${it.secret}" }
                preferencesRepo.updateDnsSettings { dns ->
                    val merged = dns.telegramProxies.map { cur ->
                        val hit = probedByKey["${cur.server}:${cur.port}:${cur.secret}"]
                        if (hit != null) {
                            cur.copy(isReachable = hit.isReachable, lastPingMs = hit.lastPingMs)
                        } else {
                            cur
                        }
                    }.sortedWith(
                        compareBy<TelegramProxyEntry>(
                            { it.isReachable != true },
                            { it.lastPingMs ?: Int.MAX_VALUE },
                        ),
                    )
                    dns.copy(telegramProxies = merged)
                }
            } finally {
                runtimeFlags.update { it.copy(isProbingTelegramProxies = false) }
            }
        }
    }

    fun deleteTelegramProxy(id: String) {
        viewModelScope.launch {
            preferencesRepo.updateDnsSettings { dns ->
                dns.copy(telegramProxies = dns.telegramProxies.filterNot { it.id == id })
            }
        }
    }

    fun applyScannedDnsIp(
        ipOrUrl: String,
        protocol: DnsScanProtocol = DnsScanProtocol.UDP_53,
        asSecondary: Boolean = false,
    ) {
        val currentEngine = uiState.value.settings.engineType
        val formatted = when (protocol) {
            DnsScanProtocol.UDP_53 -> if (ipOrUrl.contains(':')) ipOrUrl else "$ipOrUrl:53"
            DnsScanProtocol.DOH_HTTPS -> if (ipOrUrl.startsWith("http", ignoreCase = true)) ipOrUrl else "https://$ipOrUrl/dns-query"
            DnsScanProtocol.DOT_853 -> {
                val base = ipOrUrl.removePrefix("tls://")
                if (base.contains(':')) "tls://$base" else "tls://$base:853"
            }
        }
        val targetMode = when (protocol) {
            DnsScanProtocol.UDP_53 -> DnsTunnelMode.UDP
            DnsScanProtocol.DOH_HTTPS -> DnsTunnelMode.DOH
            DnsScanProtocol.DOT_853 -> DnsTunnelMode.DOT
        }
        val matchedPresetId = IranPresetsCatalog.findMatchingDnsPreset(formatted)?.id.orEmpty()
        viewModelScope.launch {
            preferencesRepo.updateDnsSettings {
                if (asSecondary) {
                    it.copy(secondaryResolverAddress = formatted)
                } else {
                    it.copy(
                        mode = targetMode,
                        selectedPresetId = matchedPresetId,
                        resolverAddress = formatted,
                        secondaryResolverAddress = DnsE2EScanner.pairedSecondaryFor(formatted).ifBlank { it.secondaryResolverAddress },
                    )
                }
            }
            if (!asSecondary && currentEngine == DnsEngineType.DNS_CHANGER && protocol == DnsScanProtocol.UDP_53) {
                preferencesRepo.updateGamingSettings {
                    it.copy(selectedDnsIp = IranPresetsCatalog.sanitizeGamingDnsIp(ipOrUrl))
                }
            }
            runtimeFlags.value = runtimeFlags.value.copy(
                probeStatus = if (asSecondary) "Set backup DNS: $formatted" else "Applied clean DNS: $formatted",
            )
        }
    }

    fun clearLogs() = logRingBuffer.clear()
    fun exportLogs(): String = logRingBuffer.exportPlainText()
}
