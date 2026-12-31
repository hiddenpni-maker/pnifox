package ir.pnifox.core.vpn

import ir.pnifox.core.model.AetherProtocol
import ir.pnifox.core.model.ChainBridgeSettings
import ir.pnifox.core.model.MasqueTransport
import ir.pnifox.core.model.OneTapPreset
import ir.pnifox.core.model.ProxyProfile
import ir.pnifox.core.model.ProxyProtocol
import ir.pnifox.core.network.ShareLinkParser

/**
 * Shared Hop-1 bridge CLI argument builder for WARP (pnifox-core) and OpenRung (openrung-bridge)
 * used identically by Android (NativeProcessManager) and Desktop (WindowsVpnController)
 * when chaining Firefox VPN, Proton VPN, or TunnelBear through WARP or OpenRung.
 */
object ChainBridgeArgBuilder {

    fun sanitizeCliValue(raw: String): String {
        val v = raw.trim()
        if (v.isEmpty() || v.startsWith('-')) return ""
        if (v.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F }) return ""
        return v
    }

    /**
     * Returns true ONLY for pure WARP/MASQUE AETHER configs that can safely act as a Hop-1
     * bridge for Proton / TunnelBear / Firefox VPN. Explicitly rejects Psiphon, Akamai CDN,
     * and Tor chained configs to prevent double-chaining bugs and UDP/WireGuard breakage.
     */
    fun isEligibleForWarpHop1(payload: ShareLinkParser.AetherSharePayload): Boolean {
        if (payload.psiphonEnabled) return false
        if (payload.torEnabled) return false
        if (payload.activePreset == OneTapPreset.PSIPHON_AKAMAI_CDN ||
            payload.activePreset == OneTapPreset.WARP_TO_PSIPHON ||
            payload.activePreset == OneTapPreset.WARP_TO_TOR
        ) {
            return false
        }
        return true
    }

    fun filterEligibleWarpProfiles(
        profiles: List<ProxyProfile>,
    ): List<Pair<ProxyProfile, ShareLinkParser.AetherSharePayload>> =
        profiles.mapNotNull { profile ->
            if (profile.protocol != ProxyProtocol.AETHER) return@mapNotNull null
            val payload = ShareLinkParser.decodeAetherSharePayload(profile.rawUri) ?: return@mapNotNull null
            if (!isEligibleForWarpHop1(payload)) return@mapNotNull null
            profile to payload
        }

    fun applySavedAetherToWarpBridge(
        profile: ProxyProfile,
        payload: ShareLinkParser.AetherSharePayload,
        current: ChainBridgeSettings,
    ): ChainBridgeSettings {
        if (!isEligibleForWarpHop1(payload)) return current
        val transport = when (payload.masqueTransport) {
            MasqueTransport.HTTP3 -> "h3"
            MasqueTransport.HTTP2 -> "h2"
        }
        val cleanIp = payload.endpointIp.trim()
        val endpoint = if (cleanIp.isNotBlank()) {
            val port = payload.endpointPort.coerceIn(1, 65535)
            val colonCount = cleanIp.count { it == ':' }
            when {
                cleanIp.startsWith('[') && cleanIp.contains("]:") -> cleanIp
                cleanIp.startsWith('[') && cleanIp.endsWith(']') -> "$cleanIp:$port"
                colonCount >= 2 -> "[$cleanIp]:$port"
                colonCount == 1 -> {
                    val parsedPort = cleanIp.substringAfter(':').toIntOrNull()
                    if (parsedPort != null && parsedPort in 1..65535) cleanIp else "${cleanIp.substringBefore(':')}:$port"
                }
                else -> "$cleanIp:$port"
            }
        } else {
            ""
        }
        val fragSizeParts = payload.fragmentSizeBytes.trim().split('-').mapNotNull { it.trim().toIntOrNull() }
        val fragMin = (fragSizeParts.firstOrNull() ?: current.warpFragMin).coerceIn(4, 256)
        val fragMax = (fragSizeParts.getOrNull(1) ?: fragMin).coerceIn(fragMin, 512)
        val fragDelayParts = payload.fragmentDelayMs.trim().split('-').mapNotNull { it.trim().toIntOrNull() }
        val fragDelay = (fragDelayParts.firstOrNull() ?: current.warpFragDelayMs).coerceIn(0, 200)
        val mimEnabled = payload.protocol == AetherProtocol.MASQUE_IN_MASQUE ||
            payload.activePreset == OneTapPreset.MASQUE_IN_MASQUE

        return current.copy(
            warpManualMode = true,
            warpMasqueTransport = transport,
            warpEndpoint = endpoint,
            warpSni = payload.sni.trim(),
            warpAutopilot = endpoint.isBlank(),
            warpFragment = payload.fragmentEnabled,
            warpFragMin = fragMin,
            warpFragMax = fragMax,
            warpFragDelayMs = fragDelay,
            warpPsiphonFallback = false,
            warpMimEnabled = mimEnabled,
            warpSavedProfileId = profile.id,
            warpSavedProfileName = profile.name,
        )
    }

    fun buildWarpBridgeArgs(
        binPath: String,
        bindPort: Int,
        controlPort: Int,
        identityPath: String,
        settings: ChainBridgeSettings,
    ): List<String> {
        val safeBindPort = bindPort.coerceIn(1, 65535)
        val safeControlPort = controlPort.coerceIn(1, 65535)
        if (!settings.warpManualMode) {
            return listOf(
                binPath,
                "--mode", "proxy",
                "--bind", "127.0.0.1:$safeBindPort",
                "--autopilot=true",
                "--tls-record-split=true",
                "--bypass-iran=false",
                "--native-masque=true",
                "--masque-transport", "auto",
                "--stun-preamble=true",
                "--identity=$identityPath",
                "--control-bind", "127.0.0.1:$safeControlPort",
            )
        }

        val transport = when (settings.warpMasqueTransport.trim().lowercase()) {
            "h3" -> "h3"
            "h2" -> "h2"
            else -> "auto"
        }
        val fragMin = settings.warpFragMin.coerceIn(4, 256)
        val fragMax = settings.warpFragMax.coerceIn(fragMin, 512)
        val fragDelay = settings.warpFragDelayMs.coerceIn(0, 200)

        return buildList {
            add(binPath)
            add("--mode"); add("proxy")
            add("--bind"); add("127.0.0.1:$safeBindPort")
            add("--bypass-iran=false")
            add("--native-masque=true")
            add("--masque-transport"); add(transport)
            add("--autopilot=${settings.warpAutopilot}")
            add("--stun-preamble=${settings.warpStunPreamble}")
            add("--tls-record-split=${settings.warpTlsRecordSplit}")
            add("--fragment=${settings.warpFragment}")
            if (settings.warpFragment) {
                add("--frag-min"); add(fragMin.toString())
                add("--frag-max"); add(fragMax.toString())
                add("--frag-delay-ms"); add(fragDelay.toString())
            }
            add("--psiphon-fallback=${settings.warpPsiphonFallback}")
            val ep = sanitizeCliValue(settings.warpEndpoint)
            if (ep.isNotEmpty()) {
                add("--masque-endpoint=$ep")
            }
            val sni = sanitizeCliValue(settings.warpSni)
            if (sni.isNotEmpty()) {
                add("--masque-sni=$sni")
            }
            if (settings.warpMimEnabled) {
                add("--mim=true")
                val mimEp = sanitizeCliValue(settings.warpMimEndpoint)
                if (mimEp.isNotEmpty()) {
                    add("--mim-endpoint=$mimEp")
                }
            }
            add("--identity=$identityPath")
            add("--control-bind"); add("127.0.0.1:$safeControlPort")
        }
    }

    private val ISO2_COUNTRY_REGEX = Regex("^[A-Z]{2}$")

    fun isSafeOpenRungBrokerUrl(raw: String): Boolean {
        val clean = sanitizeCliValue(raw)
        if (clean.isEmpty() || !clean.startsWith("https://", ignoreCase = true)) return false
        return runCatching {
            val uri = java.net.URI(clean)
            if (!uri.scheme.equals("https", ignoreCase = true)) return@runCatching false
            val host = uri.host?.trim()?.lowercase().orEmpty()
            if (host.isEmpty() || host == "localhost" || host.endsWith(".local") || host.endsWith(".internal")) {
                return@runCatching false
            }
            val bare = host.removePrefix("[").removeSuffix("]")
            if (bare == "::1" || bare == "::" || bare == "0.0.0.0" ||
                bare.startsWith("127.") || bare.startsWith("10.") ||
                bare.startsWith("169.254.") || bare.startsWith("192.168.") ||
                bare.startsWith("fe80:") || bare.startsWith("fc") || bare.startsWith("fd")
            ) {
                return@runCatching false
            }
            val parts = bare.split('.')
            if (parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 }) {
                val p0 = parts[0].toInt()
                val p1 = parts[1].toInt()
                if (p0 == 172 && p1 in 16..31) return@runCatching false
                if (p0 == 100 && p1 in 64..127) return@runCatching false
                if (p0 == 0) return@runCatching false
            }
            true
        }.getOrDefault(false)
    }

    private fun sanitizePathArg(raw: String): String =
        raw.replace(Regex("[\u0000-\u001F\u007F]"), "").trim()

    fun buildOpenRungBridgeArgs(
        binPath: String,
        stateDir: String,
        xrayConfigPath: String,
        socksPort: Int,
        settings: ChainBridgeSettings,
    ): List<String> {
        val safeSocksPort = if (socksPort in 1024..65535) socksPort else 10822
        val safeStateDir = sanitizePathArg(stateDir)
        val safeXrayPath = sanitizePathArg(xrayConfigPath)
        if (!settings.openRungManualMode) {
            return listOf(
                binPath, "connect",
                "--state-dir=$safeStateDir",
                "--xray-config=$safeXrayPath",
                "--socks-port=$safeSocksPort",
                "--mode=auto",
            )
        }

        val mode = when (settings.openRungMode.trim().lowercase()) {
            "direct", "reality" -> "direct"
            "wss" -> "wss"
            else -> "auto"
        }
        return buildList {
            add(binPath)
            add("connect")
            add("--state-dir=$safeStateDir")
            add("--xray-config=$safeXrayPath")
            add("--socks-port=$safeSocksPort")
            add("--mode=$mode")
            val cc = sanitizeCliValue(settings.openRungCountry).uppercase()
            if (cc.isNotEmpty() && cc != "AUTO" && ISO2_COUNTRY_REGEX.matches(cc)) {
                add("--country=$cc")
            }
            val rid = sanitizeCliValue(settings.openRungRelayId)
            if (rid.isNotEmpty()) {
                add("--relay-id=$rid")
            }
            val broker = sanitizeCliValue(settings.openRungBrokerUrl)
            if (broker.isNotEmpty() && isSafeOpenRungBrokerUrl(broker)) {
                add("--broker=$broker")
            }
        }
    }
}
