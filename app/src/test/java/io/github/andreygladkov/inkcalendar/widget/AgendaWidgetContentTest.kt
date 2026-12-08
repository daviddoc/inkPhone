package io.github.andreygladkov.inkcalendar.widget

import io.github.andreygladkov.inkcalendar.Fixtures.TODAY
import io.github.andreygladkov.inkcalendar.Fixtures.ZONE
import io.github.andreygladkov.inkcalendar.Fixtures.at
import io.github.andreygladkov.inkcalendar.Fixtures.utcDay
import io.github.andreygladkov.inkcalendar.events.Occurrence
import java.time.Instant
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AgendaWidgetContentTest {
    private val now = Instant.ofEpochMilli(at(TODAY, 12))
    private val occurrences = listOf(
        occurrence("Past meeting", at(TODAY, 9), at(TODAY, 10)),
        occurrence("Lunch", at(TODAY, 11, 30), at(TODAY, 12, 30)),
        occurrence("Birthday", utcDay(TODAY), utcDay(TODAY.plusDays(1)), allDay = true),
        occurrence("Sync", at(TODAY.plusDays(1), 11), at(TODAY.plusDays(1), 12)),
        occurrence("Dentist", at(TODAY.plusDays(4), 16), at(TODAY.plusDays(4), 17)),
        occurrence("Too far", at(TODAY.plusDays(AgendaWidgetContent.DAYS_AHEAD + 2), 9), at(TODAY.plusDays(AgendaWidgetContent.DAYS_AHEAD + 2), 10)),
    )

    @Test fun groupsUpcomingEventsByDayAndDropsEndedOnes() {
        val content = buildContent(occurrences)
        assertNull(content.note)
        assertEquals(listOf(TODAY, TODAY.plusDays(1), TODAY.plusDays(4)), content.days.map { it.date })
        assertTrue(content.days[0].isToday)
        assertFalse(content.days[1].isToday)
        assertEquals(
            listOf(WidgetContent.Entry(null, "Birthday"), WidgetContent.Entry("11:30", "Lunch")),
            content.days[0].entries,
        )
        assertEquals(listOf(WidgetContent.Entry("11:00", "Sync")), content.days[1].entries)
        assertEquals(listOf(WidgetContent.Entry("16:00", "Dentist")), content.days[2].entries)
    }

    @Test fun emptyAndNoAccessProduceNotes() {
        val empty = buildContent(emptyList())
        assertTrue(empty.days.isEmpty())
        assertEquals("No events", empty.note)

        val noAccess = buildContent(null)
        assertTrue(noAccess.days.isEmpty())
        assertEquals("No access", noAccess.note)
    }

    @Test fun nextChangeMatchesEarliestEndOrMidnight() {
        assertEquals(Instant.ofEpochMilli(at(TODAY, 12, 30)), AgendaWidgetContent.nextChange(now, ZONE, occurrences))
        assertEquals(TODAY.plusDays(1).atStartOfDay(ZONE).toInstant(), AgendaWidgetContent.nextChange(now, ZONE, null))
    }

    private fun buildContent(list: List<Occurrence>?) = AgendaWidgetContent.build(
        now = now,
        zone = ZONE,
        occurrences = list,
        header = "Thu, Nov 26",
        dayLabel = { date -> date.toString() },
        entryTime = { occ, date ->
            if (occ.takesWholeDay(date, ZONE)) null else "%02d:%02d".format(occ.start(ZONE).hour, occ.start(ZONE).minute)
        },
        entryTitle = { it.title.ifBlank { "(No title)" } },
        noAccessNote = "No access",
        emptyNote = "No events",
    )

    private fun occurrence(title: String, begin: Long, end: Long, allDay: Boolean = false) =
        Occurrence(1, begin, end, allDay, title, 1, "", "", "", repeats = false)
}
