package io.github.stephenjoy98.common.localization

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The ways to write a date: ISO 8601, and J to Q of https://docs.oracle.com/cd/E41183_01/DR/Date_Format_Types.html, where O, P and Q
 * are L, M and N once the year has four digits. It always has: "28, Jan 31" can be misread. As there, a day has a leading zero
 * beside a short month and none beside a whole one.
 *
 * [pattern] is what's stored: readable, and the same for every app and version. Never change one that has been released.
 */
enum class DateFormat(val pattern: String) {
    /** 2028-01-31 */
    ISO("yyyy-MM-dd"),
    /** J: 31 January, 2028 */
    DAY_MONTH_YEAR("d MMMM, yyyy"),
    /** K: 2028, January 31 */
    YEAR_MONTH_DAY("yyyy, MMMM d"),
    /** L and O: Jan 31, 2028 */
    MON_DAY_YEAR("MMM dd, yyyy"),
    /** M and P: 31 Jan, 2028 */
    DAY_MON_YEAR("dd MMM, yyyy"),
    /** N and Q: 2028, Jan 31 */
    YEAR_MON_DAY("yyyy, MMM dd");

    fun show(d: LocalDate, locale: Locale = Locale.getDefault()): String {
        val day = "%02d".format(Locale.ROOT, d.dayOfMonth)
        return when (this) {
            ISO -> d.toString()
            DAY_MONTH_YEAR -> "${d.dayOfMonth} ${month(d, locale)}, ${d.year}"
            YEAR_MONTH_DAY -> "${d.year}, ${month(d, locale)} ${d.dayOfMonth}"
            MON_DAY_YEAR -> "${short(d, locale)} $day, ${d.year}"
            DAY_MON_YEAR -> "$day ${short(d, locale)}, ${d.year}"
            YEAR_MON_DAY -> "${d.year}, ${short(d, locale)} $day"
        }
    }

    private fun month(d: LocalDate, locale: Locale) = d.format(DateTimeFormatter.ofPattern("MMMM", locale))

    /** In English the first three letters, and all of a month with four (June, July). Other languages have their own ways. */
    private fun short(d: LocalDate, locale: Locale): String =
        if (locale.language == "en") month(d, locale).let { if (it.length <= 4) it else it.take(3) } else d.format(DateTimeFormatter.ofPattern("MMM", locale))

    companion object {
        /** The format with this [pattern], or null for one that isn't known here. */
        fun of(pattern: String?): DateFormat? = entries.firstOrNull { it.pattern == pattern }
    }
}

/** The format chosen now. It's Compose state, so every date on the screen follows when it changes; reading it elsewhere is fine too. */
object Dates {
    var format by mutableStateOf(DateFormat.ISO)
        internal set

    /** Whether the app has the Localization page. Without it, app-common's own pages write dates the phone's way, as before. */
    internal var chosenHere = false

    fun show(d: LocalDate): String = format.show(d)
}
