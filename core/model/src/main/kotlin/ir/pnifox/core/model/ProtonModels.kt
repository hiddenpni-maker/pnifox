package ir.pnifox.core.model

import kotlinx.serialization.Serializable

@Serializable
data class ProtonServerInfo(
    val name: String,
    val country: String = "",
    val city: String = "",
    val entryIp: String = "",
    val load: Int = 0,
    val tier: Int = 0,
)

@Serializable
data class ProtonAccountStatus(
    val loggedIn: Boolean = false,
    val username: String = "",
    val plan: String = "",
    val serverCount: Int = 0,
    val certExpiresAt: String = "",
    val countries: List<String> = emptyList(),
)

@Serializable
data class ProtonConnectSnapshot(
    val server: String = "",
    val country: String = "",
    val city: String = "",
    val entryIp: String = "",
    val transport: String = "warp-wg",
) {
    fun displayEndpointLabel(): String {
        val modeLabel = when (transport.lowercase()) {
            "stealth-openrung" -> "Stealth • OpenRung"
            "stealth" -> "Stealth TLS"
            else -> "WARP UDP"
        }
        if (server.isBlank()) return "Proton VPN ($modeLabel)"
        val loc = listOf(country, city).filter { it.isNotBlank() }.joinToString("/")
        return if (loc.isNotBlank()) "Proton • $server ($loc • $modeLabel)" else "Proton • $server ($modeLabel)"
    }
}