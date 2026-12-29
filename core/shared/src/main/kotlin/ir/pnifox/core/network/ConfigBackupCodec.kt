package ir.pnifox.core.network

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import ir.pnifox.core.model.ProxyProfile
import ir.pnifox.core.model.SubscriptionGroup
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

@Serializable
data class PnifoxBackupBundle(
    val version: Int = 1,
    val app: String = "pnifox",
    val exportedAtEpochMs: Long = System.currentTimeMillis(),
    val profiles: List<ProxyProfile> = emptyList(),
    val subscriptions: List<SubscriptionGroup> = emptyList(),
    val customDirectRules: String = "",
    val customBlockRules: String = "",
    val localDns: String = "1.1.1.1",
    val antiSanctionDns: String = "178.22.122.100",
    val bypassIranEnabled: Boolean = true,
    val bypassPrivateLanEnabled: Boolean = true,
    val blockAdsEnabled: Boolean = false,
)

/**
 * Cross-platform backup serializer & QR payload codec shared between Android and Windows Desktop.
 * Supports human-readable JSON files as well as compact `pnifox://backup/v1/...` GZIP QR strings.
 */
object ConfigBackupCodec {

    private const val QR_PREFIX = "pnifox://backup/v1/"

    private val compactJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
    }

    private val prettyJson = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun exportJson(bundle: PnifoxBackupBundle, pretty: Boolean = true): String {
        return if (pretty) prettyJson.encodeToString(bundle) else compactJson.encodeToString(bundle)
    }

    @OptIn(ExperimentalEncodingApi::class)
    fun exportShareToken(bundle: PnifoxBackupBundle): String {
        val raw = compactJson.encodeToString(bundle).toByteArray(Charsets.UTF_8)
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { gz -> gz.write(raw) }
        val b64 = Base64.UrlSafe.encode(baos.toByteArray()).trimEnd('=')
        return "$QR_PREFIX$b64"
    }

    /**
     * Parses either:
     * 1) `pnifox://backup/v1/<gzip-base64url>`
     * 2) Full [PnifoxBackupBundle] JSON
     * 3) Bare JSON array of [ProxyProfile]
     */
    @OptIn(ExperimentalEncodingApi::class)
    fun parseBackup(raw: String): Result<PnifoxBackupBundle> = runCatching {
        val cleaned = raw.trim()
        require(cleaned.isNotEmpty()) { "Backup text is empty" }
        val jsonText = when {
            cleaned.startsWith(QR_PREFIX, ignoreCase = true) -> {
                val b64Raw = cleaned.substring(QR_PREFIX.length).replace(Regex("\\s+"), "")
                require(b64Raw.isNotBlank()) { "Backup QR token is empty" }
                val rem = b64Raw.length % 4
                val padded = if (rem == 0) b64Raw else b64Raw + "=".repeat(4 - rem)
                val compressed = Base64.UrlSafe.decode(padded)
                GZIPInputStream(ByteArrayInputStream(compressed)).use { gz ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    val maxBytes = 4 * 1024 * 1024
                    while (true) {
                        val n = gz.read(buf)
                        if (n < 0) break
                        total += n
                        require(total <= maxBytes) { "Backup payload exceeds maximum allowed size" }
                        out.write(buf, 0, n)
                    }
                    out.toString(Charsets.UTF_8.name())
                }
            }
            cleaned.startsWith("[") -> {
                val list = compactJson.decodeFromString<List<ProxyProfile>>(cleaned)
                return@runCatching sanitizeBundle(PnifoxBackupBundle(profiles = list))
            }
            cleaned.startsWith("{") -> cleaned
            else -> error("Unsupported backup format (expected JSON or pnifox://backup/v1/...)")
        }
        val decoded = compactJson.decodeFromString<PnifoxBackupBundle>(jsonText)
        sanitizeBundle(decoded)
    }

    private fun sanitizeBundle(bundle: PnifoxBackupBundle): PnifoxBackupBundle {
        val cleanProfiles = bundle.profiles
            .filter { p ->
                val isRawJson = p.rawUri.trimStart().startsWith("{")
                val isAether = p.protocol == ir.pnifox.core.model.ProxyProtocol.AETHER
                isRawJson || isAether || (p.address.isNotBlank() && p.port in 1..65535)
            }
            .map { p ->
                if (p.id.isBlank()) p.copy(id = UUID.randomUUID().toString()) else p
            }
            .distinctBy { p ->
                if (p.address.isNotBlank() && p.port in 1..65535) {
                    "${p.address}:${p.port}:${p.protocol}:${p.secret}"
                } else {
                    "${p.protocol}:${p.rawUri.ifBlank { p.id }}"
                }
            }
        val cleanSubs = bundle.subscriptions
            .filter { it.url.startsWith("http://", ignoreCase = true) || it.url.startsWith("https://", ignoreCase = true) }
            .map { s ->
                if (s.id.isBlank()) s.copy(id = UUID.randomUUID().toString()) else s
            }
            .distinctBy { it.url.lowercase() }
        return bundle.copy(profiles = cleanProfiles, subscriptions = cleanSubs)
    }

    /**
     * Generates a monochrome QR code bit matrix [y][x] for cross-platform rendering in Jetpack Compose.
     */
    fun generateQrMatrix(content: String, sizePx: Int = 240): List<BooleanArray> {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.MARGIN to 1,
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        return List(matrix.height) { y ->
            BooleanArray(matrix.width) { x -> matrix.get(x, y) }
        }
    }
}
