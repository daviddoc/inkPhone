package io.github.andreygladkov.ink.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.widget.LinearLayout
import androidx.annotation.StringRes
import io.github.andreygladkov.ink.R
import io.github.andreygladkov.ink.eink.InkStyle
import kotlin.math.roundToInt

/**
 * Unified rounded-pill segmented bar matching the minimalist launcher aesthetic:
 * single outer rounded outline, solid inverted fill on the active segment, clean borderless inactive segments.
 */
class InkSegments private constructor(
    context: Context,
    labels: List<String>,
    initialIndex: Int,
    private val onSelect: (Int) -> Unit,
) : LinearLayout(context) {

    constructor(
        context: Context,
        @StringRes titles: List<Int>,
        onSelect: (Int) -> Unit,
    ) : this(context, titles.map(context::getString), 0, onSelect)

    private val inkStyle = InkStyle.of(context)
    private val density = resources.displayMetrics.density
    private val borderPx = (InkStyle.LINE_DP * density).roundToInt().coerceAtLeast(1)
    private val outerPadH = (OUTER_PAD_H_DP * density).roundToInt()
    private val outerPadV = (OUTER_PAD_V_DP * density).roundToInt()
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = inkStyle.foreground
        style = Paint.Style.STROKE
        strokeWidth = borderPx.toFloat()
    }
    private val pillContainer = LinearLayout(context).apply {
        orientation = HORIZONTAL
        setPadding(borderPx, borderPx, borderPx, borderPx)
    }
    private val buttons: List<InkButton>

    init {
        orientation = HORIZONTAL
        setWillNotDraw(false)
        setPadding(outerPadH, outerPadV, outerPadH, outerPadV)
        val innerRadius = (inkStyle.cornerRadiusDp - InkStyle.LINE_DP).coerceAtLeast(0f)
        buttons = labels.mapIndexed { index, label ->
            InkButton(context).apply {
                text = label
                textScale = InkStyle.SECONDARY_SCALE
                isBordered = false
                isFillRounded = true
                cornerRadiusDp = innerRadius
                isJoinedStart = index > 0
                isJoinedEnd = index < labels.lastIndex
                minHeight = (BUTTON_HEIGHT_DP * density).roundToInt()
                val padH = (BUTTON_PAD_H_DP * density).roundToInt()
                setPadding(padH, 0, padH, 0)
                setOnClickListener { select(index) }
            }.also {
                pillContainer.addView(it, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            }
        }
        addView(pillContainer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        mark(initialIndex.coerceIn(0, (labels.size - 1).coerceAtLeast(0)))
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (buttons.isEmpty()) return
        val half = borderPx / 2f
        val left = pillContainer.left + half
        val top = pillContainer.top + half
        val right = pillContainer.right - half
        val bottom = pillContainer.bottom - half
        val radius = inkStyle.cornerRadiusDp * density
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, strokePaint)
    }

    fun select(index: Int) {
        if (index !in buttons.indices) return
        mark(index)
        onSelect(index)
    }

    private fun mark(selected: Int) = buttons.forEachIndexed { index, button ->
        val isActive = index == selected
        button.isSelected = isActive
        button.isBold = isActive
        button.stateDescription = if (isActive) context.getString(R.string.selected) else null
    }

    companion object {
        private const val OUTER_PAD_H_DP = 12f
        private const val OUTER_PAD_V_DP = 6f
        private const val BUTTON_PAD_H_DP = 10f
        private const val BUTTON_HEIGHT_DP = 44f

        fun ofLabels(
            context: Context,
            labels: List<String>,
            selectedIndex: Int = 0,
            onSelect: (Int) -> Unit,
        ): InkSegments = InkSegments(context, labels, selectedIndex, onSelect)
    }
}
