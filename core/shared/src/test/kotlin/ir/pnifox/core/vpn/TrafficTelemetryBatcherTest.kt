package ir.pnifox.core.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TrafficTelemetryBatcherTest {

    @Test
    fun `talkback mode throttles ui emission to four ticks while preserving byte totals`() {
        val batcher = TrafficTelemetryBatcher()

        batcher.recordTick(1_500L, 300L)
        assertNull(batcher.popUiUpdateIfDue(touchExplorationEnabled = true))

        batcher.recordTick(1_500L, 300L)
        assertNull(batcher.popUiUpdateIfDue(touchExplorationEnabled = true))

        batcher.recordTick(3_000L, 600L)
        assertNull(batcher.popUiUpdateIfDue(touchExplorationEnabled = true))

        batcher.recordTick(6_000L, 1_200L)
        val flush = batcher.popUiUpdateIfDue(touchExplorationEnabled = true)
        assertNotNull(flush)
        assertEquals(12_000L, flush!!.rxDelta)
        assertEquals(2_400L, flush.txDelta)
        // 4 ticks * 1500ms = 6000ms => 12_000 bytes in 6s = 2_000 B/s
        assertEquals(2_000L, flush.rxBps)
        assertEquals(400L, flush.txBps)
        assertNull(batcher.popRemainingUi())
    }

    @Test
    fun `standard mode emits ui update on every tick and clamps negative deltas`() {
        val batcher = TrafficTelemetryBatcher()

        batcher.recordTick(-50L, 1_500L)
        val flush = batcher.popUiUpdateIfDue(touchExplorationEnabled = false)
        assertNotNull(flush)
        assertEquals(0L, flush!!.rxDelta)
        assertEquals(1_500L, flush.txDelta)
        assertEquals(0L, flush.rxBps)
        assertEquals(1_000L, flush.txBps)
    }

    @Test
    fun `database flush batches small ticks until threshold or explicit remaining drain`() {
        val batcher = TrafficTelemetryBatcher(dbFlushTicks = 10, dbFlushByteThreshold = 131_072L)

        repeat(9) {
            batcher.recordTick(1_000L, 500L)
            assertNull(batcher.popDbFlushIfDue())
        }
        batcher.recordTick(1_000L, 500L)
        val tenthTickFlush = batcher.popDbFlushIfDue()
        assertEquals(10_000L to 5_000L, tenthTickFlush)
        assertNull(batcher.popRemainingDb())

        // Crossing byte threshold triggers immediate flush even on first tick
        batcher.recordTick(130_000L, 2_000L)
        assertEquals(130_000L to 2_000L, batcher.popDbFlushIfDue())

        // Remaining un-flushed partial traffic drains cleanly once on disconnect
        batcher.recordTick(400L, 100L)
        assertNull(batcher.popDbFlushIfDue())
        assertEquals(400L to 100L, batcher.popRemainingDb())
        assertNull(batcher.popRemainingDb())
    }
}
