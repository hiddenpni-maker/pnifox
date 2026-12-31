package ir.pnifox.core.vpn

/**
 * Accumulates byte deltas across short polling ticks so DB writes and TalkBack UI
 * emissions can be batched without losing traffic accounting or skewing speeds.
 */
class TrafficTelemetryBatcher(
    private val dbFlushTicks: Int = 20,
    private val dbFlushByteThreshold: Long = 2L * 1024L * 1024L,
    private val uiPollIntervalMs: Long = 1500L,
) {
    private var pendingDbRx: Long = 0L
    private var pendingDbTx: Long = 0L
    private var dbTicks: Int = 0

    private var pendingUiRx: Long = 0L
    private var pendingUiTx: Long = 0L
    private var uiTicks: Int = 0

    data class BatchFlush(
        val rxDelta: Long,
        val txDelta: Long,
        val rxBps: Long,
        val txBps: Long,
    )

    @Synchronized
    fun recordTick(rxDelta: Long, txDelta: Long) {
        val safeRx = rxDelta.coerceAtLeast(0L)
        val safeTx = txDelta.coerceAtLeast(0L)
        pendingDbRx += safeRx
        pendingDbTx += safeTx
        dbTicks++
        pendingUiRx += safeRx
        pendingUiTx += safeTx
        uiTicks++
    }

    @Synchronized
    fun popUiUpdateIfDue(touchExplorationEnabled: Boolean): BatchFlush? {
        val targetTicks = if (touchExplorationEnabled) 4 else 1
        if (uiTicks < targetTicks) return null
        return popRemainingUi()
    }

    @Synchronized
    fun popRemainingUi(): BatchFlush? {
        if (uiTicks == 0 && pendingUiRx == 0L && pendingUiTx == 0L) return null
        val rx = pendingUiRx
        val tx = pendingUiTx
        val elapsedMs = (uiTicks.coerceAtLeast(1) * uiPollIntervalMs).coerceAtLeast(1L)
        pendingUiRx = 0L
        pendingUiTx = 0L
        uiTicks = 0
        return BatchFlush(
            rxDelta = rx,
            txDelta = tx,
            rxBps = (rx * 1000L) / elapsedMs,
            txBps = (tx * 1000L) / elapsedMs,
        )
    }

    @Synchronized
    fun popDbFlushIfDue(): Pair<Long, Long>? {
        if (pendingDbRx == 0L && pendingDbTx == 0L) {
            dbTicks = 0
            return null
        }
        if (dbTicks < dbFlushTicks && (pendingDbRx + pendingDbTx) < dbFlushByteThreshold) {
            return null
        }
        return popRemainingDb()
    }

    @Synchronized
    fun popRemainingDb(): Pair<Long, Long>? {
        val rx = pendingDbRx
        val tx = pendingDbTx
        pendingDbRx = 0L
        pendingDbTx = 0L
        dbTicks = 0
        return if (rx > 0L || tx > 0L) rx to tx else null
    }
}
