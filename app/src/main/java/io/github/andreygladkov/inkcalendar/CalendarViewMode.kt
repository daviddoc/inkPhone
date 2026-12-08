package io.github.andreygladkov.inkcalendar

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

enum class CalendarViewMode(
    @StringRes val title: Int,
    @DrawableRes val icon: Int,
) {
    MONTH(R.string.view_month, R.drawable.ic_tab_month),
    AGENDA(R.string.view_agenda, R.drawable.ic_tab_agenda),
    THREE_DAYS(R.string.view_three_days, R.drawable.ic_tab_three_days),
    WORK_WEEK(R.string.view_work_week, R.drawable.ic_tab_work_week),
    WEEK(R.string.view_week, R.drawable.ic_tab_week);

    /** Days shown on screen for [anchor]; week views always start on Monday. */
    fun daysFor(anchor: LocalDate): List<LocalDate> = when (this) {
        MONTH -> listOf(anchor)
        AGENDA -> (0L until AGENDA_DAYS).map(anchor::plusDays)
        THREE_DAYS -> (0L until 3L).map(anchor::plusDays)
        WORK_WEEK -> {
            val monday = weekStart(anchor)
            (0L until 5L).map(monday::plusDays)
        }
        WEEK -> {
            val monday = weekStart(anchor)
            (0L until 7L).map(monday::plusDays)
        }
    }

    /** Inclusive start and exclusive end dates to query from [EventStore] for this view. */
    fun queryRange(month: YearMonth, anchor: LocalDate): Pair<LocalDate, LocalDate> = when (this) {
        MONTH -> {
            val first = io.github.andreygladkov.ink.ui.MonthGrid.firstShown(month, DayOfWeek.MONDAY)
            first to first.plusDays((io.github.andreygladkov.ink.ui.MonthGrid.WEEKS * io.github.andreygladkov.ink.ui.MonthGrid.DAYS_IN_WEEK).toLong())
        }
        else -> {
            val days = daysFor(anchor)
            days.first() to days.last().plusDays(1)
        }
    }

    /** Next or previous anchor date when stepping by [delta] periods. */
    fun step(anchor: LocalDate, delta: Int, today: LocalDate): LocalDate = when (this) {
        MONTH -> {
            val target = YearMonth.from(anchor).plusMonths(delta.toLong())
            if (target == YearMonth.from(today)) today else target.atDay(1)
        }
        AGENDA -> anchor.plusDays(delta.toLong() * AGENDA_DAYS)
        THREE_DAYS -> anchor.plusDays(delta.toLong() * 3L)
        WORK_WEEK, WEEK -> anchor.plusWeeks(delta.toLong())
    }

    val isMultiDay: Boolean get() = this == THREE_DAYS || this == WORK_WEEK || this == WEEK

    companion object {
        const val PREF_VIEW_MODE = "view_mode"
        const val AGENDA_DAYS = 30L

        fun weekStart(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

        fun fromName(name: String?): CalendarViewMode = entries.firstOrNull { it.name == name } ?: MONTH
    }
}
