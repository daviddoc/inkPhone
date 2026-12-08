package io.github.andreygladkov.inkcalendar.events

import android.content.Context
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Reminders
import androidx.test.core.app.ApplicationProvider
import io.github.andreygladkov.inkcalendar.FakeCalendarProvider
import io.github.andreygladkov.inkcalendar.Fixtures.TODAY
import io.github.andreygladkov.inkcalendar.Fixtures.ZONE
import io.github.andreygladkov.inkcalendar.Fixtures.at
import io.github.andreygladkov.inkcalendar.Fixtures.utcDay
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
class EventWriterTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val writer = EventWriter(context.contentResolver, ZONE)
    private lateinit var provider: FakeCalendarProvider

    @Before fun setUp() {
        provider = FakeCalendarProvider.install()
    }

    @Test fun aTimedEventIsWrittenWithAllFieldsAndReminders() {
        val draft = EventDraft(
            title = "Врач",
            allDay = false,
            start = TODAY.atTime(14, 0),
            end = TODAY.atTime(15, 0),
            calendarId = 1,
            reminders = listOf(10, 60),
            location = "Поликлиника №2",
            notes = "Взять полис",
        )
        val id = writer.insert(draft)!!
        val values = provider.events.getValue(id)
        assertEquals(
            listOf<Any?>(1L, "Врач", "Поликлиника №2", "Взять полис", 0, 1, at(TODAY, 14), at(TODAY, 15), "Europe/Moscow"),
            listOf(
                Events.CALENDAR_ID, Events.TITLE, Events.EVENT_LOCATION, Events.DESCRIPTION,
                Events.ALL_DAY, Events.HAS_ALARM, Events.DTSTART, Events.DTEND, Events.EVENT_TIMEZONE,
            ).map(values::get),
        )
        assertEquals(
            listOf(Triple(id, 10, Reminders.METHOD_ALERT), Triple(id, 60, Reminders.METHOD_ALERT)),
            provider.reminders.map { Triple(it[Reminders.EVENT_ID], it[Reminders.MINUTES], it[Reminders.METHOD]) },
        )
    }

    @Test fun aRepeatingEventUsesRruleAndDurationInsteadOfDtend() {
        val draft = EventDraft(
            title = "Стендап",
            allDay = false,
            start = TODAY.atTime(9, 0),
            end = TODAY.atTime(9, 30),
            calendarId = 1,
            reminders = emptyList(),
            rrule = EventDraft.REPEAT_WEEKLY,
        )
        val id = writer.insert(draft)!!
        val values = provider.events.getValue(id)
        assertEquals(EventDraft.REPEAT_WEEKLY, values.getAsString(Events.RRULE))
        assertEquals("PT1800S", values.getAsString(Events.DURATION))
        assertNull(values.get(Events.DTEND))
    }

    @Test fun anAllDayEventIsWrittenAtMidnightUtcWithItsEndAfterTheLastDay() {
        val id = writer.insert(EventDraft("Поездка", true, TODAY.atStartOfDay(), TODAY.plusDays(2).atStartOfDay(), 1, emptyList()))!!
        val values = provider.events.getValue(id)
        assertEquals(listOf<Any?>(1, 0, utcDay(TODAY), utcDay(TODAY.plusDays(3)), "UTC"),
            listOf(Events.ALL_DAY, Events.HAS_ALARM, Events.DTSTART, Events.DTEND, Events.EVENT_TIMEZONE).map(values::get))
        assertEquals(emptyList(), provider.reminders)
    }

    @Test fun movingEventToAnotherCalendarInsertsNewAndDeletesOld() {
        val draft = EventDraft("Встреча", false, TODAY.atTime(10, 0), TODAY.atTime(11, 0), 2, listOf(30))
        val movedId = writer.update(7, draft, originalCalendarId = 1, remindersChanged = true)!!
        assertEquals(listOf(7L), provider.deletedEvents)
        assertEquals(2L, provider.events.getValue(movedId).getAsLong(Events.CALENDAR_ID))
    }

    @Test fun remindersAreReplacedOnlyWhenTheFormChangedThem() {
        provider.reminder(7, 10)
        provider.reminder(7, 1440)
        val draft = EventDraft("Врач", false, TODAY.atTime(14, 0), TODAY.atTime(15, 0), 1, listOf(10, 1440))
        writer.update(7, draft, originalCalendarId = 1, remindersChanged = false)
        assertEquals(listOf(10, 1440), provider.reminders.map { it[Reminders.MINUTES] })
        assertEquals("Врач", provider.events.getValue(7).getAsString(Events.TITLE))
        writer.update(7, draft.copy(reminders = listOf(60)), originalCalendarId = 1, remindersChanged = true)
        assertEquals(listOf(60), provider.reminders.map { it[Reminders.MINUTES] })
        writer.delete(7)
        assertEquals(listOf(7L), provider.deletedEvents)
    }

    @Test fun aLocalCalendarIsMadeAsItsOwnSyncAdapterAndBecomesTheDefault() {
        writer.createLocalCalendar("Телефон")
        val calendars = EventStore.of(context).writableCalendars()
        assertEquals(listOf("Телефон"), calendars.map { it.name })
        assertEquals(calendars.single(), EventWriter.defaultCalendar(context, calendars))
    }

    @Test fun theDefaultCalendarIsTheLastUsedThenOneNotHidden() {
        val calendars = listOf(CalendarInfo(1, "Личный", "a", true), CalendarInfo(2, "Работа", "b", true))
        EventStore.setShown(context, 1, false)
        assertEquals(2L, EventWriter.defaultCalendar(context, calendars)?.id)
        EventWriter.setDefaultCalendar(context, 1)
        assertEquals(1L, EventWriter.defaultCalendar(context, calendars)?.id)
    }
}
