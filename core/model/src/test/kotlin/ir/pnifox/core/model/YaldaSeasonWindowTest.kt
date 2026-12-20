package ir.pnifox.core.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class YaldaSeasonWindowTest {

    private fun tehranMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0, second: Int = 0): Long {
        return Calendar.getInstance(TimeZone.getTimeZone("Asia/Tehran")).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, second)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun `yalda window activates only between Dec 20 18-00 and Dec 22 23-59 Tehran time`() {
        assertFalse(YaldaSeasonWindow.isYaldaActive(tehranMillis(2026, Calendar.DECEMBER, 20, 17, 59, 59)))
        assertTrue(YaldaSeasonWindow.isYaldaActive(tehranMillis(2026, Calendar.DECEMBER, 20, 18, 0, 0)))
        assertTrue(YaldaSeasonWindow.isYaldaActive(tehranMillis(2026, Calendar.DECEMBER, 21, 22, 30, 0)))
        assertTrue(YaldaSeasonWindow.isYaldaActive(tehranMillis(2026, Calendar.DECEMBER, 22, 23, 59, 59)))
        assertFalse(YaldaSeasonWindow.isYaldaActive(tehranMillis(2026, Calendar.DECEMBER, 23, 0, 0, 0)))
        assertFalse(YaldaSeasonWindow.isYaldaActive(tehranMillis(2026, Calendar.JULY, 15, 12, 0, 0)))
    }
}
