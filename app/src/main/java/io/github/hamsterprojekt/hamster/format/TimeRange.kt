package io.github.hamsterprojekt.hamster.format

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.regex.Matcher
import java.util.regex.Pattern

/**
 * Start and end of a fact, either of which may be missing.
 *
 * Port of `Range` in hamster/lib/datetime.py. The regular expressions are
 * those of the desktop, written without the verbose mode, so that the phone
 * and the desktop read the same text the same way.
 */
data class TimeRange(val start: LocalDateTime?, val end: LocalDateTime?) {

    val isEmpty: Boolean get() = start == null && end == null

    /**
     * Text of the range. The start date is written only if the start does not
     * belong to [defaultDay]; the end date only if the end does not belong to
     * the same Hamster day as the start.
     */
    fun format(calendar: HamsterCalendar, defaultDay: LocalDate?, explicitNone: Boolean = true): String {
        val none = if (explicitNone) "--" else ""
        val startText: String
        val defaultEndDay: LocalDate?
        if (start != null) {
            startText = if (calendar.dayOf(start) != defaultDay) start.format(DATETIME_FMT) else start.format(TIME_FMT)
            defaultEndDay = calendar.dayOf(start)
        } else {
            startText = none
            defaultEndDay = defaultDay
        }
        val endText = when {
            end == null -> none
            calendar.dayOf(end) != defaultEndDay -> end.format(DATETIME_FMT)
            else -> end.format(TIME_FMT)
        }
        return if (endText.isNotEmpty()) "$startText - $endText" else startText
    }

    /** Result of [parseHead]: the range, and the text after it. */
    data class Parsed(val range: TimeRange, val rest: String)

    companion object {
        val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
        val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
        val DATETIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

        private const val DATE_PLAIN = """\d{4}-\d{2}-\d{2}"""

        private fun datePattern(n: String) = """(?<year$n>\d{4})-(?<month$n>\d{2})-(?<day$n>\d{2})"""

        private fun timePattern(n: String) =
            """(?<hour$n>[0-9](?=[,.:])|[0-1][0-9]|[2][0-3])[,.:]?(?<minute$n>[0-5][0-9])(?!\d?-\d{2}-\d{2})"""

        private fun datetimePattern(n: String) =
            """(?<whole$n>(?<!\d{2})(?<relative$n>--|[-+]\d{1,3})|(?<date$n>${datePattern(n)})?\s?${timePattern(n)})"""

        private val RANGE_PATTERN =
            "(${datetimePattern("1")}|(?<firstday>$DATE_PLAIN))" +
                "((?<separation>\\s?-\\s?|\\s)" +
                "(${datetimePattern("2")}|(?<lastday>$DATE_PLAIN)|(?<duration>(?<![+-])\\d{1,3})))?"

        // ( )? requires either the range alone, or a separator before the rest,
        // so that "10.00@cat" is not read as a time.
        private val HEAD = Pattern.compile("^$RANGE_PATTERN(\\s+(?<rest>.*?))?$", Pattern.DOTALL)

        /** A time: its own pattern, for [parseTime]. */
        private val TIME = Pattern.compile(timePattern(""))

        private sealed interface Moment {
            data class At(val dateTime: LocalDateTime) : Moment
            data class Relative(val minutes: Long) : Moment
        }

        private fun extract(m: Matcher, n: String, defaultDay: LocalDate, calendar: HamsterCalendar): Moment? {
            val hour = m.group("hour$n")
            val minute = m.group("minute$n")
            if (hour != null && minute != null) {
                val time = LocalTime.of(hour.toInt(), minute.toInt())
                val date = m.group("date$n")
                return if (date != null) {
                    Moment.At(LocalDateTime.of(LocalDate.parse(date, DATE_FMT), time))
                } else {
                    Moment.At(calendar.at(defaultDay, time))
                }
            }
            val relative = m.group("relative$n")
            return if (relative != null && relative != "--") Moment.Relative(relative.toLong()) else null
        }

        private fun resolve(moment: Moment?, ref: LocalDateTime): LocalDateTime? = when (moment) {
            null -> null
            is Moment.At -> moment.dateTime
            is Moment.Relative -> ref.plusMinutes(moment.minutes)
        }

        /**
         * Read a range at the start of [text], followed by whitespace and the rest.
         * Times without a date belong to [defaultDay]; the end defaults to the day of the start.
         * Relative times ("-15") are minutes from [ref].
         */
        fun parseHead(
            text: String,
            calendar: HamsterCalendar,
            defaultDay: LocalDate,
            ref: LocalDateTime = LocalDateTime.now(),
        ): Parsed {
            val m = HEAD.matcher(text)
            if (!m.find()) return Parsed(TimeRange(null, null), text)
            val rest = m.group("rest") ?: ""

            val firstDayText = m.group("firstday")
            val firstDay = firstDayText?.let { LocalDate.parse(it, DATE_FMT) }
            val start: LocalDateTime? = if (firstDay != null) {
                calendar.startOf(firstDay)
            } else {
                resolve(extract(m, "1", defaultDay, calendar), ref)
            }

            val lastDayText = m.group("lastday")
            val duration = m.group("duration")
            val end: LocalDateTime? = when {
                lastDayText != null -> calendar.endOf(LocalDate.parse(lastDayText, DATE_FMT))
                firstDay != null -> calendar.endOf(firstDay)
                duration != null -> start?.plusMinutes(duration.toLong())
                else -> {
                    val endDefaultDay = start?.let { calendar.dayOf(it) } ?: defaultDay
                    resolve(extract(m, "2", endDefaultDay, calendar), ref)
                }
            }
            return Parsed(TimeRange(start, end), rest)
        }

        /** A time of day typed by the user ("9:30", "0930"), or null. */
        fun parseTime(text: String): LocalTime? {
            val m = TIME.matcher(text.trim())
            if (!m.matches()) return null
            return LocalTime.of(m.group("hour").toInt(), m.group("minute").toInt())
        }
    }
}
