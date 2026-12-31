package ir.pnifox.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class OpenRungRelayInfo(
    val id: String,
    @SerialName("country_code") val country: String = "",
    val region: String = "",
    val city: String = "",
    @SerialName("latency_ms") val latencyMs: Int = -1,
    @SerialName("has_reality") val hasReality: Boolean = true,
    @SerialName("has_wss") val hasWss: Boolean = false,
)

@Serializable
data class OpenRungConnectSnapshot(
    @SerialName("relay_id") val relayId: String = "",
    val country: String = "",
    val region: String = "",
    val city: String = "",
    val transport: String = "",
    @SerialName("broker_url") val broker: String = "",
    @SerialName("latency_ms") val latencyMs: Int = -1,
) {
    fun displayEndpointLabel(): String {
        if (relayId.isBlank()) return "OpenRung (VLESS Reality)"
        val loc = listOf(country, region.takeIf { city.isBlank() || !it.equals(city, ignoreCase = true) }.orEmpty(), city)
            .filter { it.isNotBlank() }
            .joinToString("/")
        val meta = listOfNotNull(
            loc.ifBlank { null },
            if (latencyMs >= 0) "${latencyMs}ms" else null,
            transport.trim().uppercase().ifBlank { null },
        ).joinToString(" • ")
        return if (meta.isNotBlank()) "OpenRung • $relayId ($meta)" else "OpenRung • $relayId"
    }
}
