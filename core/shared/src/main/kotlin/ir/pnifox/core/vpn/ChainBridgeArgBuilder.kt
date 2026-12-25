package ir.pnifox.core.vpn

import ir.pnifox.core.model.ChainBridgeSettings

/**
 * Shared Hop-1 bridge CLI argument builder for WARP (pnifox-core) and OpenRung (openrung-bridge)
 * used identically by Android (NativeProcessManager) and Desktop (WindowsVpnController)
 * when chaining Firefox VPN, Proton VPN, or TunnelBear through WARP or OpenRung.
 */
object ChainBridgeArgBuilder {

    fun buildWarpBridgeArgs(
        binPath: String,
        bindPort: Int,
        controlPort: Int,
        identityPath: String,
        settings: ChainBridgeSettings,
    ): List<String> {
        if (!settings.warpManualMode) {
            return listOf(
                binPath,
                "--mode", "proxy",
                "--bind", "127.0.0.1:$bindPort",
                "--autopilot=true",
                "--tls-record-split=true",
                "--bypass-iran=false",
                "--native-masque=true",
                "--masque-transport", "auto",
                "--stun-preamble=true",
                "--identity", identityPath,
                "--control-bind", "127.0.0.1:$controlPort",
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
            add("--bind"); add("127.0.0.1:$bindPort")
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
            val ep = settings.warpEndpoint.trim()
            if (ep.isNotEmpty()) {
                add("--masque-endpoint"); add(ep)
            }
            val sni = settings.warpSni.trim()
            if (sni.isNotEmpty()) {
                add("--masque-sni"); add(sni)
            }
            if (settings.warpMimEnabled) {
                add("--mim=true")
                val mimEp = settings.warpMimEndpoint.trim()
                if (mimEp.isNotEmpty()) {
                    add("--mim-endpoint"); add(mimEp)
                }
            }
            add("--identity"); add(identityPath)
            add("--control-bind"); add("127.0.0.1:$controlPort")
        }
    }

    fun buildOpenRungBridgeArgs(
        binPath: String,
        stateDir: String,
        xrayConfigPath: String,
        socksPort: Int,
        settings: ChainBridgeSettings,
    ): List<String> {
        if (!settings.openRungManualMode) {
            return listOf(
                binPath, "connect",
                "--state-dir", stateDir,
                "--xray-config", xrayConfigPath,
                "--socks-port", socksPort.toString(),
                "--mode", "auto",
            )
        }

        val mode = when (settings.openRungMode.trim().lowercase()) {
            "direct" -> "direct"
            "wss" -> "wss"
            else -> "auto"
        }
        return buildList {
            add(binPath)
            add("connect")
            add("--state-dir"); add(stateDir)
            add("--xray-config"); add(xrayConfigPath)
            add("--socks-port"); add(socksPort.toString())
            add("--mode"); add(mode)
            val cc = settings.openRungCountry.trim().uppercase()
            if (cc.isNotEmpty() && cc != "AUTO") {
                add("--country"); add(cc)
            }
            val rid = settings.openRungRelayId.trim()
            if (rid.isNotEmpty()) {
                add("--relay-id"); add(rid)
            }
            val broker = settings.openRungBrokerUrl.trim()
            if (broker.isNotEmpty()) {
                add("--broker"); add(broker)
            }
        }
    }
}
