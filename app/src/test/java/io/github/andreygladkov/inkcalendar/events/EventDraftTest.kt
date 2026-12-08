package io.github.andreygladkov.inkcalendar.events

import io.github.andreygladkov.inkcalendar.Fixtures.TODAY
import io.github.andreygladkov.inkcalendar.Fixtures.ZONE
import io.github.andreygladkov.inkcalendar.Fixtures.at
import io.github.andreygladkov.inkcalendar.Fixtures.utcDay
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EventDraftTest {
    @Test fun draftCopiesAllFieldsFromOccurrence() {
        val occ = Occurrence(
            eventId = 5,
            begin = at(TODAY, 14),
            end = at(TODAY, 15, 30),
            allDay = false,
            title = "Dentist",
            calendarId = 2,
            calendarName = "Work",
            location = "Clinic 2",
            notes = "Bring insurance card",
            repeats = true,
            editable = true,
            rrule = "FREQ=MONTHLY",
        )
        val draft = EventDraft.of(occ, listOf(60, 10, 60), ZONE)
        assertEquals("Dentist", draft.title)
        assertEquals(2L, draft.calendarId)
        assertEquals("Clinic 2", draft.location)
        assertEquals("Bring insurance card", draft.notes)
        assertEquals("FREQ=MONTHLY", draft.rrule)
        assertEquals(listOf(10, 60), draft.reminders)
        assertEquals("PT5400S", draft.durationRfc5545(ZONE))
        assertFalse(draft.endsBeforeItStarts)
    }

    @Test fun allDayDurationUsesInclusiveDaysInRfc5545Format() {
        val occ = Occurrence(
            eventId = 6,
            begin = utcDay(TODAY),
            end = utcDay(TODAY.plusDays(3)),
            allDay = true,
            title = "Trip",
            calendarId = 1,
            calendarName = "Personal",
            location = "Madrid",
            notes = "Hotel booking",
            repeats = false,
            editable = true,
        )
        val draft = EventDraft.of(occ, emptyList(), ZONE)
        assertEquals(TODAY.plusDays(2), draft.end.toLocalDate())
        assertEquals("P3D", draft.durationRfc5545(ZONE))
        assertFalse(draft.endsBeforeItStarts)
        assertTrue(draft.copy(end = TODAY.minusDays(1).atStartOfDay()).endsBeforeItStarts)
    }
}
