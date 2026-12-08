package io.github.andreygladkov.inkcalendar.event

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.ScrollView
import io.github.andreygladkov.ink.eink.InkStyle
import io.github.andreygladkov.ink.ui.InkButton
import io.github.andreygladkov.ink.ui.InkButtonRow
import io.github.andreygladkov.ink.ui.InkDateActivity
import io.github.andreygladkov.ink.ui.InkEditText
import io.github.andreygladkov.ink.ui.InkHeader
import io.github.andreygladkov.ink.ui.InkSettings
import io.github.andreygladkov.ink.ui.InkTextView
import io.github.andreygladkov.ink.ui.InkTimeActivity
import io.github.andreygladkov.ink.ui.InkWindow
import io.github.andreygladkov.ink.ui.addSection
import io.github.andreygladkov.ink.ui.confirmBeforeAction
import io.github.andreygladkov.ink.ui.twoLines
import io.github.andreygladkov.inkcalendar.R
import io.github.andreygladkov.inkcalendar.events.CalendarClock
import io.github.andreygladkov.inkcalendar.events.CalendarInfo
import io.github.andreygladkov.inkcalendar.events.EventDraft
import io.github.andreygladkov.inkcalendar.events.EventFormat
import io.github.andreygladkov.inkcalendar.events.EventStore
import io.github.andreygladkov.inkcalendar.events.EventWriter
import io.github.andreygladkov.inkcalendar.widget.WidgetUpdater
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt
import io.github.andreygladkov.ink.R as InkR

class EditActivity : Activity() {
    private val zone get() = CalendarClock.zone
    private lateinit var format: EventFormat
    private lateinit var draft: EventDraft
    private var eventId: Long? = null
    private var originalCalendarId: Long? = null
    private var initialReminders: List<Int> = emptyList()
    private var customRrule: String? = null
    private lateinit var calendars: List<CalendarInfo>

    private lateinit var titleField: InkEditText
    private lateinit var locationField: InkEditText
    private lateinit var notesField: InkEditText
    private lateinit var startDate: InkButton
    private lateinit var startTime: InkButton
    private lateinit var endDate: InkButton
    private lateinit var endTime: InkButton
    private lateinit var repeatButtons: List<Pair<String, InkButton>>
    private lateinit var calendarButtons: List<Pair<Long, InkButton>>
    private lateinit var reminderNoneButton: InkButton
    private lateinit var reminderButtons: List<Pair<Int, InkButton>>
    private lateinit var error: InkTextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        format = EventFormat(this, zone)
        eventId = intent.getLongExtra(EXTRA_EVENT, -1).takeIf { it >= 0 }
        calendars = writableCalendars()
        val loaded = savedInstanceState?.let(::restore) ?: start() ?: return finish()
        draft = loaded
        if (draft.rrule.isNotBlank() && draft.rrule !in EventDraft.REPEAT_PRESETS) {
            customRrule = draft.rrule
        }
        val ready = InkButton(this).apply {
            setText(InkR.string.ready)
            setOnClickListener { save() }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { marginEnd = dp(PADDING_DP) }
        }
        InkWindow.setContent(this, LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(InkHeader.of(this@EditActivity, getString(if (eventId == null) R.string.new_event else R.string.edit_event), ::finish, ready))
            addView(ScrollView(this@EditActivity).apply {
                isVerticalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                addView(body())
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        })
        show()
    }

    private fun writableCalendars(): List<CalendarInfo> {
        val store = EventStore.of(this)
        store.writableCalendars().takeIf { it.isNotEmpty() }?.let { return it }
        EventWriter.of(this).createLocalCalendar(getString(R.string.local_calendar))
        return store.writableCalendars()
    }

    private fun start(): EventDraft? {
        val id = eventId
        if (id != null) {
            val store = EventStore(contentResolver, emptySet())
            val occurrence = store.occurrence(id, intent.getLongExtra(EXTRA_BEGIN, 0), zone) ?: return null
            originalCalendarId = occurrence.calendarId
            initialReminders = store.reminders(id)
            return EventDraft.of(occurrence, initialReminders, zone)
        }
        val calendar = EventWriter.defaultCalendar(this, calendars) ?: return null
        val date = LocalDate.ofEpochDay(intent.getLongExtra(EXTRA_DATE, CalendarClock.today().toEpochDay()))
        val hourExtra = intent.getIntExtra(EXTRA_HOUR, -1)
        val initialTime = if (hourExtra in 0..23) LocalTime.of(hourExtra, 0)
        else LocalTime.now(CalendarClock.clock).truncatedTo(ChronoUnit.HOURS).plusHours(1)
        val start = date.atTime(initialTime)
        return EventDraft("", allDay = false, start = start, end = start.plusHours(1), calendarId = calendar.id, reminders = emptyList())
    }

    private fun body() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val padding = dp(PADDING_DP)
        setPadding(padding, padding, padding, padding)

        titleField = InkEditText(this@EditActivity).apply {
            isBordered = true
            hint = getString(R.string.title_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_NEXT or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setText(draft.title)
        }
        addView(titleField, wide())

        addView(InkSettings.onOff(this@EditActivity, R.string.all_day, draft.allDay) { allDay ->
            draft = draft.copy(allDay = allDay)
            show()
        }, wide())

        addSection(getString(R.string.event_start))
        startDate = pickerButton { pickDate(REQUEST_START_DATE, R.string.event_start, draft.start.toLocalDate()) }
        startTime = pickerButton { pickTime(REQUEST_START_TIME, R.string.event_start, draft.start.toLocalTime()) }
        addView(row(startDate, startTime), wide().apply { topMargin = dp(GAP_DP) })

        addSection(getString(R.string.event_end))
        endDate = pickerButton { pickDate(REQUEST_END_DATE, R.string.event_end, draft.end.toLocalDate()) }
        endTime = pickerButton { pickTime(REQUEST_END_TIME, R.string.event_end, draft.end.toLocalTime()) }
        addView(row(endDate, endTime), wide().apply { topMargin = dp(GAP_DP) })

        addSection(getString(R.string.event_repeat))
        val repeatValues = buildList {
            addAll(EventDraft.REPEAT_PRESETS)
            customRrule?.let { if (it !in this) add(it) }
        }
        repeatButtons = repeatValues.map { rule ->
            rule to compactOptionButton(repeatLabel(rule)) {
                draft = draft.copy(rrule = rule)
                show()
            }
        }
        addButtonGrid(this, repeatButtons.map { it.second }, columns = 3)

        addSection(getString(R.string.event_location))
        locationField = InkEditText(this@EditActivity).apply {
            isBordered = true
            hint = getString(R.string.event_location)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_NEXT or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setText(draft.location)
        }
        addView(locationField, wide().apply { topMargin = dp(GAP_DP) })

        addSection(getString(R.string.event_notes))
        notesField = InkEditText(this@EditActivity).apply {
            isBordered = true
            isSingleLine = false
            minLines = 3
            gravity = Gravity.TOP or Gravity.START
            hint = getString(R.string.event_notes)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setText(draft.notes)
        }
        addView(notesField, wide().apply { topMargin = dp(GAP_DP) })

        calendarButtons = calendars.map { calendar ->
            calendar.id to InkButton(this@EditActivity).apply {
                text = twoLines(calendar.name, calendar.syncLabel(this@EditActivity))
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setOnClickListener {
                    draft = draft.copy(calendarId = calendar.id)
                    show()
                }
            }
        }
        if (calendars.size > 1) {
            addSection(getString(R.string.event_calendar))
            calendarButtons.forEach { (_, button) -> addView(button, wide().apply { topMargin = dp(GAP_DP) }) }
        }

        addSection(getString(R.string.event_reminders))
        reminderNoneButton = compactOptionButton(getString(R.string.reminder_none)) {
            draft = draft.copy(reminders = emptyList())
            show()
        }
        val reminderOptions = (EventDraft.REMINDER_PRESETS + draft.reminders + initialReminders).distinct().sorted()
        reminderButtons = reminderOptions.map { minutes ->
            minutes to compactOptionButton(reminderLabel(minutes)) {
                val updated = if (minutes in draft.reminders) draft.reminders - minutes else (draft.reminders + minutes).sorted()
                draft = draft.copy(reminders = updated)
                show()
            }
        }
        addButtonGrid(this, listOf(reminderNoneButton) + reminderButtons.map { it.second }, columns = 3)

        error = InkTextView(this@EditActivity).apply {
            textScale = InkStyle.SECONDARY_SCALE
            visibility = View.GONE
            setPadding(0, dp(GAP_DP) * 2, 0, 0)
        }
        addView(error, wide())

        if (eventId != null) {
            val deleteButton = InkSettings.rowButton(this@EditActivity, getString(R.string.delete_event)) {}.apply {
                confirmBeforeAction(R.string.delete_confirm) { delete() }
            }
            addView(deleteButton, wide().apply { topMargin = dp(GAP_DP) * 2 })
        }
    }

    private fun addButtonGrid(parent: LinearLayout, buttons: List<InkButton>, columns: Int) {
        buttons.chunked(columns).forEach { chunk ->
            val rowLayout = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            chunk.forEachIndexed { index, button ->
                rowLayout.addView(button, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (index > 0) marginStart = dp(GAP_DP)
                })
            }
            repeat(columns - chunk.size) {
                rowLayout.addView(View(this), LinearLayout.LayoutParams(0, 0, 1f).apply {
                    marginStart = dp(GAP_DP)
                })
            }
            parent.addView(rowLayout, wide().apply { topMargin = dp(GAP_DP) })
        }
    }

    private fun compactOptionButton(label: String, onClick: () -> Unit) = InkButton(this).apply {
        text = label
        textScale = InkStyle.SECONDARY_SCALE
        maxLines = 1
        setPadding(dp(4f), paddingTop, dp(4f), paddingBottom)
        setOnClickListener { onClick() }
    }

    private fun repeatLabel(rule: String) = when (rule) {
        EventDraft.REPEAT_NONE -> getString(R.string.repeat_none)
        EventDraft.REPEAT_DAILY -> getString(R.string.repeat_daily)
        EventDraft.REPEAT_WEEKLY -> getString(R.string.repeat_weekly)
        EventDraft.REPEAT_MONTHLY -> getString(R.string.repeat_monthly)
        EventDraft.REPEAT_YEARLY -> getString(R.string.repeat_yearly)
        else -> getString(R.string.repeat_custom)
    }

    private fun reminderLabel(minutes: Int) = when (minutes) {
        0 -> getString(R.string.reminder_short_start)
        10 -> getString(R.string.reminder_short_minutes)
        30 -> getString(R.string.reminder_short_30_minutes)
        60 -> getString(R.string.reminder_short_hour)
        24 * 60 -> getString(R.string.reminder_short_day)
        else -> format.reminder(minutes)
    }

    private fun pickerButton(onClick: () -> Unit) = InkButton(this).apply { setOnClickListener { onClick() } }

    private fun row(vararg buttons: InkButton) = InkButtonRow(this, dp(GAP_DP), 1f).apply { buttons.forEach(::addButton) }

    private fun show() {
        startDate.text = format.compactDay(draft.start.toLocalDate())
        endDate.text = format.compactDay(draft.end.toLocalDate())
        startTime.text = format.time(draft.start.toLocalTime())
        endTime.text = format.time(draft.end.toLocalTime())
        val times = if (draft.allDay) View.GONE else View.VISIBLE
        startTime.visibility = times
        endTime.visibility = times
        repeatButtons.forEach { (rule, button) -> button.isSelected = rule == draft.rrule }
        calendarButtons.forEach { (id, button) -> button.isSelected = id == draft.calendarId }
        reminderNoneButton.isSelected = draft.reminders.isEmpty()
        reminderButtons.forEach { (minutes, button) -> button.isSelected = minutes in draft.reminders }
        error.visibility = View.GONE
    }

    @Suppress("DEPRECATION")
    private fun pickDate(request: Int, title: Int, date: LocalDate) =
        startActivityForResult(InkDateActivity.intent(this, getString(title), date, CalendarClock.today(), DayOfWeek.MONDAY), request)

    @Suppress("DEPRECATION")
    private fun pickTime(request: Int, title: Int, time: LocalTime) =
        startActivityForResult(InkTimeActivity.intent(this, getString(title), time), request)

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQUEST_START_DATE -> InkDateActivity.chosen(data)?.let { moveStart(draft.start.with(it)) }
            REQUEST_START_TIME -> InkTimeActivity.chosen(data)?.let { moveStart(draft.start.with(it)) }
            REQUEST_END_DATE -> InkDateActivity.chosen(data)?.let { draft = draft.copy(end = draft.end.with(it)) }
            REQUEST_END_TIME -> InkTimeActivity.chosen(data)?.let { draft = draft.copy(end = draft.end.with(it)) }
            else -> return
        }
        show()
    }

    /** Moving the start keeps the event as long as it was, as the end most likely moves with it. */
    private fun moveStart(start: LocalDateTime) {
        val length = Duration.between(draft.start, draft.end).coerceAtLeast(Duration.ZERO)
        draft = draft.copy(start = start, end = start.plus(length))
    }

    private fun save() {
        val saving = draft.copy(
            title = titleField.text.toString().trim(),
            location = locationField.text.toString().trim(),
            notes = notesField.text.toString().trim(),
        )
        if (saving.endsBeforeItStarts) return complain(R.string.end_before_start)
        val writer = EventWriter.of(this)
        val id = eventId
        val savedId = if (id == null) {
            val inserted = writer.insert(saving) ?: return complain(R.string.not_saved)
            EventWriter.setDefaultCalendar(this, saving.calendarId)
            inserted
        } else {
            val remindersChanged = saving.reminders.distinct().sorted() != initialReminders.distinct().sorted()
            writer.update(id, saving, originalCalendarId = originalCalendarId, remindersChanged = remindersChanged)
                ?: return complain(R.string.not_saved)
        }
        WidgetUpdater.updateAllInBackground(this)
        val begin = if (saving.allDay) saving.start.toLocalDate().atStartOfDay(ZoneOffset.UTC) else saving.start.atZone(zone)
        setResult(RESULT_OK, Intent().putExtra(EXTRA_EVENT, savedId).putExtra(EXTRA_BEGIN, begin.toInstant().toEpochMilli()))
        finish()
    }

    private fun delete() {
        val id = eventId ?: return
        EventWriter.of(this).delete(id)
        WidgetUpdater.updateAllInBackground(this)
        setResult(RESULT_OK, Intent().putExtra(EXTRA_DELETED, true))
        finish()
    }

    private fun complain(message: Int) {
        error.setText(message)
        error.visibility = View.VISIBLE
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_TITLE, titleField.text.toString())
        outState.putString(STATE_LOCATION, locationField.text.toString())
        outState.putString(STATE_NOTES, notesField.text.toString())
        outState.putString(STATE_RRULE, draft.rrule)
        customRrule?.let { outState.putString(STATE_CUSTOM_RRULE, it) }
        outState.putBoolean(STATE_ALL_DAY, draft.allDay)
        outState.putString(STATE_START, draft.start.toString())
        outState.putString(STATE_END, draft.end.toString())
        outState.putLong(STATE_CALENDAR, draft.calendarId)
        originalCalendarId?.let { outState.putLong(STATE_ORIGINAL_CALENDAR, it) }
        outState.putIntArray(STATE_REMINDERS, draft.reminders.toIntArray())
        outState.putIntArray(STATE_INITIAL_REMINDERS, initialReminders.toIntArray())
    }

    private fun restore(state: Bundle): EventDraft {
        originalCalendarId = state.takeIf { it.containsKey(STATE_ORIGINAL_CALENDAR) }?.getLong(STATE_ORIGINAL_CALENDAR)
        initialReminders = state.getIntArray(STATE_INITIAL_REMINDERS)?.toList().orEmpty()
        customRrule = state.getString(STATE_CUSTOM_RRULE)
        return EventDraft(
            title = state.getString(STATE_TITLE).orEmpty(),
            allDay = state.getBoolean(STATE_ALL_DAY),
            start = LocalDateTime.parse(state.getString(STATE_START)),
            end = LocalDateTime.parse(state.getString(STATE_END)),
            calendarId = state.getLong(STATE_CALENDAR),
            reminders = state.getIntArray(STATE_REMINDERS)?.toList().orEmpty(),
            location = state.getString(STATE_LOCATION).orEmpty(),
            notes = state.getString(STATE_NOTES).orEmpty(),
            rrule = state.getString(STATE_RRULE).orEmpty(),
        )
    }

    private fun wide() = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)

    private fun dp(value: Float) = (value * resources.displayMetrics.density).roundToInt()

    companion object {
        private const val EXTRA_EVENT = "event"
        private const val EXTRA_BEGIN = "begin"
        private const val EXTRA_DATE = "date"
        private const val EXTRA_HOUR = "hour"
        private const val EXTRA_DELETED = "deleted"
        private const val REQUEST_START_DATE = 1
        private const val REQUEST_START_TIME = 2
        private const val REQUEST_END_DATE = 3
        private const val REQUEST_END_TIME = 4
        private const val STATE_TITLE = "title"
        private const val STATE_LOCATION = "location"
        private const val STATE_NOTES = "notes"
        private const val STATE_RRULE = "rrule"
        private const val STATE_CUSTOM_RRULE = "custom_rrule"
        private const val STATE_ALL_DAY = "all_day"
        private const val STATE_START = "start"
        private const val STATE_END = "end"
        private const val STATE_CALENDAR = "calendar"
        private const val STATE_ORIGINAL_CALENDAR = "original_calendar"
        private const val STATE_REMINDERS = "reminders"
        private const val STATE_INITIAL_REMINDERS = "initial_reminders"
        private const val PADDING_DP = 16f
        private const val GAP_DP = 8f

        fun create(context: Context, date: LocalDate, hour: Int? = null): Intent =
            Intent(context, EditActivity::class.java).putExtra(EXTRA_DATE, date.toEpochDay()).apply {
                hour?.let { putExtra(EXTRA_HOUR, it) }
            }

        fun edit(context: Context, eventId: Long, begin: Long): Intent =
            Intent(context, EditActivity::class.java).putExtra(EXTRA_EVENT, eventId).putExtra(EXTRA_BEGIN, begin)

        fun savedEventId(data: Intent?): Long? = data?.takeIf { it.hasExtra(EXTRA_EVENT) }?.getLongExtra(EXTRA_EVENT, -1)?.takeIf { it >= 0 }

        fun savedBegin(data: Intent?): Long? = data?.takeIf { it.hasExtra(EXTRA_BEGIN) }?.getLongExtra(EXTRA_BEGIN, 0)

        fun wasDeleted(data: Intent?): Boolean = data?.getBooleanExtra(EXTRA_DELETED, false) == true
    }
}
