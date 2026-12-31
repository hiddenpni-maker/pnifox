package ir.pnifox.core.vpn

import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.model.TunnelState

/**
 * Builds a shareable, secret-redacted diagnostic report suitable for pasting into
 * GitHub Issue bug reports without leaking tokens, keys, passwords, or URLs.
 */
object DiagnosticReportBuilder {

    private val bearerRegex = Regex("""(?i)\b((?:Bearer|Basic)\s+)[A-Za-z0-9._\-+/=]+""")
    private val keyValueRegex = Regex(
        """(?i)("?(?:secret|auth_?key|private_?key|preshared_?key|api_?key|access_?token|refresh_?token|client_?secret|ssh_?password|socks_?pass|x-local-token|x-auth-token|authorization|set-cookie|cookie|passphrase|jwt|password|token|api_?relay|upstream_?proxy|session_?token|captcha|clipboard)"?\s*[:=]\s*"?)([^\s"',}]+)""",
    )
    private val userInfoUriRegex = Regex("""([a-zA-Z][a-zA-Z0-9+.-]*://)([^/\s@]+)@""")

    fun sanitizeText(raw: String): String {
        if (raw.isEmpty()) return raw
        var out = bearerRegex.replace(raw) { "${it.groupValues[1]}***" }
        out = keyValueRegex.replace(out) { "${it.groupValues[1]}***" }
        out = userInfoUriRegex.replace(out) { "${it.groupValues[1]}***@" }
        return out
    }

    fun build(
        platform: String,
        appVersion: String,
        tunnelState: TunnelState,
        appSettings: AppSettings,
        binaryStatuses: List<Pair<String, Boolean>>,
        recentLogs: List<String>,
        extraFields: Map<String, String> = emptyMap(),
    ): String = buildString {
        appendLine("## pnifox Diagnostics Report")
        appendLine("- Platform: $platform")
        appendLine("- App Version: v$appVersion")
        appendLine("- Active Section: ${appSettings.activeSection.name}")
        appendLine("- Connection Mode: ${appSettings.connectionMode.name} | Tunnel State: ${describeTunnelState(tunnelState)}")
        appendLine("- Routing: bypassIran=${appSettings.bypassIranEnabled}, bypassLan=${appSettings.bypassPrivateLanEnabled}, blockAds=${appSettings.blockAdsEnabled}, allowLan=${appSettings.allowLan}")
        extraFields.forEach { (k, v) ->
            appendLine("- ${sanitizeText(k)}: ${sanitizeText(v)}")
        }
        val readyBins = binaryStatuses.filter { it.second }.joinToString(", ") { it.first }
        val missingBins = binaryStatuses.filterNot { it.second }.joinToString(", ") { it.first }
        appendLine("- Binaries Ready: ${readyBins.ifBlank { "none" }}")
        if (missingBins.isNotBlank()) {
            appendLine("- Binaries Missing: $missingBins")
        }
        appendLine()
        appendLine("### Recent Sanitized Logs")
        appendLine("```text")
        if (recentLogs.isEmpty()) {
            appendLine("(no log entries recorded yet)")
        } else {
            recentLogs.takeLast(30).forEach { line ->
                appendLine(sanitizeText(line))
            }
        }
        appendLine("```")
    }.trim()

    private fun describeTunnelState(state: TunnelState): String = when (state) {
        TunnelState.Disconnected -> "Disconnected"
        is TunnelState.Connecting -> "Connecting (${state.section.name}: ${state.stageLabelEn})"
        is TunnelState.Connected -> "Connected (${state.engine.name}, socks=${state.localSocksPort}, ping=${state.pingMs ?: "-"}ms)"
        is TunnelState.Error -> "Error (${state.section.name}: ${state.error::class.java.simpleName})"
    }
}
