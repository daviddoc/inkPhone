package io.github.andreygladkov.inkcalendar.widget

import android.content.Context
import io.github.andreygladkov.inkcalendar.R
import io.github.andreygladkov.inkcalendar.events.EventFormat
import io.github.andreygladkov.inkcalendar.events.Occurrence
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class AgendaWidgetContent(
    val today: LocalDate,
    val header: String,
    val days: List<DaySection>,
    val note: String?,
) {
    data class DaySection(
        val date: LocalDate,
        val label: String,
        val isToday: Boolean,
        val entries: List<WidgetContent.Entry>,
    )

    companion object {
        const val DAYS_AHEAD = 14L

        /** [occurrences] is null without access to the calendar. */
        fun of(
            context: Context,
            now: Instant,
            zone: ZoneId,
            occurrences: List<Occurrence>?,
            format: EventFormat = EventFormat(context, zone),
        ): AgendaWidgetContent {
            val today = now.atZone(zone).toLocalDate()
            val tomorrow = today.plusDays(1)
            val noTitle = context.getString(R.string.no_title)
            return build(
                now = now,
                zone = zone,
                occurrences = occurrences,
                header = format.day(today),
                dayLabel = { date ->
                    val base = format.compactDay(date)
                    when (date) {
                        today -> context.getString(R.string.day_today_suffix, base)
                        tomorrow -> context.getString(R.string.day_tomorrow_suffix, base)
                        else -> base
                    }
                },
                entryTime = { occ, date -> format.startOn(occ, date) },
                entryTitle = { it.title.ifBlank { noTitle } },
                noAccessNote = context.getString(R.string.widget_no_access),
                emptyNote = context.getString(R.string.no_events),
            )
        }

        internal fun build(
            now: Instant,
            zone: ZoneId,
            occurrences: List<Occurrence>?,
            header: String,
            dayLabel: (LocalDate) -> String,
            entryTime: (Occurrence, LocalDate) -> String?,
            entryTitle: (Occurrence) -> String,
            noAccessNote: String,
            emptyNote: String,
        ): AgendaWidgetContent {
            val today = now.atZone(zone).toLocalDate()
            val left = occurrences.orEmpty().filter { it.end > now.toEpochMilli() || it.allDay }
            val days = buildList {
                for (offset in 0L..DAYS_AHEAD) {
                    val date = today.plusDays(offset)
                    val onDay = Occurrence.onDay(left, date, zone)
                    if (onDay.isEmpty()) continue
                    add(
                        DaySection(
                            date = date,
                            label = dayLabel(date),
                            isToday = date == today,
                            entries = onDay.map { WidgetContent.Entry(entryTime(it, date), entryTitle(it)) },
                        ),
                    )
                }
            }
            val note = when {
                occurrences == null -> noAccessNote
                days.isEmpty() -> emptyNote
                else -> null
            }
            return AgendaWidgetContent(today, header, days, note)
        }

        fun nextChange(now: Instant, zone: ZoneId, occurrences: List<Occurrence>?): Instant =
            WidgetContent.nextChange(now, zone, occurrences)
    }
}
