package io.github.andreygladkov.ink.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.widget.LinearLayout
import io.github.andreygladkov.ink.eink.InkStyle
import kotlin.math.roundToInt

class InkChoiceRow<T>(
    context: Context,
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    decorate: InkButton.(T) -> Unit = {},
    private val isJoined: Boolean = true,
    subtitle: String? = null,
    private val onChoose: (T) -> Unit,
) : LinearLayout(context) {
    private val buttons: List<Pair<T, InkButton>>

    init {
        orientation = VERTICAL
        val style = InkStyle.of(context)
        val density = resources.displayMetrics.density
        val gap = (GAP_DP * density).roundToInt()
        val hasSubtitle = !subtitle.isNullOrBlank()

        addView(InkTextView(context).apply {
            text = title
            setPadding(0, (TOP_PAD_DP * density).roundToInt(), 0, if (hasSubtitle) (SUBTITLE_GAP_DP * density).roundToInt() else (LABEL_GAP_DP * density).roundToInt())
        })
        if (hasSubtitle) {
            addView(InkTextView(context).apply {
                text = subtitle
                textScale = InkStyle.SECONDARY_SCALE
                setPadding(0, 0, 0, (LABEL_GAP_DP * density).roundToInt())
            })
        }

        val borderPx = (InkStyle.LINE_DP * density).roundToInt().coerceAtLeast(1)
        val innerRadius = (style.cornerRadiusDp - InkStyle.LINE_DP).coerceAtLeast(0f)

        val row: LinearLayout = if (isJoined) {
            PillRow(context, style, borderPx)
        } else {
            LinearLayout(context).apply { orientation = HORIZONTAL }
        }

        buttons = options.mapIndexed { index, (value, label) ->
            val isActive = value == selected
            val button = InkButton(context).apply {
                text = label
                textScale = InkStyle.SECONDARY_SCALE
                isBold = isActive
                maxLines = 1
                minHeight = (BUTTON_HEIGHT_DP * density).roundToInt()
                setPadding(gap, 0, gap, 0)
                isSelected = isActive
                if (isJoined) {
                    isBordered = false
                    isFillRounded = true
                    cornerRadiusDp = innerRadius
                    isJoinedStart = index > 0
                    isJoinedEnd = index < options.lastIndex
                } else {
                    isBordered = true
                }
                decorate(value)
                setOnClickListener { choose(value) }
            }
            row.addView(button, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                if (!isJoined && index > 0) marginStart = (UNJOINED_GAP_DP * density).roundToInt()
            })
            value to button
        }
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = (BOTTOM_PAD_DP * density).roundToInt()
        })
    }

    private fun choose(value: T) {
        buttons.forEach { (option, button) ->
            val active = option == value
            button.isSelected = active
            button.isBold = active
        }
        onChoose(value)
    }

    private class PillRow(
        context: Context,
        private val inkStyle: InkStyle,
        private val borderPx: Int,
    ) : LinearLayout(context) {
        private val density = resources.displayMetrics.density
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkStyle.foreground
            style = Paint.Style.STROKE
            strokeWidth = borderPx.toFloat()
        }

        init {
            orientation = HORIZONTAL
            setPadding(borderPx, borderPx, borderPx, borderPx)
        }

        override fun dispatchDraw(canvas: Canvas) {
            super.dispatchDraw(canvas)
            val half = borderPx / 2f
            val radius = inkStyle.cornerRadiusDp * density
            canvas.drawRoundRect(half, half, width - half, height - half, radius, radius, strokePaint)
        }
    }

    private companion object {
        const val GAP_DP = 6f
        const val UNJOINED_GAP_DP = 6f
        const val TOP_PAD_DP = 14f
        const val BOTTOM_PAD_DP = 6f
        const val SUBTITLE_GAP_DP = 3f
        const val LABEL_GAP_DP = 10f
        const val BUTTON_HEIGHT_DP = 44f
    }
}
