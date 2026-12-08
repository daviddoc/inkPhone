package io.github.andreygladkov.inkcalendar

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import io.github.andreygladkov.ink.eink.InkStyle
import io.github.andreygladkov.ink.inkPrefs
import io.github.andreygladkov.ink.ui.BackToStart
import io.github.andreygladkov.ink.ui.InkButton
import io.github.andreygladkov.ink.ui.InkHeader
import io.github.andreygladkov.ink.ui.InkPagedList
import io.github.andreygladkov.ink.ui.InkTextView
import io.github.andreygladkov.ink.ui.InkWindow
import io.github.andreygladkov.ink.ui.MonthGrid
import io.github.andreygladkov.ink.ui.PermissionGate
import io.github.andreygladkov.ink.ui.twoLines
import io.github.andreygladkov.inkcalendar.event.EditActivity
import io.github.andreygladkov.inkcalendar.event.EventActivity
import io.github.andreygladkov.inkcalendar.events.CalendarClock
import io.github.andreygladkov.inkcalendar.events.CalendarInfo
import io.github.andreygladkov.inkcalendar.events.EventFormat
import io.github.andreygladkov.inkcalendar.events.EventStore
import io.github.andreygladkov.inkcalendar.events.Occurrence
import io.github.andreygladkov.inkcalendar.remind.Reminders
import io.github.andreygladkov.inkcalendar.settings.SettingsActivity
import io.github.andreygladkov.inkcalendar.ui.AgendaView
import io.github.andreygladkov.inkcalendar.ui.MultiDayView
import io.github.andreygladkov.inkcalendar.ui.NavigationMenu
import io.github.andreygladkov.inkcalendar.ui.SwipeFrame
import io.github.andreygladkov.inkcalendar.widget.WidgetUpdater
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt
import io.github.andreygladkov.ink.R as InkR

class MainActivity : Activity() {
    private val locale get() = resources.configuration.locales[0]
    private lateinit var style: InkStyle
    private var scrolls = false
    private lateinit var gate: PermissionGate
    private lateinit var format: EventFormat
    private lateinit var today: LocalDate
    private lateinit var selected: LocalDate
    private lateinit var threeDayAnchor: LocalDate
    private lateinit var month: YearMonth
    private var viewMode: CalendarViewMode = CalendarViewMode.MONTH

    private lateinit var monthTitle: InkTextView
    private lateinit var prevButton: InkButton
    private lateinit var nextButton: InkButton
    private lateinit var monthFrame: SwipeFrame
    private lateinit var grid: MonthGrid
    private lateinit var dayLabel: InkTextView
    private lateinit var toToday: InkButton
    private lateinit var monthEvents: FrameLayout
    private lateinit var list: InkPagedList
    private lateinit var empty: InkTextView
    private lateinit var agendaView: AgendaView
    private lateinit var multiDayView: MultiDayView
    private lateinit var navigationMenu: NavigationMenu
    private lateinit var backToClose: BackToStart
    private lateinit var calendar: View
    private lateinit var permission: View
    private lateinit var grant: InkButton

    private var isListening = false
    private val changes = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = show()
    }
    private val dayChanges = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        style = InkStyle.of(this)
        scrolls = inkPrefs().getBoolean(InkPagedList.PREF_SCROLL, false)
        gate = PermissionGate(this, listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR), REQUEST_PERMISSION)
        format = EventFormat(this)
        today = CalendarClock.today()
        selected = savedInstanceState?.getLong(STATE_SELECTED)?.let(LocalDate::ofEpochDay) ?: today
        threeDayAnchor = savedInstanceState?.getLong(STATE_THREE_DAY_ANCHOR)?.let(LocalDate::ofEpochDay) ?: selected
        month = YearMonth.from(selected)
        val requestedMode = intent?.getStringExtra(EXTRA_VIEW_MODE)
        viewMode = CalendarViewMode.fromName(
            savedInstanceState?.getString(STATE_VIEW_MODE)
                ?: requestedMode
                ?: inkPrefs().getString(CalendarViewMode.PREF_VIEW_MODE, null)
        )
        if (savedInstanceState == null && requestedMode != null) {
            inkPrefs().edit { putString(CalendarViewMode.PREF_VIEW_MODE, viewMode.name) }
        }

        val menuButton = InkHeader.button(this, R.drawable.ic_menu, getString(R.string.open_menu)) { openMenu() }
        monthTitle = InkHeader.title(this, "")
        prevButton = InkHeader.button(this, InkR.drawable.ic_chevron_left, getString(InkR.string.prev_month)) { step(-1) }
        nextButton = InkHeader.button(this, InkR.drawable.ic_chevron_right, getString(InkR.string.next_month)) { step(1) }
        grid = MonthGrid(this, DayOfWeek.MONDAY).apply { onDay = ::select }
        monthFrame = SwipeFrame(this, ::step).apply { addView(grid) }
        dayLabel = InkTextView(this).apply {
            isBold = true
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(PADDING_DP), 0, dp(PADDING_DP), 0)
        }
        toToday = InkButton(this).apply {
            setText(R.string.today)
            isBordered = false
            setOnClickListener { goToday() }
        }
        list = InkPagedList(this)
        empty = InkTextView(this).apply {
            setText(R.string.no_events)
            gravity = Gravity.CENTER
        }
        monthEvents = FrameLayout(this).apply {
            addView(list)
            addView(empty)
        }
        agendaView = AgendaView(this, ::openEvent)
        multiDayView = MultiDayView(
            context = this,
            onSelectDay = ::select,
            onOpenEvent = ::openEvent,
            onTapSlot = { date, hour ->
                selected = date
                month = YearMonth.from(date)
                startActivity(EditActivity.create(this, date, hour))
            },
            onStep = ::step,
        )
        navigationMenu = NavigationMenu(
            context = this,
            onSelectView = ::switchView,
            onOpenYear = ::openYear,
            onToggleCalendar = ::toggleCalendar,
            onClose = ::closeMenu,
        )
        backToClose = BackToStart(this, ::closeMenu)
        grant = InkButton(this)
        calendar = calendarBody()
        permission = permissionBody()

        val mainScreen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(InkHeader.of(this@MainActivity, monthTitle, menuButton, prevButton, nextButton,
                InkHeader.settings(this@MainActivity) { startActivity(SettingsActivity.intent(this@MainActivity)) }))
            addView(FrameLayout(this@MainActivity).apply {
                addView(calendar)
                addView(permission)
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        }

        InkWindow.setContent(this, FrameLayout(this).apply {
            addView(mainScreen, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            addView(navigationMenu, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        })
    }

    private fun calendarBody() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(monthFrame, wide())
        addView(LinearLayout(this@MainActivity).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(dayLabel, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(toToday)
            addView(InkHeader.button(this@MainActivity, R.drawable.ic_add, getString(R.string.new_event)) {
                startActivity(EditActivity.create(this@MainActivity, selected))
            })
        }, wide())
        addView(InkHeader.line(this@MainActivity))
        addView(FrameLayout(this@MainActivity).apply {
            addView(monthEvents)
            addView(agendaView)
            addView(multiDayView)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    private fun permissionBody() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        val padding = dp(PADDING_DP)
        setPadding(padding, padding, padding, padding)
        addView(InkTextView(this@MainActivity).apply {
            setText(R.string.permission_explain)
            gravity = Gravity.CENTER
        })
        addView(grant, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = padding
        })
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val requested = intent.getStringExtra(EXTRA_VIEW_MODE) ?: return
        val mode = CalendarViewMode.fromName(requested)
        closeMenu()
        today = CalendarClock.today()
        selected = today
        threeDayAnchor = today
        month = YearMonth.from(today)
        viewMode = mode
        inkPrefs().edit { putString(CalendarViewMode.PREF_VIEW_MODE, mode.name) }
        show()
    }

    override fun onResume() {
        super.onResume()
        val prefs = inkPrefs()
        if (InkStyle.of(this) != style || prefs.getBoolean(InkPagedList.PREF_SCROLL, false) != scrolls) return recreate()
        listen()
        val newToday = CalendarClock.today()
        if (newToday != today && selected == today) {
            selected = newToday
            threeDayAnchor = newToday
            month = YearMonth.from(newToday)
        }
        today = newToday
        show()
        if (navigationMenu.isOpen) openMenu()
    }

    override fun onPause() {
        super.onPause()
        stopListening()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (backToClose.onBackPressed()) return
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }

    private fun openMenu() {
        val granted = gate.isGranted
        val calendars = if (granted) EventStore.of(this).calendars() else emptyList()
        navigationMenu.show(viewMode, calendars, EventStore.hidden(this), granted)
        backToClose.isAway = true
    }

    private fun closeMenu() {
        navigationMenu.hide()
        backToClose.isAway = false
    }

    private fun toggleCalendar(calendar: CalendarInfo, shown: Boolean) {
        EventStore.setShown(this, calendar.id, shown)
        WidgetUpdater.updateAllInBackground(this)
        show()
    }

    private fun listen() {
        if (gate.isGranted) contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, changes)
        ContextCompat.registerReceiver(this, dayChanges, IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        isListening = true
    }

    /** Android still pauses an activity that called [recreate] from [onResume], before it started listening. */
    private fun stopListening() {
        if (!isListening) return
        contentResolver.unregisterContentObserver(changes)
        unregisterReceiver(dayChanges)
        isListening = false
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(STATE_SELECTED, selected.toEpochDay())
        outState.putLong(STATE_THREE_DAY_ANCHOR, threeDayAnchor.toEpochDay())
        outState.putString(STATE_VIEW_MODE, viewMode.name)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_PERMISSION) show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_YEAR) YearActivity.chosen(data)?.let { chosen ->
            viewMode = CalendarViewMode.MONTH
            inkPrefs().edit { putString(CalendarViewMode.PREF_VIEW_MODE, viewMode.name) }
            open(chosen)
        }
    }

    private fun switchView(mode: CalendarViewMode) {
        if (mode == viewMode && calendar.visibility == View.VISIBLE) return
        viewMode = mode
        if (mode == CalendarViewMode.THREE_DAYS) threeDayAnchor = selected
        inkPrefs().edit { putString(CalendarViewMode.PREF_VIEW_MODE, mode.name) }
        show()
    }

    private fun show() {
        today = CalendarClock.today()
        val granted = gate.isGranted
        calendar.visibility = if (granted) View.VISIBLE else View.GONE
        permission.visibility = if (granted) View.GONE else View.VISIBLE
        monthTitle.text = MonthGrid.title(month, locale).uppercase()
        prevButton.contentDescription = getString(if (viewMode == CalendarViewMode.MONTH) InkR.string.prev_month else R.string.prev_period)
        nextButton.contentDescription = getString(if (viewMode == CalendarViewMode.MONTH) InkR.string.next_month else R.string.next_period)
        if (!granted) return gate.bind(grant)
        askForNotificationsOnce()

        val zone = CalendarClock.zone
        val anchor = if (viewMode == CalendarViewMode.THREE_DAYS) threeDayAnchor else selected
        val (from, until) = viewMode.queryRange(month, anchor)
        val occurrences = EventStore.of(this).occurrences(from, until, zone)

        monthFrame.visibility = if (viewMode == CalendarViewMode.MONTH) View.VISIBLE else View.GONE
        monthEvents.visibility = if (viewMode == CalendarViewMode.MONTH) View.VISIBLE else View.GONE
        agendaView.visibility = if (viewMode == CalendarViewMode.AGENDA) View.VISIBLE else View.GONE
        multiDayView.visibility = if (viewMode.isMultiDay) View.VISIBLE else View.GONE

        when (viewMode) {
            CalendarViewMode.MONTH -> {
                grid.show(month, today, selected, occurrences.flatMap { it.days(zone) }.toSet())
                dayLabel.text = format.day(selected)
                toToday.visibility = if (selected == today) View.INVISIBLE else View.VISIBLE
                val day = Occurrence.onDay(occurrences, selected, zone)
                empty.visibility = if (day.isEmpty()) View.VISIBLE else View.GONE
                list.setAdapter(object : InkPagedList.Adapter {
                    override val count = day.size
                    override fun itemId(position: Int) = position.toLong()
                    override fun createView(position: Int) = row(day[position])
                })
            }
            CalendarViewMode.AGENDA -> {
                val days = viewMode.daysFor(selected)
                dayLabel.text = format.dayRange(days.first(), days.last())
                toToday.visibility = if (selected == today) View.INVISIBLE else View.VISIBLE
                agendaView.show(days, today, occurrences, zone, format)
            }
            CalendarViewMode.THREE_DAYS, CalendarViewMode.WORK_WEEK, CalendarViewMode.WEEK -> {
                val days = viewMode.daysFor(anchor)
                dayLabel.text = format.dayRange(days.first(), days.last())
                toToday.visibility = if (selected == today && today in days) View.INVISIBLE else View.VISIBLE
                multiDayView.show(days, today, selected, occurrences, zone, format)
            }
        }
    }

    /** Reminders are useless without notifications, but asked for only once: the calendar works without them. */
    private fun askForNotificationsOnce() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !Reminders.isOn(this)) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        val prefs = inkPrefs()
        if (prefs.getBoolean(PREF_NOTIFICATIONS_ASKED, false)) return
        prefs.edit { putBoolean(PREF_NOTIFICATIONS_ASKED, true) }
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
    }

    private fun openEvent(occurrence: Occurrence) =
        startActivity(EventActivity.intent(this, occurrence.eventId, occurrence.begin))

    private fun row(occurrence: Occurrence) = InkButton(this).apply {
        text = twoLines(occurrence.title.ifBlank { getString(R.string.no_title) }, format.timeOn(occurrence, selected))
        isBordered = false
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        maxLines = MAX_LINES
        ellipsize = TextUtils.TruncateAt.END
        setOnClickListener { openEvent(occurrence) }
    }

    private fun select(date: LocalDate) {
        selected = date
        if (viewMode != CalendarViewMode.THREE_DAYS || date !in viewMode.daysFor(threeDayAnchor)) {
            threeDayAnchor = date
        }
        month = YearMonth.from(date)
        show()
    }

    private fun step(delta: Int) {
        if (viewMode == CalendarViewMode.MONTH) {
            open(month.plusMonths(delta.toLong()))
        } else {
            val base = if (viewMode == CalendarViewMode.THREE_DAYS) threeDayAnchor else selected
            val next = viewMode.step(base, delta, today)
            selected = next
            threeDayAnchor = next
            month = YearMonth.from(next)
            show()
        }
    }

    private fun open(target: YearMonth) {
        month = target
        selected = if (target == YearMonth.from(today)) today else target.atDay(1)
        threeDayAnchor = selected
        show()
    }

    private fun goToday() = open(YearMonth.from(today))

    @Suppress("DEPRECATION")
    private fun openYear() = startActivityForResult(YearActivity.intent(this, month.year), REQUEST_YEAR)

    private fun wide() = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)

    private fun dp(value: Float) = (value * resources.displayMetrics.density).roundToInt()

    companion object {
        private const val EXTRA_VIEW_MODE = "view_mode"
        private const val REQUEST_PERMISSION = 1
        private const val REQUEST_YEAR = 2
        private const val REQUEST_NOTIFICATIONS = 3
        private const val PREF_NOTIFICATIONS_ASKED = "notifications_asked"
        private const val STATE_SELECTED = "selected"
        private const val STATE_THREE_DAY_ANCHOR = "three_day_anchor"
        private const val STATE_VIEW_MODE = "view_mode"
        private const val PADDING_DP = 16f
        private const val MAX_LINES = 4

        fun intent(context: Context, viewMode: CalendarViewMode? = null): Intent =
            Intent(context, MainActivity::class.java).apply {
                if (viewMode != null) putExtra(EXTRA_VIEW_MODE, viewMode.name)
            }
    }
}
