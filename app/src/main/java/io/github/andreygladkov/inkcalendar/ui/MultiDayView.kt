package io.github.andreygladkov.inkcalendar.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.LinearLayout
import android.widget.ScrollView
import io.github.andreygladkov.ink.eink.A9Panel
import io.github.andreygladkov.ink.eink.InkStyle
import io.github.andreygladkov.ink.eink.StemFit
import io.github.andreygladkov.ink.inkPrefs
import io.github.andreygladkov.ink.ui.DayCell
import io.github.andreygladkov.ink.ui.InkButton
import io.github.andreygladkov.ink.ui.InkHeader
import io.github.andreygladkov.ink.ui.InkPagedList
import io.github.andreygladkov.ink.ui.InkTextView
import io.github.andreygladkov.inkcalendar.R
import io.github.andreygladkov.inkcalendar.events.CalendarClock
import io.github.andreygladkov.inkcalendar.events.EventFormat
import io.github.andreygladkov.inkcalendar.events.Occurrence
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.TextStyle
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import io.github.andreygladkov.ink.R as InkR

/**
 * Pure black-and-white multi-day schedule for 3-day, Work Week (Mon-Fri), and Full Week (Mon-Sun) views.
 * Respects Ink's paged vs scroll preference so e-ink devices avoid scroll trails by default.
 */
class MultiDayView(
    context: Context,
    private val onSelectDay: (LocalDate) -> Unit,
    private val onOpenEvent: (Occurrence) -> Unit,
    private val onTapSlot: (LocalDate, Int) -> Unit,
    private val onStep: (Int) -> Unit,
) : LinearLayout(context) {
    private data class PlacedBlock(
        val dayIndex: Int,
        val occurrence: Occurrence,
        val startMinutes: Int,
        val endMinutes: Int,
        val subColumn: Int,
        val subColumnCount: Int,
        val rect: RectF = RectF(),
    )

    private val inkStyle = InkStyle.of(context)
    private val density = resources.displayMetrics.density
    private val gutterWidthPx = (GUTTER_DP * density).roundToInt()
    private val scrolls = context.inkPrefs().getBoolean(InkPagedList.PREF_SCROLL, false)
    private val locale get() = resources.configuration.locales[0]

    private val headerRow = LinearLayout(context).apply { orientation = HORIZONTAL }
    private val allDayRow = LinearLayout(context).apply {
        orientation = HORIZONTAL
        visibility = GONE
    }
    private val allDayLine = InkHeader.line(context).apply { visibility = GONE }
    private val grid = TimeGridView(context)
    private val scroller: ScrollView? = if (scrolls) ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        addView(grid, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    } else null

    private var startHour = DEFAULT_START_HOUR
    private var lastRangeKey: Pair<LocalDate, Int>? = null
    private lateinit var earlierButton: InkButton
    private lateinit var laterButton: InkButton
    private lateinit var hoursLabel: InkTextView
    private var format: EventFormat = EventFormat(context)

    init {
        orientation = VERTICAL
        addView(HorizontalSwipeFrame(context, onStep).apply {
            addView(headerRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(InkHeader.line(context))
        addView(allDayRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(allDayLine)
        addView(scroller ?: grid, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        if (!scrolls) addView(hourPager(), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    fun show(days: List<LocalDate>, today: LocalDate, selected: LocalDate, occurrences: List<Occurrence>, zone: ZoneId, format: EventFormat) {
        this.format = format
        val rangeKey = days.first() to days.size
        val rangeChanged = rangeKey != lastRangeKey
        lastRangeKey = rangeKey
        val marked = occurrences.flatMap { it.days(zone) }.toSet()
        buildHeader(days, today, selected, marked)
        buildAllDay(days, occurrences, zone)
        if (rangeChanged) {
            startHour = initialStartHour(days, occurrences, zone)
        }
        val visibleStart = if (scrolls) 0 else startHour
        val visibleHours = if (scrolls) HOURS_IN_DAY else PAGE_HOURS
        grid.bind(days, today, occurrences, zone, format, visibleStart, visibleHours)
        if (!scrolls) {
            updateHourPager()
        } else if (rangeChanged) {
            val targetHour = initialStartHour(days, occurrences, zone)
            scroller?.post { scroller.scrollTo(0, (targetHour * dp(SCROLL_HOUR_DP)).roundToInt()) }
        }
    }

    private fun initialStartHour(days: List<LocalDate>, occurrences: List<Occurrence>, zone: ZoneId): Int {
        val earliest = days.flatMap { day ->
            Occurrence.onDay(occurrences, day, zone)
                .filter { !it.takesWholeDay(day, zone) }
                .map { occ ->
                    val start = occ.start(zone)
                    if (start.toLocalDate() == day) start.hour else 0
                }
        }.minOrNull() ?: return DEFAULT_START_HOUR
        return when {
            earliest < DEFAULT_START_HOUR -> earliest.coerceAtMost(HOURS_IN_DAY - PAGE_HOURS)
            earliest >= DEFAULT_START_HOUR + PAGE_HOURS -> (HOURS_IN_DAY - PAGE_HOURS)
            else -> DEFAULT_START_HOUR
        }
    }

    private fun buildHeader(days: List<LocalDate>, today: LocalDate, selected: LocalDate, marked: Set<LocalDate>) {
        headerRow.removeAllViews()
        headerRow.addView(View(context), LayoutParams(gutterWidthPx, 1))
        val textStyle = if (days.size >= 7) TextStyle.NARROW_STANDALONE else TextStyle.SHORT_STANDALONE
        val topGap = dp(HEADER_GAP_DP).roundToInt()
        days.forEach { date ->
            val col = LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                addView(InkTextView(context).apply {
                    text = date.dayOfWeek.getDisplayName(textStyle, locale).replaceFirstChar { it.titlecase(locale) }
                    textScale = if (days.size >= 7) COMPACT_SCALE else InkStyle.SECONDARY_SCALE
                    gravity = Gravity.CENTER
                    maxLines = 1
                    setPadding(0, topGap, 0, 0)
                }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
                addView(DayCell(context).apply {
                    text = String.format(locale, "%d", date.dayOfMonth)
                    if (days.size >= 7) textScale = InkStyle.SECONDARY_SCALE
                    isToday = date == today
                    isSelected = date == selected
                    isMarked = date in marked
                    contentDescription = date.toString()
                    setOnClickListener { onSelectDay(date) }
                }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            }
            headerRow.addView(col, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    private fun buildAllDay(days: List<LocalDate>, occurrences: List<Occurrence>, zone: ZoneId) {
        allDayRow.removeAllViews()
        val byDay = days.map { day -> Occurrence.onDay(occurrences, day, zone).filter { it.takesWholeDay(day, zone) } }
        val hasAny = byDay.any { it.isNotEmpty() }
        allDayRow.visibility = if (hasAny) VISIBLE else GONE
        allDayLine.visibility = allDayRow.visibility
        if (!hasAny) return

        val pad = dp(ALL_DAY_GAP_DP).roundToInt()
        allDayRow.setPadding(0, pad, 0, pad)
        allDayRow.addView(InkTextView(context).apply {
            text = context.getString(R.string.all_day)
            textScale = ALL_DAY_LABEL_SCALE
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }, LayoutParams(gutterWidthPx, LayoutParams.WRAP_CONTENT))

        byDay.forEach { dayAllDay ->
            val column = LinearLayout(context).apply {
                orientation = VERTICAL
                setPadding(pad / 2, 0, pad / 2, 0)
            }
            dayAllDay.forEachIndexed { index, occ ->
                val chip = InkButton(context).apply {
                    text = occ.title.ifBlank { context.getString(R.string.no_title) }
                    textScale = if (days.size >= 7) COMPACT_SCALE else InkStyle.SECONDARY_SCALE
                    isSelected = true
                    isFillRounded = true
                    paddingDp = ALL_DAY_CHIP_PAD_DP
                    minHeight = dp(ALL_DAY_MIN_HEIGHT_DP).roundToInt()
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    setOnClickListener { onOpenEvent(occ) }
                }
                column.addView(chip, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    if (index > 0) topMargin = pad / 2
                })
            }
            allDayRow.addView(column, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    private fun hourPager() = LinearLayout(context).apply {
        orientation = VERTICAL
        addView(InkHeader.line(context))
        addView(LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            earlierButton = InkButton(context).apply {
                icon = InkR.drawable.ic_page_up
                contentDescription = context.getString(R.string.earlier_hours)
                isBordered = false
                setOnClickListener { shiftHours(-HOUR_STEP) }
            }
            hoursLabel = InkTextView(context).apply {
                gravity = Gravity.CENTER
                textScale = InkStyle.SECONDARY_SCALE
            }
            laterButton = InkButton(context).apply {
                icon = InkR.drawable.ic_page_down
                contentDescription = context.getString(R.string.later_hours)
                isBordered = false
                setOnClickListener { shiftHours(HOUR_STEP) }
            }
            addView(earlierButton, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
            addView(hoursLabel, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            addView(laterButton, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        })
    }

    private fun shiftHours(delta: Int) {
        val next = (startHour + delta).coerceIn(0, HOURS_IN_DAY - PAGE_HOURS)
        if (next == startHour) return
        startHour = next
        grid.setHourWindow(startHour, PAGE_HOURS)
        updateHourPager()
        A9Panel.onPageFlipped(context)
    }

    private fun updateHourPager() {
        earlierButton.visibility = if (startHour > 0) VISIBLE else INVISIBLE
        laterButton.visibility = if (startHour < HOURS_IN_DAY - PAGE_HOURS) VISIBLE else INVISIBLE
        val endHour = startHour + PAGE_HOURS
        val startText = format.time(LocalTime.of(startHour, 0))
        val endText = if (endHour >= HOURS_IN_DAY) "24:00" else format.time(LocalTime.of(endHour, 0))
        hoursLabel.text = context.getString(R.string.time_range, startText, endText)
    }

    private fun dp(value: Float) = value * density

    private class HorizontalSwipeFrame(context: Context, private val onStep: (Int) -> Unit) : LinearLayout(context) {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private val distance = SWIPE_DP * resources.displayMetrics.density
        private var downX = 0f
        private var downY = 0f

        override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = abs(event.x - downX)
                    return dx > slop && dx > abs(event.y - downY)
                }
            }
            return false
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                }
                MotionEvent.ACTION_UP -> {
                    val dx = event.x - downX
                    if (abs(dx) > distance && abs(dx) > abs(event.y - downY)) onStep(if (dx < 0) 1 else -1)
                }
            }
            return true
        }
    }

    private inner class TimeGridView(context: Context) : View(context) {
        private var days: List<LocalDate> = emptyList()
        private var today: LocalDate = CalendarClock.today()
        private var blocks: List<PlacedBlock> = emptyList()
        private var windowStartHour = DEFAULT_START_HOUR
        private var windowHours = PAGE_HOURS
        private val is24Hour get() = DateFormat.is24HourFormat(context)
        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        private val swipeDistance = dp(SWIPE_DP)
        private var downX = 0f
        private var downY = 0f

        private val linePaint = Paint().apply {
            isAntiAlias = false
            color = inkStyle.foreground
            strokeWidth = max(1f, dp(GRID_LINE_DP).roundToInt().toFloat())
        }
        private val borderPaint = Paint().apply {
            isAntiAlias = false
            color = inkStyle.foreground
            style = Paint.Style.STROKE
            strokeWidth = max(1f, dp(InkStyle.LINE_DP).roundToInt().toFloat())
        }
        private val fillPaint = Paint().apply {
            isAntiAlias = false
            style = Paint.Style.FILL
        }
        private val hourPaint = TextPaint().apply {
            isAntiAlias = false
            color = inkStyle.foreground
            textAlign = Paint.Align.RIGHT
        }
        private val eventPaint = TextPaint().apply {
            isAntiAlias = false
            color = inkStyle.foreground
        }

        fun bind(
            days: List<LocalDate>,
            today: LocalDate,
            occurrences: List<Occurrence>,
            zone: ZoneId,
            format: EventFormat,
            startHour: Int,
            hours: Int,
        ) {
            this.days = days
            this.today = today
            this.windowStartHour = startHour
            this.windowHours = hours
            this.blocks = buildBlocks(days, occurrences, zone)
            requestLayout()
            invalidate()
        }

        fun setHourWindow(startHour: Int, hours: Int) {
            windowStartHour = startHour
            windowHours = hours
            invalidate()
        }

        private fun buildBlocks(days: List<LocalDate>, occurrences: List<Occurrence>, zone: ZoneId): List<PlacedBlock> = buildList {
            days.forEachIndexed { dayIndex, day ->
                val raw = Occurrence.onDay(occurrences, day, zone)
                    .filter { !it.takesWholeDay(day, zone) }
                    .map { occ ->
                        val start = occ.start(zone)
                        val finish = occ.finish(zone)
                        val startMin = if (start.toLocalDate() < day) 0 else start.hour * 60 + start.minute
                        val rawEnd = if (finish.toLocalDate() > day) MINUTES_IN_DAY else finish.hour * 60 + finish.minute
                        val endMin = max(rawEnd, startMin + MIN_BLOCK_MINUTES).coerceAtMost(MINUTES_IN_DAY)
                        Triple(occ, startMin, endMin)
                    }
                    .sortedWith(compareBy<Triple<Occurrence, Int, Int>> { it.second }.thenByDescending { it.third - it.second })

                // Partition overlapping timed events into side-by-side sub-columns within each day.
                var index = 0
                while (index < raw.size) {
                    val cluster = mutableListOf(raw[index])
                    var clusterEnd = raw[index].third
                    var next = index + 1
                    while (next < raw.size && raw[next].second < clusterEnd) {
                        cluster += raw[next]
                        clusterEnd = max(clusterEnd, raw[next].third)
                        next++
                    }
                    val columnEnds = mutableListOf<Int>()
                    val placed = cluster.map { (occ, s, e) ->
                        var col = columnEnds.indexOfFirst { it <= s }
                        if (col < 0) {
                            col = columnEnds.size
                            columnEnds += e
                        } else {
                            columnEnds[col] = e
                        }
                        PlacedBlock(dayIndex, occ, s, e, col, 1)
                    }
                    val totalCols = columnEnds.size.coerceAtLeast(1)
                    placed.forEach { add(it.copy(subColumnCount = totalCols)) }
                    index = next
                }
            }
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            val h = if (scrolls) {
                (windowHours * dp(SCROLL_HOUR_DP)).roundToInt()
            } else {
                val offered = MeasureSpec.getSize(heightMeasureSpec)
                if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED || offered == 0) {
                    (windowHours * dp(MIN_PAGE_HOUR_DP)).roundToInt()
                } else {
                    offered
                }
            }
            setMeasuredDimension(w, h)
        }

        override fun onDraw(canvas: Canvas) {
            canvas.drawColor(inkStyle.background)
            if (days.isEmpty() || width <= gutterWidthPx || height <= 0) return

            val dayCount = days.size
            val gridLeft = gutterWidthPx.toFloat()
            val colWidth = (width - gridLeft) / dayCount.toFloat()
            val hourHeight = height.toFloat() / windowHours.toFloat()
            val windowStartMin = windowStartHour * 60
            val windowEndMin = (windowStartHour + windowHours) * 60

            // Configure hour label paint (pure B&W StemFit typeface).
            val hourSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, inkStyle.textSizeSp * HOUR_LABEL_SCALE, resources.displayMetrics)
            hourPaint.textSize = hourSize
            hourPaint.typeface = StemFit.typeface(hourSize, inkStyle.weight)
            hourPaint.color = inkStyle.foreground

            // Horizontal hour lines & hour labels.
            val labelRight = gridLeft - dp(HOUR_LABEL_GAP_DP)
            for (step in 0 until windowHours) {
                val y = (step * hourHeight).roundToInt().toFloat()
                if (step > 0) canvas.drawLine(gridLeft, y, width.toFloat(), y, linePaint)
                val hour = windowStartHour + step
                val textY = if (step == 0) -hourPaint.ascent() + dp(2f) else y - (hourPaint.ascent() + hourPaint.descent()) / 2f
                canvas.drawText(hourLabel(hour), labelRight, textY.roundToInt().toFloat(), hourPaint)
            }

            // Vertical day dividers.
            for (col in 0 until dayCount) {
                val x = (gridLeft + col * colWidth).roundToInt().toFloat()
                canvas.drawLine(x, 0f, x, height.toFloat(), linePaint)
            }

            // Event blocks.
            val eventScale = when {
                dayCount >= 7 -> EVENT_SCALE_SEVEN
                dayCount >= 5 -> EVENT_SCALE_FIVE
                else -> EVENT_SCALE_THREE
            }
            val eventSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, inkStyle.textSizeSp * eventScale, resources.displayMetrics)
            eventPaint.textSize = eventSize
            eventPaint.typeface = StemFit.typeface(eventSize, inkStyle.weight)
            eventPaint.color = inkStyle.foreground

            val inset = dp(BLOCK_INSET_DP)
            val accentWidth = max(dp(ACCENT_BAR_DP).roundToInt().toFloat(), borderPaint.strokeWidth * 1.5f)
            val textPad = dp(BLOCK_TEXT_PAD_DP)

            blocks.forEach { block ->
                block.rect.setEmpty()
                if (block.endMinutes <= windowStartMin || block.startMinutes >= windowEndMin) return@forEach
                val clampedStart = max(block.startMinutes, windowStartMin)
                val clampedEnd = min(block.endMinutes, windowEndMin)
                val top = ((clampedStart - windowStartMin) / 60f * hourHeight).roundToInt().toFloat() + inset
                val bottom = max(((clampedEnd - windowStartMin) / 60f * hourHeight).roundToInt().toFloat() - inset, top + dp(MIN_BLOCK_HEIGHT_DP))
                val subWidth = colWidth / block.subColumnCount.toFloat()
                val left = (gridLeft + block.dayIndex * colWidth + block.subColumn * subWidth).roundToInt().toFloat() + inset
                val right = (gridLeft + block.dayIndex * colWidth + (block.subColumn + 1) * subWidth).roundToInt().toFloat() - inset
                if (right <= left + accentWidth) return@forEach

                block.rect.set(left, top, right, bottom)
                fillPaint.color = inkStyle.background
                canvas.drawRect(block.rect, fillPaint)
                fillPaint.color = inkStyle.foreground
                canvas.drawRect(left, top, left + accentWidth, bottom, fillPaint)
                val halfStroke = borderPaint.strokeWidth / 2f
                canvas.drawRect(left + halfStroke, top + halfStroke, right - halfStroke, bottom - halfStroke, borderPaint)

                val availableWidth = (right - left - accentWidth - textPad * 2).toInt()
                val availableHeight = (bottom - top - textPad * 2).toInt()
                if (availableWidth > 0 && availableHeight > 0) {
                    val title = block.occurrence.title.ifBlank { context.getString(R.string.no_title) }
                    val label = if (dayCount <= 3 && availableHeight >= (eventSize * 2.4f).toInt()) {
                        "${format.timeOn(block.occurrence, days[block.dayIndex])}\n$title"
                    } else {
                        title
                    }
                    val layout = StaticLayout.Builder.obtain(label, 0, label.length, eventPaint, availableWidth)
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setIncludePad(false)
                        .setEllipsize(TextUtils.TruncateAt.END)
                        .setMaxLines(max(1, floor(availableHeight / (eventPaint.descent() - eventPaint.ascent())).toInt()))
                        .build()
                    canvas.save()
                    canvas.clipRect(left + accentWidth + textPad, top + textPad, right - textPad, bottom - textPad)
                    canvas.translate((left + accentWidth + textPad).roundToInt().toFloat(), (top + textPad).roundToInt().toFloat())
                    layout.draw(canvas)
                    canvas.restore()
                }
            }

            // Current time marker on Today's column.
            val todayIndex = days.indexOf(today)
            if (todayIndex >= 0) {
                val now = LocalTime.now(CalendarClock.clock)
                val nowMin = now.hour * 60 + now.minute
                if (nowMin in windowStartMin..windowEndMin) {
                    val y = ((nowMin - windowStartMin) / 60f * hourHeight).roundToInt().toFloat()
                    val colLeft = gridLeft + todayIndex * colWidth
                    val colRight = colLeft + colWidth
                    fillPaint.color = inkStyle.foreground
                    val thickness = max(2f, dp(InkStyle.LINE_DP).roundToInt().toFloat())
                    canvas.drawRect(colLeft, y - thickness / 2f, colRight, y + thickness / 2f, fillPaint)
                    canvas.drawCircle(colLeft + dp(NOW_DOT_DP), y, dp(NOW_DOT_DP), fillPaint)
                }
            }
        }

        private fun hourLabel(hour: Int): String = if (is24Hour) {
            String.format(locale, "%02d", hour)
        } else {
            val h12 = when (val h = hour % 12) {
                0 -> 12
                else -> h
            }
            val suffix = if (hour < 12) "a" else "p"
            "$h12$suffix"
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    if (abs(dx) > swipeDistance && abs(dx) > abs(dy)) {
                        onStep(if (dx < 0) 1 else -1)
                        return true
                    }
                    if (abs(dx) <= touchSlop && abs(dy) <= touchSlop) {
                        handleTap(event.x, event.y)
                        return true
                    }
                }
            }
            return super.onTouchEvent(event)
        }

        private fun handleTap(x: Float, y: Float) {
            if (days.isEmpty() || x < gutterWidthPx) return
            val hit = blocks.lastOrNull { !it.rect.isEmpty && it.rect.contains(x, y) }
            if (hit != null) {
                onOpenEvent(hit.occurrence)
                return
            }
            val colWidth = (width - gutterWidthPx).toFloat() / days.size.toFloat()
            val colIndex = ((x - gutterWidthPx) / colWidth).toInt().coerceIn(0, days.lastIndex)
            val hourHeight = height.toFloat() / windowHours.toFloat()
            val hour = (windowStartHour + (y / hourHeight).toInt()).coerceIn(0, HOURS_IN_DAY - 1)
            onTapSlot(days[colIndex], hour)
        }
    }

    private companion object {
        const val GUTTER_DP = 36f
        const val HEADER_GAP_DP = 4f
        const val ALL_DAY_GAP_DP = 4f
        const val ALL_DAY_CHIP_PAD_DP = 4f
        const val ALL_DAY_MIN_HEIGHT_DP = 28f
        const val ALL_DAY_LABEL_SCALE = 0.6f
        const val COMPACT_SCALE = 0.7f
        const val HOUR_LABEL_SCALE = 0.65f
        const val HOUR_LABEL_GAP_DP = 4f
        const val EVENT_SCALE_THREE = 0.72f
        const val EVENT_SCALE_FIVE = 0.62f
        const val EVENT_SCALE_SEVEN = 0.56f
        const val GRID_LINE_DP = 1f
        const val BLOCK_INSET_DP = 1.5f
        const val ACCENT_BAR_DP = 3.5f
        const val BLOCK_TEXT_PAD_DP = 3f
        const val MIN_BLOCK_HEIGHT_DP = 16f
        const val NOW_DOT_DP = 3.5f
        const val SCROLL_HOUR_DP = 54f
        const val MIN_PAGE_HOUR_DP = 40f
        const val SWIPE_DP = 48f
        const val DEFAULT_START_HOUR = 8
        const val PAGE_HOURS = 12
        const val HOUR_STEP = 6
        const val HOURS_IN_DAY = 24
        const val MINUTES_IN_DAY = 24 * 60
        const val MIN_BLOCK_MINUTES = 30
    }
}
