package ir.pnifox.core.vpn

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.security.SecureRandom

enum class StunNatType(val titleEn: String, val titleFa: String, val gamingNoteEn: String, val gamingNoteFa: String) {
    OPEN(
        titleEn = "Open (NAT Type 1)",
        titleFa = "باز (NAT Type 1)",
        gamingNoteEn = "Direct public IP — best possible for matchmaking & voice chat",
        gamingNoteFa = "آی‌پی مستقیم عمومی — بهترین حالت ممکن برای مچ آنلاین و ویس‌چت",
    ),
    MODERATE_CONE(
        titleEn = "Moderate / Cone (NAT Type 2)",
        titleFa = "مناسب / Cone (NAT Type 2)",
        gamingNoteEn = "Consistent UDP mapping — works cleanly for PS5/Xbox/PC matches & voice",
        gamingNoteFa = "پورت UDP پایدار — عالی برای مچ آنلاین PS5/Xbox/PC و ویس‌چت",
    ),
    STRICT_SYMMETRIC(
        titleEn = "Strict / Symmetric (NAT Type 3)",
        titleFa = "سخت‌گیر / Symmetric (NAT Type 3)",
        gamingNoteEn = "Port changes per peer — may cause matchmaking or voice chat issues",
        gamingNoteFa = "تغییر پورت در هر اتصال — ممکن است در مچ‌میکینگ یا ویس‌چت اختلال ایجاد کند",
    ),
    UDP_BLOCKED(
        titleEn = "UDP Blocked / Filtered",
        titleFa = "UDP بسته یا فیلترشده",
        gamingNoteEn = "STUN UDP probes timed out — online UDP matches need a UDP-capable VPN",
        gamingNoteFa = "پاسخ UDP دریافت نشد — برای مچ آنلاین به تونل دارای UDP نیاز است",
    ),
    UNKNOWN(
        titleEn = "Partial / Unknown",
        titleFa = "نامشخص (پاسخ ناقص)",
        gamingNoteEn = "Only one STUN server replied — UDP works, full NAT symmetry unconfirmed",
        gamingNoteFa = "فقط یک سرور STUN پاسخ داد — UDP باز است اما تقارن NAT کامل مشخص نشد",
    ),
}

data class StunNatResult(
    val natType: StunNatType,
    val publicIp: String? = null,
    val publicPortPrimary: Int? = null,
    val publicPortSecondary: Int? = null,
    val localIp: String? = null,
    val udpRttMs: Int? = null,
)

/**
 * Lightweight RFC 5389 STUN Binding probe (pure Kotlin, zero dependencies, minSdk 24 safe).
 * Sends Binding Requests from a single local UDP socket to two independent STUN servers
 * (Cloudflare + Google) to classify Open (Type 1) / Cone (Type 2) / Symmetric (Type 3) / Blocked.
 */
object StunNatDetector {
    private const val STUN_MAGIC_COOKIE = 0x2112A442
    private const val STUN_BINDING_REQUEST = 0x0001
    private const val STUN_BINDING_RESPONSE = 0x0101
    private const val ATTR_MAPPED_ADDRESS = 0x0001
    private const val ATTR_XOR_MAPPED_ADDRESS = 0x0020

    private val stunServers = listOf(
        "stun.cloudflare.com" to 3478,
        "stun.l.google.com" to 19302,
        "stun1.l.google.com" to 19302,
    )

    suspend fun detect(timeoutMs: Int = 2200): StunNatResult = withContext(Dispatchers.IO) {
        val localIp = findLocalIpv4()
        val rng = SecureRandom()
        val replies = mutableListOf<Triple<String, Int, Int>>() // (mappedIp, mappedPort, rttMs)

        runCatching {
            DatagramSocket().use { socket ->
                socket.soTimeout = timeoutMs
                for ((host, port) in stunServers) {
                    if (replies.size >= 2) break
                    val reply = queryStunServer(socket, host, port, rng)
                    if (reply != null) {
                        replies += reply
                    }
                }
            }
        }

        if (replies.isEmpty()) {
            return@withContext StunNatResult(
                natType = StunNatType.UDP_BLOCKED,
                localIp = localIp,
            )
        }

        val first = replies[0]
        val second = replies.getOrNull(1)
        val avgRtt = replies.map { it.third }.average().toInt().coerceAtLeast(1)

        val natType = when {
            localIp != null && first.first == localIp -> StunNatType.OPEN
            second == null -> StunNatType.UNKNOWN
            first.first == second.first && first.second == second.second -> StunNatType.MODERATE_CONE
            else -> StunNatType.STRICT_SYMMETRIC
        }

        StunNatResult(
            natType = natType,
            publicIp = first.first,
            publicPortPrimary = first.second,
            publicPortSecondary = second?.second,
            localIp = localIp,
            udpRttMs = avgRtt,
        )
    }

    private fun queryStunServer(
        socket: DatagramSocket,
        host: String,
        port: Int,
        rng: SecureRandom,
    ): Triple<String, Int, Int>? = runCatching {
        val addr = InetAddress.getAllByName(host).firstOrNull { it is Inet4Address } ?: return@runCatching null
        val txId = ByteArray(12).also { rng.nextBytes(it) }
        val req = ByteArray(20)
        // Message Type: 0x0001 (Binding Request)
        req[0] = ((STUN_BINDING_REQUEST ushr 8) and 0xFF).toByte()
        req[1] = (STUN_BINDING_REQUEST and 0xFF).toByte()
        // Message Length: 0
        req[2] = 0
        req[3] = 0
        // Magic Cookie: 0x2112A442
        req[4] = ((STUN_MAGIC_COOKIE ushr 24) and 0xFF).toByte()
        req[5] = ((STUN_MAGIC_COOKIE ushr 16) and 0xFF).toByte()
        req[6] = ((STUN_MAGIC_COOKIE ushr 8) and 0xFF).toByte()
        req[7] = (STUN_MAGIC_COOKIE and 0xFF).toByte()
        // Transaction ID (12 bytes)
        System.arraycopy(txId, 0, req, 8, 12)

        val t0 = System.nanoTime()
        socket.send(DatagramPacket(req, req.size, InetSocketAddress(addr, port)))

        val buf = ByteArray(512)
        val respPacket = DatagramPacket(buf, buf.size)
        val origTimeout = runCatching { socket.soTimeout }.getOrDefault(1500).coerceAtLeast(200)
        val deadlineMs = System.currentTimeMillis() + origTimeout.toLong()
        var len = 0
        var matched = false
        try {
            while (!matched) {
                val remaining = (deadlineMs - System.currentTimeMillis()).toInt()
                if (remaining <= 0) break
                socket.soTimeout = remaining
                respPacket.length = buf.size
                socket.receive(respPacket)
                len = respPacket.length
                if (len < 20) continue
                val msgType = ((buf[0].toInt() and 0xFF) shl 8) or (buf[1].toInt() and 0xFF)
                if (msgType != STUN_BINDING_RESPONSE) continue
                var txMatch = true
                for (i in 0 until 12) {
                    if (buf[8 + i] != txId[i]) {
                        txMatch = false
                        break
                    }
                }
                if (txMatch) matched = true
            }
        } finally {
            runCatching { socket.soTimeout = origTimeout }
        }
        if (!matched) return@runCatching null
        val rttMs = ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)

        val bodyLen = ((buf[2].toInt() and 0xFF) shl 8) or (buf[3].toInt() and 0xFF)
        val end = minOf(len, 20 + bodyLen)
        var offset = 20
        var fallbackMapped: Pair<String, Int>? = null
        while (offset + 4 <= end) {
            val attrType = ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)
            val attrLen = ((buf[offset + 2].toInt() and 0xFF) shl 8) or (buf[offset + 3].toInt() and 0xFF)
            val valStart = offset + 4
            if (valStart + attrLen > end) break

            if (attrType == ATTR_XOR_MAPPED_ADDRESS && attrLen >= 8) {
                val family = buf[valStart + 1].toInt() and 0xFF
                if (family == 0x01) {
                    val xPort = ((buf[valStart + 2].toInt() and 0xFF) shl 8) or (buf[valStart + 3].toInt() and 0xFF)
                    val mappedPort = xPort xor (STUN_MAGIC_COOKIE ushr 16)
                    val ipBytes = byteArrayOf(
                        (buf[valStart + 4].toInt() xor ((STUN_MAGIC_COOKIE ushr 24) and 0xFF)).toByte(),
                        (buf[valStart + 5].toInt() xor ((STUN_MAGIC_COOKIE ushr 16) and 0xFF)).toByte(),
                        (buf[valStart + 6].toInt() xor ((STUN_MAGIC_COOKIE ushr 8) and 0xFF)).toByte(),
                        (buf[valStart + 7].toInt() xor (STUN_MAGIC_COOKIE and 0xFF)).toByte(),
                    )
                    val mappedIp = InetAddress.getByAddress(ipBytes).hostAddress ?: return@runCatching null
                    return@runCatching Triple(mappedIp, mappedPort, rttMs)
                }
            } else if (attrType == ATTR_MAPPED_ADDRESS && attrLen >= 8 && fallbackMapped == null) {
                val family = buf[valStart + 1].toInt() and 0xFF
                if (family == 0x01) {
                    val mappedPort = ((buf[valStart + 2].toInt() and 0xFF) shl 8) or (buf[valStart + 3].toInt() and 0xFF)
                    val ipBytes = buf.copyOfRange(valStart + 4, valStart + 8)
                    val mappedIp = InetAddress.getByAddress(ipBytes).hostAddress
                    if (mappedIp != null) fallbackMapped = mappedIp to mappedPort
                }
            }
            offset = valStart + ((attrLen + 3) and 3.inv())
        }
        fallbackMapped?.let { Triple(it.first, it.second, rttMs) }
    }.getOrNull()

    private fun findLocalIpv4(): String? = runCatching {
        val ifaces = NetworkInterface.getNetworkInterfaces() ?: return null
        while (ifaces.hasMoreElements()) {
            val nif = ifaces.nextElement()
            if (!nif.isUp || nif.isLoopback || nif.isVirtual) continue
            val addrs = nif.inetAddresses
            while (addrs.hasMoreElements()) {
                val a = addrs.nextElement()
                if (a is Inet4Address && !a.isLoopbackAddress) {
                    return a.hostAddress
                }
            }
        }
        null
    }.getOrNull()
}
