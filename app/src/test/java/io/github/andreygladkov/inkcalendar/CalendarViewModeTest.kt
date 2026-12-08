package io.github.andreygladkov.inkcalendar

import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class CalendarViewModeTest {
    private val thursday = LocalDate.of(2026, 11, 26)
    private val sunday = LocalDate.of(2026, 11, 29)
    private val monday = LocalDate.of(2026, 11, 23)

    @Test fun weekAlwaysStartsOnMondayEvenWhenAnchoredOnSunday() {
        assertEquals(monday, CalendarViewMode.weekStart(thursday))
        assertEquals(monday, CalendarViewMode.weekStart(sunday))
        assertEquals(monday, CalendarViewMode.weekStart(monday))
    }

    @Test fun threeDaysWorkWeekAndFullWeekReturnExpectedDaySpans() {
        assertEquals(
            listOf(LocalDate.of(2026, 11, 26), LocalDate.of(2026, 11, 27), LocalDate.of(2026, 11, 28)),
            CalendarViewMode.THREE_DAYS.daysFor(thursday),
        )
        val workWeek = CalendarViewMode.WORK_WEEK.daysFor(sunday)
        assertEquals(5, workWeek.size)
        assertEquals(DayOfWeek.MONDAY, workWeek.first().dayOfWeek)
        assertEquals(DayOfWeek.FRIDAY, workWeek.last().dayOfWeek)
        assertEquals(monday, workWeek.first())

        val fullWeek = CalendarViewMode.WEEK.daysFor(thursday)
        assertEquals(7, fullWeek.size)
        assertEquals(DayOfWeek.MONDAY, fullWeek.first().dayOfWeek)
        assertEquals(DayOfWeek.SUNDAY, fullWeek.last().dayOfWeek)
        assertEquals(monday, fullWeek.first())
    }

    @Test fun steppingAdvancesByEachViewsOwnPeriod() {
        assertEquals(LocalDate.of(2026, 11, 29), CalendarViewMode.THREE_DAYS.step(thursday, 1, thursday))
        assertEquals(LocalDate.of(2026, 12, 3), CalendarViewMode.WORK_WEEK.step(thursday, 1, thursday))
        assertEquals(LocalDate.of(2026, 12, 3), CalendarViewMode.WEEK.step(thursday, 1, thursday))
        assertEquals(LocalDate.of(2026, 12, 26), CalendarViewMode.AGENDA.step(thursday, 1, thursday))
    }
}
