package io.github.andreygladkov.inkcalendar.events

import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** For an all-day event only the dates count, and [end]'s date is the last day the event takes. */
data class EventDraft(
    val title: String,
    val allDay: Boolean,
    val start: LocalDateTime,
    val end: LocalDateTime,
    val calendarId: Long,
    val reminders: List<Int> = emptyList(),
    val location: String = "",
    val notes: String = "",
    val rrule: String = "",
) {
    val endsBeforeItStarts: Boolean get() = if (allDay) end.toLocalDate() < start.toLocalDate() else end < start

    /** RFC 5545 duration required by Android's CalendarProvider whenever [rrule] is non-empty. */
    fun durationRfc5545(zone: ZoneId): String {
        if (allDay) {
            val days = ChronoUnit.DAYS.between(start.toLocalDate(), end.toLocalDate()).coerceAtLeast(0) + 1
            return "P${days}D"
        }
        val seconds = Duration.between(start.atZone(zone).toInstant(), end.atZone(zone).toInstant()).seconds.coerceAtLeast(0)
        return "PT${seconds}S"
    }

    companion object {
        val REMINDER_PRESETS: List<Int> = listOf(0, 10, 30, 60, 24 * 60)
        const val REPEAT_NONE = ""
        const val REPEAT_DAILY = "FREQ=DAILY"
        const val REPEAT_WEEKLY = "FREQ=WEEKLY"
        const val REPEAT_MONTHLY = "FREQ=MONTHLY"
        const val REPEAT_YEARLY = "FREQ=YEARLY"
        val REPEAT_PRESETS: List<String> = listOf(REPEAT_NONE, REPEAT_DAILY, REPEAT_WEEKLY, REPEAT_MONTHLY, REPEAT_YEARLY)

        fun of(occurrence: Occurrence, reminders: List<Int>, zone: ZoneId) = EventDraft(
            title = occurrence.title,
            allDay = occurrence.allDay,
            start = occurrence.start(zone),
            end = if (occurrence.allDay) occurrence.lastDay(zone).atStartOfDay() else occurrence.finish(zone),
            calendarId = occurrence.calendarId,
            reminders = reminders.distinct().sorted(),
            location = occurrence.location,
            notes = occurrence.notes,
            rrule = occurrence.rrule,
        )
    }
}
