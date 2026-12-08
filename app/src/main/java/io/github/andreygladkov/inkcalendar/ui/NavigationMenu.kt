package io.github.andreygladkov.inkcalendar.ui

import android.content.Context
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import io.github.andreygladkov.ink.eink.InkStyle
import io.github.andreygladkov.ink.ui.InkButton
import io.github.andreygladkov.ink.ui.InkHeader
import io.github.andreygladkov.ink.ui.InkSwitchRow
import io.github.andreygladkov.ink.ui.InkTextView
import io.github.andreygladkov.ink.ui.addSection
import io.github.andreygladkov.inkcalendar.CalendarViewMode
import io.github.andreygladkov.inkcalendar.R
import io.github.andreygladkov.inkcalendar.events.CalendarInfo
import kotlin.math.roundToInt

/**
 * Minimalist pure monochrome slide-over drawer with instant open/close
 * holding calendar views (including Year) and pin-dot calendar visibility switches.
 */
class NavigationMenu(
    context: Context,
    private val onSelectView: (CalendarViewMode) -> Unit,
    private val onOpenYear: () -> Unit,
    private val onToggleCalendar: (CalendarInfo, Boolean) -> Unit,
    private val onClose: () -> Unit,
) : LinearLayout(context) {
    private val inkStyle = InkStyle.of(context)
    private val content = LinearLayout(context).apply {
        orientation = VERTICAL
        val pad = dp(PADDING_DP)
        setPadding(pad, 0, pad, pad)
    }

    init {
        orientation = HORIZONTAL
        visibility = GONE
        val panel = LinearLayout(context).apply {
            orientation = VERTICAL
            setBackgroundColor(inkStyle.background)
            isClickable = true
            isFocusable = true
            addView(
                InkHeader.of(
                    context,
                    InkHeader.title(context, context.getString(R.string.app_name)),
                    null,
                    InkHeader.button(context, R.drawable.ic_close, context.getString(R.string.close_menu), onClose),
                ),
            )
            addView(
                ScrollView(context).apply {
                    isVerticalScrollBarEnabled = false
                    overScrollMode = OVER_SCROLL_NEVER
                    addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
                },
                LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f),
            )
        }
        val edge = View(context).apply {
            setBackgroundColor(inkStyle.foreground)
        }
        val outside = View(context).apply {
            contentDescription = context.getString(R.string.close_menu)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClose() }
        }
        addView(panel, LayoutParams(0, LayoutParams.MATCH_PARENT, PANEL_WEIGHT))
        addView(edge, LayoutParams(dp(EDGE_DP).coerceAtLeast(1), LayoutParams.MATCH_PARENT))
        addView(outside, LayoutParams(0, LayoutParams.MATCH_PARENT, OUTSIDE_WEIGHT))
    }

    fun show(activeMode: CalendarViewMode, calendars: List<CalendarInfo>, hidden: Set<Long>, hasAccess: Boolean) {
        content.removeAllViews()

        content.addSection(context.getString(R.string.menu_views))
        VIEW_ORDER.forEach { mode ->
            content.addView(
                InkButton(context).apply {
                    text = context.getString(mode.title)
                    icon = mode.icon
                    iconPosition = InkButton.IconPosition.START
                    iconSizeDp = ICON_DP
                    isBordered = false
                    isFillRounded = true
                    isSelected = mode == activeMode
                    isBold = mode == activeMode
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setOnClickListener {
                        onSelectView(mode)
                        onClose()
                    }
                },
                rowParams(),
            )
        }
        content.addView(
            InkButton(context).apply {
                text = context.getString(R.string.view_year)
                icon = R.drawable.ic_tab_year
                iconPosition = InkButton.IconPosition.START
                iconSizeDp = ICON_DP
                isBordered = false
                isFillRounded = true
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setOnClickListener {
                    onClose()
                    onOpenYear()
                }
            },
            rowParams(),
        )

        if (hasAccess) {
            content.addSection(context.getString(R.string.settings_calendars))
            if (calendars.isEmpty()) {
                content.addView(
                    InkTextView(context).apply {
                        setText(R.string.no_calendars)
                        textScale = InkStyle.SECONDARY_SCALE
                        setPadding(0, dp(ITEM_GAP_DP) * 2, 0, dp(ITEM_GAP_DP))
                    },
                    LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT),
                )
            } else {
                calendars.forEach { calendar ->
                    content.addView(
                        InkSwitchRow(
                            context = context,
                            title = calendar.name,
                            initialChecked = calendar.id !in hidden,
                            subtitle = calendar.syncLabel(context),
                        ) { nextShown ->
                            onToggleCalendar(calendar, nextShown)
                        },
                        rowParams(),
                    )
                }
            }
        }
        visibility = VISIBLE
    }

    fun hide() {
        visibility = GONE
    }

    val isOpen: Boolean get() = visibility == VISIBLE

    private fun rowParams() = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
        topMargin = dp(ITEM_GAP_DP)
    }

    private fun dp(value: Float) = (value * resources.displayMetrics.density).roundToInt()

    private companion object {
        val VIEW_ORDER = listOf(
            CalendarViewMode.AGENDA,
            CalendarViewMode.THREE_DAYS,
            CalendarViewMode.WORK_WEEK,
            CalendarViewMode.WEEK,
            CalendarViewMode.MONTH,
        )
        const val PANEL_WEIGHT = 84f
        const val OUTSIDE_WEIGHT = 16f
        const val EDGE_DP = 1f
        const val PADDING_DP = 18f
        const val ITEM_GAP_DP = 2f
        const val ICON_DP = 22f
    }
}
