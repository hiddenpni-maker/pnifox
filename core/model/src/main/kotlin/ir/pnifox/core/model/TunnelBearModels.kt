package ir.pnifox.core.model

import kotlinx.serialization.Serializable

@Serializable
data class TunnelBearServerOption(
    val id: String,
    val name: String,
    val countryCode: String = "",
    val host: String,
    val port: Int = 443,
    val proto: String = "udp",
    val cipher: String = "",
    val dataCiphers: List<String> = emptyList(),
    val auth: String = "",
    val caPem: String = "",
    val certPem: String = "",
    val keyPem: String = "",
    val tlsAuthPem: String = "",
    val tlsCryptPem: String = "",
    val keyDirection: String = "",
)

@Serializable
data class TunnelBearConnectSnapshot(
    val serverName: String = "",
    val countryCode: String = "",
    val host: String = "",
    val port: Int = 443,
    val transport: String = "openrung",
) {
    fun displayEndpointLabel(): String {
        val modeLabel = when (transport.lowercase()) {
            "openrung" -> "via OpenRung"
            "warp" -> "via WARP"
            else -> "Direct"
        }
        if (serverName.isBlank() && host.isBlank()) return "TunnelBear ($modeLabel)"
        val label = serverName.ifBlank { host }
        val loc = countryCode.takeIf { it.isNotBlank() }?.let { "$it • " }.orEmpty()
        return "TunnelBear • $loc$label ($modeLabel)"
    }
}
