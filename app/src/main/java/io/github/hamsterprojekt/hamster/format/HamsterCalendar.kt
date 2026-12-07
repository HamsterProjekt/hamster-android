package io.github.hamsterprojekt.hamster.format

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Hamster days. A Hamster day starts at [dayStart] (5:30 by default, as the
 * desktop setting `day-start-minutes`) and ends when the next one starts, so
 * work done just after midnight belongs to the day before.
 *
 * Port of `hday`, `datetime.hday()` and `datetime.from_day_time()` in
 * hamster/lib/datetime.py.
 */
data class HamsterCalendar(val dayStart: LocalTime = DEFAULT_DAY_START) {

    /** The Hamster day [moment] belongs to. */
    fun dayOf(moment: LocalDateTime): LocalDate =
        if (moment.toLocalTime() < dayStart) moment.toLocalDate().minusDays(1) else moment.toLocalDate()

    /** The moment at [time] of Hamster day [day]: early-morning times fall on the next civil date. */
    fun at(day: LocalDate, time: LocalTime): LocalDateTime =
        if (time < dayStart) LocalDateTime.of(day.plusDays(1), time) else LocalDateTime.of(day, time)

    fun startOf(day: LocalDate): LocalDateTime = at(day, dayStart)

    fun endOf(day: LocalDate): LocalDateTime = at(day.plusDays(1), dayStart)

    companion object {
        val DEFAULT_DAY_START: LocalTime = LocalTime.of(5, 30)
    }
}
