package ir.pnifox.core.network

import ir.pnifox.core.model.WarpKey
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.math.BigInteger
import java.security.SecureRandom
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Registers fresh Cloudflare WARP / MASQUE client credentials against
 * `api.devices.cloudflare.com` with fallback to `api.cloudflareclient.com`.
 */
@Singleton
class WarpKeyClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val safeClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    private fun sanitizeApiHost(raw: String): String? {
        val h = raw.trim().lowercase()
        if (h.isBlank() || h.length > 253 || !h.contains('.')) return null
        if (!Regex("""^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$""").matches(h)) {
            return null
        }
        return h
    }

    @OptIn(ExperimentalEncodingApi::class)
    suspend fun registerFreshKey(
        protocolTag: String,
        primaryHost: String = "api.devices.cloudflare.com",
        fallbackHost: String = "api.cloudflareclient.com",
    ): Result<WarpKey> = withContext(Dispatchers.IO) {
        val hosts = listOf(primaryHost, fallbackHost)
            .mapNotNull(::sanitizeApiHost)
            .distinct()
            .ifEmpty { listOf("api.devices.cloudflare.com", "api.cloudflareclient.com") }
        var lastError: Throwable? = null
        val (privB64, pubB64) = generateX25519KeyPair()

        for (host in hosts) {
            val attempt = try {
                val payload = buildJsonObject {
                    put("key", pubB64)
                    put("install_id", "")
                    put("fcm_token", "")
                    put("tos", "2024-01-01T00:00:00.000Z")
                    put("model", "Android")
                    put("serial_number", "")
                    put("locale", "en_US")
                }.toString()

                val req = Request.Builder()
                    .url("https://$host/v0a2158/reg")
                    .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .header("User-Agent", "okhttp/4.12.0")
                    .build()

                safeClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        error("HTTP ${resp.code} from $host")
                    }
                    val body = resp.peekBody(256L * 1024L).string()
                    val root = json.parseToJsonElement(body).jsonObject
                    val deviceId = root["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: error("Missing device id in WARP registration response from $host")
                    val token = root["token"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: error("Missing access token in WARP registration response from $host")
                    val config = root["config"]?.jsonObject
                    val iface = config?.get("interface")?.jsonObject?.get("addresses")?.jsonObject
                    val v4 = iface?.get("v4")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "172.16.0.2"
                    val v6 = iface?.get("v6")?.jsonPrimitive?.contentOrNull ?: ""
                    val firstPeer = runCatching { config?.get("peers")?.jsonArray?.firstOrNull()?.jsonObject }.getOrNull()
                    val peerPubKey = firstPeer?.get("public_key")?.jsonPrimitive?.contentOrNull
                        ?.takeIf { it.isNotBlank() }
                        ?: "bmXOC+F1FxEMF9dyiK2H5/1SUtzH0JuVo51h2wPfgyo="
                    val peerEndpoint = firstPeer?.get("endpoint")?.jsonObject
                    val epV4 = peerEndpoint?.get("v4")?.jsonPrimitive?.contentOrNull
                        ?.takeIf { it.isNotBlank() }
                        ?: "162.159.198.1:2408"
                    val epV6 = peerEndpoint?.get("v6")?.jsonPrimitive?.contentOrNull
                        ?.takeIf { it.isNotBlank() }
                        ?: "[2606:4700:d0::a29f:c001]:2408"
                    val clientIdB64 = config?.get("client_id")?.jsonPrimitive?.contentOrNull.orEmpty()
                    val reservedCsv = decodeReservedCsv(clientIdB64)
                    Result.success(
                        WarpKey(
                            id = "${protocolTag.lowercase()}-${System.currentTimeMillis()}",
                            protocolTag = protocolTag,
                            deviceId = deviceId,
                            accessToken = token,
                            privateKey = privB64,
                            publicKey = pubB64,
                            peerPublicKey = peerPubKey,
                            endpointV4 = epV4,
                            endpointV6 = epV6,
                            clientAddressV4 = v4,
                            clientAddressV6 = v6,
                            reservedCsv = reservedCsv,
                            createdAtEpochMs = System.currentTimeMillis(),
                        ),
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Result.failure(t)
            }
            if (attempt.isSuccess) return@withContext attempt
            lastError = attempt.exceptionOrNull()
        }

        Result.failure(lastError ?: IllegalStateException("ثبت کلید WARP ناموفق بود"))
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun decodeReservedCsv(clientIdB64: String): String {
        if (clientIdB64.isBlank()) return "0,0,0"
        return runCatching {
            val bytes = Base64.Default.decode(clientIdB64.trim())
            if (bytes.size >= 3) {
                "${bytes[0].toInt() and 0xFF},${bytes[1].toInt() and 0xFF},${bytes[2].toInt() and 0xFF}"
            } else {
                "0,0,0"
            }
        }.getOrDefault("0,0,0")
    }

    /**
     * Generates a cryptographically valid RFC 7748 Curve25519 (X25519) keypair so the registered
     * WireGuard/WARP public key mathematically matches the stored private key.
     */
    @OptIn(ExperimentalEncodingApi::class)
    private fun generateX25519KeyPair(): Pair<String, String> {
        val rng = SecureRandom()
        val priv = ByteArray(32).also { rng.nextBytes(it) }
        return try {
            priv[0] = (priv[0].toInt() and 248).toByte()
            priv[31] = ((priv[31].toInt() and 127) or 64).toByte()
            val pub = x25519BasePointMultiply(priv)
            Base64.Default.encode(priv) to Base64.Default.encode(pub)
        } finally {
            priv.fill(0)
        }
    }

    private fun x25519BasePointMultiply(clampedPriv: ByteArray): ByteArray {
        val p = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19L))
        val a24 = BigInteger.valueOf(121665L)
        val scalar = BigInteger(1, clampedPriv.reversedArray())
        val u = BigInteger.valueOf(9L)

        var x2 = BigInteger.ONE
        var z2 = BigInteger.ZERO
        var x3 = u
        var z3 = BigInteger.ONE
        var swap = 0

        for (t in 254 downTo 0) {
            val kt = if (scalar.testBit(t)) 1 else 0
            swap = swap xor kt
            if (swap != 0) {
                val tx = x2; x2 = x3; x3 = tx
                val tz = z2; z2 = z3; z3 = tz
            }
            swap = kt

            val a = x2.add(z2).mod(p)
            val aa = a.multiply(a).mod(p)
            val b = x2.subtract(z2).mod(p)
            val bb = b.multiply(b).mod(p)
            val e = aa.subtract(bb).mod(p)
            val c = x3.add(z3).mod(p)
            val d = x3.subtract(z3).mod(p)
            val da = d.multiply(a).mod(p)
            val cb = c.multiply(b).mod(p)

            val sumDaCb = da.add(cb).mod(p)
            val diffDaCb = da.subtract(cb).mod(p)
            x3 = sumDaCb.multiply(sumDaCb).mod(p)
            z3 = u.multiply(diffDaCb.multiply(diffDaCb).mod(p)).mod(p)
            x2 = aa.multiply(bb).mod(p)
            z2 = e.multiply(aa.add(a24.multiply(e)).mod(p)).mod(p)
        }

        if (swap != 0) {
            val tx = x2; x2 = x3; x3 = tx
            val tz = z2; z2 = z3; z3 = tz
        }

        val res = x2.multiply(z2.modPow(p.subtract(BigInteger.TWO), p)).mod(p)
        val bigEndian = res.toByteArray()
        val out = ByteArray(32)
        // Convert positive BigInteger big-endian bytes to 32-byte little-endian RFC 7748 encoding
        var srcIdx = bigEndian.size - 1
        var dstIdx = 0
        while (srcIdx >= 0 && dstIdx < 32) {
            out[dstIdx++] = bigEndian[srcIdx--]
        }
        return out
    }
}
