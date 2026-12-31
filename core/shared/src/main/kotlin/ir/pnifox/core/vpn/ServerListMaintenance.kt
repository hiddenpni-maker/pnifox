package ir.pnifox.core.vpn

import ir.pnifox.core.model.ProxyProfile
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * Shared batch operations for custom proxy profiles across Android & Desktop:
 * - Fast TCP reachability probe
 * - Deterministic sorting by pinned status + lowest latency
 * - Automated pruning of failed / dead servers
 */
object ServerListMaintenance {

    fun probeTcpConnectMs(host: String, port: Int, timeoutMs: Int = 2200): Int? = runCatching {
        val cleanHost = host.trim().removePrefix("[").removeSuffix("]")
        if (cleanHost.isBlank()) return null
        val boundedMs = timeoutMs.coerceAtLeast(200)
        val t0 = System.nanoTime()
        val resolvedAddr = CompletableFuture.supplyAsync {
            InetAddress.getByName(cleanHost)
        }.get(boundedMs.toLong(), TimeUnit.MILLISECONDS)
        val elapsedMs = ((System.nanoTime() - t0) / 1_000_000L).toInt()
        val remainingMs = (boundedMs - elapsedMs).coerceAtLeast(100)
        Socket().use { s ->
            s.connect(InetSocketAddress(resolvedAddr, port.coerceIn(1, 65535)), remainingMs)
        }
        ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
    }.getOrNull()

    fun sortByFastest(profiles: List<ProxyProfile>): List<ProxyProfile> {
        return profiles.sortedWith(
            compareByDescending<ProxyProfile> { it.isPinned }
                .thenBy { rankBucket(it.lastPingMs) }
                .thenBy { it.lastPingMs?.takeIf { ms -> ms > 0 } ?: Int.MAX_VALUE }
                .thenBy { it.name.lowercase() },
        )
    }

    /**
     * Sorts by fastest latency and stamps descending `updatedAtEpochMs` timestamps so DB / store
     * queries ordered by `isPinned DESC, updatedAtEpochMs DESC` persist the exact fastest-first order.
     */
    fun sortByFastestForPersistence(
        profiles: List<ProxyProfile>,
        baseEpochMs: Long = System.currentTimeMillis(),
    ): List<ProxyProfile> {
        val sorted = sortByFastest(profiles)
        val total = sorted.size
        return sorted.mapIndexed { idx, profile ->
            profile.copy(updatedAtEpochMs = baseEpochMs + (total - idx))
        }
    }

    private fun rankBucket(pingMs: Int?): Int = when {
        pingMs != null && pingMs > 0 -> 0
        pingMs == null -> 1
        else -> 2 // timed out / failed (< 0)
    }

    data class PruneResult(
        val surviving: List<ProxyProfile>,
        val removed: List<ProxyProfile>,
        val nextActiveProfileId: String?,
    )

    fun partitionDeadProfiles(
        profiles: List<ProxyProfile>,
        activeProfileId: String?,
    ): PruneResult {
        val removed = profiles.filter { !it.isPinned && it.lastPingMs != null && it.lastPingMs!! < 0 }
        val removedIds = removed.map { it.id }.toSet()
        val surviving = sortByFastest(profiles.filterNot { it.id in removedIds })
        val nextActive = when {
            activeProfileId != null && activeProfileId !in removedIds -> activeProfileId
            else -> surviving.firstOrNull()?.id
        }
        return PruneResult(
            surviving = surviving,
            removed = removed,
            nextActiveProfileId = nextActive,
        )
    }
}
