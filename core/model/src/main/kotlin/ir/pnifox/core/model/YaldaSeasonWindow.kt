package ir.pnifox.core.model

import java.util.Calendar
import java.util.TimeZone

/**
 * Pure time-window gate for the Shab-e Yalda seasonal snowfall overlay.
 *
 * Active ONLY during the Yalda window in Iran Standard Time (`Asia/Tehran`):
 * - Starts: Dec 20 at 18:00 IRST (evening of 29 Azar, hours before Yalda night)
 * - Ends:   Dec 22 at 23:59:59 IRST (end of 1 Dey)
 *
 * Uses zero persistent flags or preferences so reinstalling the app outside
 * this exact date window never re-triggers the animation.
 */
object YaldaSeasonWindow {
    private val tehranTimeZone: TimeZone = TimeZone.getTimeZone("Asia/Tehran")

    fun isYaldaActive(nowEpochMs: Long = System.currentTimeMillis()): Boolean {
        val cal = Calendar.getInstance(tehranTimeZone).apply {
            timeInMillis = nowEpochMs
        }
        val month = cal.get(Calendar.MONTH)
        if (month != Calendar.DECEMBER) return false
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        return when (day) {
            20 -> hour >= 18
            21, 22 -> true
            else -> false
        }
    }
}
