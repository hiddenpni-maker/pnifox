package ir.pnifox.core.vpn

import android.content.Context
import ir.pnifox.core.model.AetherSettings
import ir.pnifox.core.model.ConnectionError
import ir.pnifox.core.model.LogLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicInteger

/**
 * Reflection-safe integration with the official Psiphon Android Library (`ca.psiphon.aar` /
 * `ca.psiphon.PsiphonTunnel`, v2.0.42).
 *
 * Unlike the standalone Linux Go CLI (`libpsiphon.so`), the official Android AAR hooks directly
 * into Android's native `ConnectivityManager` DNS (eliminating `127.0.0.1:53: connection refused`
 * on non-root Android) and natively handles Akamai / Fastly / CloudFront domain fronting, OSSH,
 * QUIC, and remote server list / tactics discovery without needing Aether or WARP underneath it.
 */
class OfficialPsiphonTunnelManager(
    private val context: Context,
    private val logs: LogRingBuffer,
) {
    private val tunnelLock = Any()
    private val tunnelGeneration = AtomicInteger(0)

    @Volatile
    private var activeTunnel: Any? = null

    @Volatile
    private var activeConnectSignal: CompletableDeferred<Boolean>? = null

    fun isLibraryBundled(): Boolean = runCatching {
        Class.forName("ca.psiphon.PsiphonTunnel")
        true
    }.getOrDefault(false)

    /**
     * Locates an existing valid Psiphon JSON config inside [psiphonCacheDir] (for example written
     * by Aether's Psiphon bootstrap or user-supplied `psiphon.config` / `psiphon-config.json`).
     */
    fun findExistingPsiphonConfig(psiphonCacheDir: File): File? {
        if (!psiphonCacheDir.exists()) return null
        val candidates = listOf("psiphon.config", "psiphon-config.json", "config.json")
            .map { File(psiphonCacheDir, it) }
        candidates.firstOrNull { it.exists() && it.length() > 40L }?.let { return it }
        return psiphonCacheDir.listFiles()
            ?.firstOrNull { f ->
                f.isFile && (f.name.endsWith(".json") || f.name.endsWith(".config")) &&
                    f.length() in 40L..2_000_000L &&
                    runCatching {
                        val txt = f.readText()
                        txt.contains("PropagationChannelId") && txt.contains("SponsorId")
                    }.getOrDefault(false)
            }
    }

    fun ensureOrBootstrapPsiphonConfig(psiphonCacheDir: File): File {
        findExistingPsiphonConfig(psiphonCacheDir)?.let { return it }
        psiphonCacheDir.mkdirs()
        val bootstrapped = File(psiphonCacheDir, "psiphon.config")
        val json = JSONObject().apply {
            put("PropagationChannelId", "FFFFFFFFFFFFFFFF")
            put("SponsorId", "FFFFFFFFFFFFFFFF")
            put("RemoteServerListURLs", org.json.JSONArray(listOf("https://s3.amazonaws.com/psiphon/web/mjr4-p23r-puwl/server_list_compressed")))
            put(
                "RemoteServerListSignaturePublicKey",
                "MIICIDANBgkqhkiG9w0BAQEFAAOCAg0AMIICCAKCAgEAt7Ls+/39r+T6zNW7GiVpJfzq/xvL9SBH5rIFnk0RXYEYavax3WS6HOD35eTAqn8AniOwiH+DOkvgSKF2caqk/y1dfq47Pdymtwzp9ikpB1C5OfAysXzBiwVJlCdajBKvBZDerV1cMvRzCKvKwRmvDmHgphQQ7WfXIGbRbmmk6opMBh3roE42KcotLFtqp0RRwLtcBRNtCdsrVsjiI1Lqz/lH+T61sGjSjQ3CHMuZYSQJZo/KrvzgQXpkaCTdbObxHqb6/+i1qaVOfEsvjoiyzTxJADvSytVtcTjijhPEV6XskJVHE1Zgl+7rATr/pDQkw6DPCNBS1+Y6fy7GstZALQXwEDN/qhQI9kWkHijT8ns+i1vGg00Mk/6J75arLhqcodWsdeG/M/moWgqQAnlZAGVtJI1OgeF5fsPpXu4kctOfuZlGjVZXQNW34aOzm8r8S0eVZitPlbhcPiR4gT/aSMz/wd8lZlzZYsje/Jr8u/YtlwjjreZrGRmG8KMOzukV3lLmMppXFMvl4bxv6YFEmIuTsOhbLTwFgh7KYNjodLj/LsqRVfwz31PgWQFTEPICV7GCvgVlPRxnofqKSjgTWI4mxDhBpVcATvaoBl1L/6WLbFvBsoAUBItWwctO2xalKxF5szhGm8lccoc5MZr8kfE0uxMgsxz4er68iCID+rsCAQM=",
            )
            put("UseIndistinguishableTLS", true)
            put("EmitDiagnosticNotices", true)
        }
        bootstrapped.writeText(json.toString(2))
        runCatching {
            bootstrapped.setReadable(false, false)
            bootstrapped.setReadable(true, true)
            bootstrapped.setWritable(false, false)
            bootstrapped.setWritable(true, true)
        }
        logs.append("Psiphon-AAR", LogLevel.INFO, "Bootstrapped standalone Psiphon config (independent of Aether cache)")
        return bootstrapped
    }

    suspend fun startStandalone(
        aether: AetherSettings,
        psiphonCacheDir: File,
        localSocksPort: Int,
        timeoutMs: Long = 90_000L,
        allowAllProtocolsFallback: Boolean = false,
        onStageUpdate: (stageEn: String, stageFa: String) -> Unit = { _, _ -> },
        onExitInfoDiscovered: (ip: String, location: String) -> Unit = { _, _ -> },
    ): ConnectionError? = withContext(Dispatchers.IO) {
        stop()
        val myGen = tunnelGeneration.incrementAndGet()
        val configFile = ensureOrBootstrapPsiphonConfig(psiphonCacheDir)

        val mergedConfigJson = runCatching {
            val base = JSONObject(configFile.readText())
            base.put("LocalSocksProxyPort", localSocksPort)
            base.put("DisableLocalHTTPProxy", true)
            base.put("DataRootDirectory", psiphonCacheDir.absolutePath)
            base.put("UseIndistinguishableTLS", true)
            base.put("EmitDiagnosticNotices", true)
            // Keep cellular/Wi-Fi IPv6 enabled so mobile ISPs (e.g. ASN 44244) can establish Akamai IPv6 FRONTED-MEEK
            base.remove("DisableIPv6")
            // Remove any upstream WARP proxy and Aether-fork-only protocol overrides (e.g. FRONTED-MEEK-CDN-OSSH)
            // so official PsiphonTunnel Android AAR negotiates all standard CDN fronting / OSSH / QUIC / Inproxy protocols cleanly
            base.remove("UpstreamProxyURL")
            base.remove("LimitTunnelProtocols")
            base.remove("TunnelProtocol")
            base.remove("TunnelProtocols")
            base.remove("DisableLocalSocksProxy")
            base.optJSONObject("ClientParameters")?.let { cp ->
                cp.remove("LimitTunnelProtocols")
                cp.remove("TunnelProtocols")
            }
            // Standalone Akamai/CDN fronting servers exist in specific regions (e.g. GB/US/ID/JP) and NOT CA;
            // locking EgressRegion to CA yields firstFrontedMeekCandidate=-1. Always use AUTO ("") here.
            base.put("EgressRegion", "")
            if (!allowAllProtocolsFallback) {
                // Fast Stage-1 CDN burst: dial Akamai/Fastly/CloudFront fronting immediately before falling back to all transports
                base.put(
                    "LimitTunnelProtocols",
                    org.json.JSONArray(listOf("FRONTED-MEEK-OSSH", "FRONTED-MEEK-HTTP-OSSH", "FRONTED-MEEK-QUIC-OSSH")),
                )
            }
            base.toString()
        }.getOrElse { err ->
            return@withContext ConnectionError.ProcessExited(-1, "Invalid Psiphon config: ${err.message}")
        }

        val connectedSignal = CompletableDeferred<Boolean>()
        val listeningPort = AtomicInteger(0)

        try {
            val tunnelCls = Class.forName("ca.psiphon.PsiphonTunnel")
            val hostServiceCls = Class.forName("ca.psiphon.PsiphonTunnel\$HostService")

            val proxy = Proxy.newProxyInstance(
                tunnelCls.classLoader,
                arrayOf(hostServiceCls),
            ) { proxyInstance, method, args ->
                when (method.name) {
                    "getContext" -> context.applicationContext
                    "getPsiphonConfig" -> mergedConfigJson
                    "getAppName" -> "pnifox"
                    "onDiagnosticMessage" -> {
                        val msg = args?.firstOrNull()?.toString().orEmpty()
                        if (msg.isNotBlank()) {
                            logs.append("Psiphon-AAR", LogLevel.INFO, msg)
                        }
                        Unit
                    }
                    "onListeningSocksProxyPort" -> {
                        val p = (args?.firstOrNull() as? Int) ?: 0
                        listeningPort.set(p)
                        logs.append("Psiphon-AAR", LogLevel.INFO, "Official Psiphon SOCKS5 listening on 127.0.0.1:$p")
                        Unit
                    }
                    "onAvailableEgressRegions" -> {
                        val regions = (args?.firstOrNull() as? List<*>)?.joinToString(" ").orEmpty()
                        if (regions.isNotBlank()) {
                            logs.append("Psiphon-AAR", LogLevel.INFO, "Available regions: $regions")
                        }
                        Unit
                    }
                    "onConnecting" -> {
                        onStageUpdate(
                            "Connecting via official Psiphon Android SDK (Akamai/CDN)...",
                            "در حال اتصال مستقیم با کتابخانه رسمی سایفون اندروید (Akamai/CDN)...",
                        )
                        Unit
                    }
                    "onConnected" -> {
                        logs.append("Psiphon-AAR", LogLevel.INFO, "[+] Official PsiphonTunnel connected!")
                        if (!connectedSignal.isCompleted) connectedSignal.complete(true)
                        Unit
                    }
                    "onExiting" -> {
                        synchronized(tunnelLock) {
                            if (tunnelGeneration.get() == myGen) {
                                activeTunnel = null
                            }
                        }
                        if (!connectedSignal.isCompleted) connectedSignal.complete(false)
                        Unit
                    }
                    "bindToDevice" -> Unit
                    "loadLibrary" -> {
                        val lib = args?.firstOrNull()?.toString().orEmpty()
                        if (lib.isNotBlank()) System.loadLibrary(lib)
                        Unit
                    }
                    "getVpnService" -> null
                    "newVpnServiceBuilder" -> null
                    "hashCode" -> System.identityHashCode(proxyInstance)
                    "equals" -> (proxyInstance === args?.firstOrNull())
                    "toString" -> "PnifoxPsiphonHostService"
                    else -> when (method.returnType) {
                        java.lang.Boolean.TYPE -> false
                        java.lang.Integer.TYPE -> 0
                        java.lang.Long.TYPE -> 0L
                        else -> null
                    }
                }
            }

            val newTunnel = tunnelCls.getMethod("newPsiphonTunnel", hostServiceCls)
            val tunnel = newTunnel.invoke(null, proxy)
                ?: return@withContext ConnectionError.ProcessExited(-1, "PsiphonTunnel.newPsiphonTunnel returned null")
            val stale = synchronized(tunnelLock) {
                if (tunnelGeneration.get() != myGen) {
                    true
                } else {
                    activeTunnel = tunnel
                    activeConnectSignal = connectedSignal
                    false
                }
            }
            if (stale) {
                runCatching { tunnel.javaClass.getMethod("stop").invoke(tunnel) }
                return@withContext null
            }
            // CRITICAL: Tell PsiphonTunnel NetworkMonitor we run inside an Android VpnService so it ignores
            // TRANSPORT_VPN and never kills the connected tunnel or switches DNS to 10.233.233.2 when TUN starts.
            runCatching {
                tunnelCls.getMethod("setVpnMode", Boolean::class.javaPrimitiveType).invoke(tunnel, true)
            }

            logs.append("Psiphon-AAR", LogLevel.INFO, "Starting official PsiphonTunnel Android AAR (native Android DNS, no Aether/WARP)...")
            onStageUpdate(
                "Starting official Psiphon Android library...",
                "در حال اجرای کتابخانه رسمی سایفون اندروید (بدون WARP)...",
            )

            val startMethod = tunnelCls.getMethod("startTunneling", String::class.java)
            startMethod.invoke(tunnel, "")
            val stoppedDuringStart = synchronized(tunnelLock) { tunnelGeneration.get() != myGen }
            if (stoppedDuringStart) {
                runCatching { tunnel.javaClass.getMethod("stop").invoke(tunnel) }
                return@withContext null
            }

            val ok = withTimeoutOrNull(timeoutMs) { connectedSignal.await() } ?: false
            if (!ok) {
                stop()
                return@withContext ConnectionError.HandshakeTimeout(
                    reasonEn = "Official PsiphonTunnel did not establish a tunnel within ${timeoutMs / 1000}s.",
                    reasonFa = "کتابخانه رسمی سایفون در ${timeoutMs / 1000} ثانیه متصل نشد.",
                )
            }
            val effectivePort = listeningPort.get().takeIf { it > 0 } ?: localSocksPort
            runCatching {
                RealDelaySocketProber.fetchExitIpViaSocks5("127.0.0.1", effectivePort, timeoutMs = 4500)?.let { (ip, loc) ->
                    logs.append("Psiphon-AAR", LogLevel.INFO, "[+] Official Psiphon exit: $ip ($loc)")
                    onExitInfoDiscovered(ip, loc)
                }
            }
            null
        } catch (ce: CancellationException) {
            stop()
            throw ce
        } catch (t: Throwable) {
            stop()
            val cause = t.cause ?: t
            logs.append("Psiphon-AAR", LogLevel.ERROR, "Official PsiphonTunnel failed: ${cause.message}")
            ConnectionError.ProcessExited(-1, cause.message ?: cause::class.java.simpleName)
        }
    }

    fun isRunning(): Boolean = activeTunnel != null

    /**
     * Triggers instant native PsiphonTunnel reconnection on Wi-Fi <-> Mobile Data handover
     * without tearing down the Android VpnService tunnel.
     */
    fun reconnectOnNetworkChange(): Boolean {
        val t = activeTunnel ?: return false
        return runCatching {
            t.javaClass.getMethod("reconnect").invoke(t)
            logs.append("Psiphon-AAR", LogLevel.INFO, "Triggered native PsiphonTunnel.reconnect() on network handover.")
            true
        }.getOrDefault(false)
    }

    fun stop() {
        val (t, sig) = synchronized(tunnelLock) {
            tunnelGeneration.incrementAndGet()
            val cur = activeTunnel
            activeTunnel = null
            val pendingSig = activeConnectSignal
            activeConnectSignal = null
            cur to pendingSig
        }
        if (sig != null && !sig.isCompleted) {
            sig.complete(false)
        }
        if (t == null) return
        runCatching {
            t.javaClass.getMethod("stop").invoke(t)
        }
    }
}
