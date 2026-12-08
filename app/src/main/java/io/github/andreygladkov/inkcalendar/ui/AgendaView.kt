package io.github.andreygladkov.inkcalendar.ui

import android.content.Context
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import io.github.andreygladkov.ink.ui.InkButton
import io.github.andreygladkov.ink.ui.InkPagedList
import io.github.andreygladkov.ink.ui.InkTextView
import io.github.andreygladkov.ink.ui.addSection
import io.github.andreygladkov.ink.ui.twoLines
import io.github.andreygladkov.inkcalendar.R
import io.github.andreygladkov.inkcalendar.events.EventFormat
import io.github.andreygladkov.inkcalendar.events.Occurrence
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/** Chronological agenda grouped by day, keeping each day header attached to its first event on e-ink pages. */
class AgendaView(
    context: Context,
    private val onOpenEvent: (Occurrence) -> Unit,
) : FrameLayout(context) {
    private data class Entry(val day: LocalDate, val header: String?, val occurrence: Occurrence)

    private val list = InkPagedList(context)
    private val empty = InkTextView(context).apply {
        setText(R.string.no_events)
        gravity = Gravity.CENTER
    }

    init {
        addView(list, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(empty, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    fun show(days: List<LocalDate>, today: LocalDate, occurrences: List<Occurrence>, zone: ZoneId, format: EventFormat) {
        val entries = buildList {
            for (day in days) {
                val onDay = Occurrence.onDay(occurrences, day, zone)
                if (onDay.isEmpty()) continue
                val label = format.day(day).let { if (day == today) context.getString(R.string.day_today_suffix, it) else it }
                onDay.forEachIndexed { index, occurrence ->
                    add(Entry(day, if (index == 0) label else null, occurrence))
                }
            }
        }
        empty.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
        list.setAdapter(object : InkPagedList.Adapter {
            override val count = entries.size
            override fun itemId(position: Int) = position.toLong()
            override fun createView(position: Int) = row(entries[position], format)
        })
    }

    private fun row(entry: Entry, format: EventFormat): View {
        val button = InkButton(context).apply {
            val title = entry.occurrence.title.ifBlank { context.getString(R.string.no_title) }
            text = twoLines(title, format.timeOn(entry.occurrence, entry.day))
            isBordered = false
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            maxLines = MAX_LINES
            ellipsize = TextUtils.TruncateAt.END
            setOnClickListener { onOpenEvent(entry.occurrence) }
        }
        val header = entry.header ?: return button
        val padding = (PADDING_DP * resources.displayMetrics.density).roundToInt()
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(padding, 0, padding, 0)
                addSection(header)
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(button, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
    }

    private companion object {
        const val PADDING_DP = 16f
        const val MAX_LINES = 4
    }
}
