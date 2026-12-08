package io.github.andreygladkov.ink.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import io.github.andreygladkov.ink.R
import io.github.andreygladkov.ink.eink.InkStyle
import io.github.andreygladkov.ink.haptics.HapticChannel
import io.github.andreygladkov.ink.haptics.Haptics
import kotlin.math.roundToInt

/**
 * Minimalist monochrome pin-dot toggle switch:
 * - OFF: hollow circle on the left + horizontal stem to the right (○──)
 * - ON:  horizontal stem on the left + solid filled circle on the right (──●)
 */
class InkSwitch(context: Context) : View(context) {
    private val inkStyle = InkStyle.of(context)
    private val density = resources.displayMetrics.density
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = inkStyle.foreground
        style = Paint.Style.STROKE
        strokeWidth = STROKE_DP * density
        strokeCap = Paint.Cap.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = inkStyle.foreground
        style = Paint.Style.FILL
    }
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = inkStyle.background
        style = Paint.Style.FILL
    }

    var isChecked: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = (WIDTH_DP * density).roundToInt() + paddingLeft + paddingRight
        val h = (HEIGHT_DP * density).roundToInt() + paddingTop + paddingBottom
        setMeasuredDimension(resolveSize(w, widthMeasureSpec), resolveSize(h, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        val left = paddingLeft.toFloat()
        val right = (width - paddingRight).toFloat()
        val cy = paddingTop + (height - paddingTop - paddingBottom) / 2f
        val radius = RADIUS_DP * density
        val halfStroke = strokePaint.strokeWidth / 2f

        if (isChecked) {
            val cx = right - radius - halfStroke
            val stemStart = left + halfStroke
            val stemEnd = (cx - radius).coerceAtLeast(stemStart)
            canvas.drawLine(stemStart, cy, stemEnd, cy, strokePaint)
            canvas.drawCircle(cx, cy, radius + halfStroke * 0.4f, fillPaint)
        } else {
            val cx = left + radius + halfStroke
            val stemStart = cx + radius
            val stemEnd = (right - halfStroke).coerceAtLeast(stemStart)
            canvas.drawLine(stemStart, cy, stemEnd, cy, strokePaint)
            canvas.drawCircle(cx, cy, radius, bgPaint)
            canvas.drawCircle(cx, cy, radius, strokePaint)
        }
    }

    private companion object {
        const val WIDTH_DP = 32f
        const val HEIGHT_DP = 22f
        const val RADIUS_DP = 5.5f
        const val STROKE_DP = 2f
    }
}

/**
 * Airy borderless setting row with Title (+ optional subtitle) on the left and [InkSwitch] on the right.
 */
class InkSwitchRow(
    context: Context,
    title: CharSequence,
    initialChecked: Boolean,
    subtitle: CharSequence? = null,
    private val onToggle: (Boolean) -> Unit,
) : LinearLayout(context) {
    private val haptics by lazy { Haptics.of(context) }
    private val switchView = InkSwitch(context).apply { isChecked = initialChecked }

    var isChecked: Boolean
        get() = switchView.isChecked
        set(value) {
            switchView.isChecked = value
            updateStateDescription()
        }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isClickable = true
        isFocusable = true
        val density = resources.displayMetrics.density
        val padV = (PAD_V_DP * density).roundToInt()
        minimumHeight = (MIN_HEIGHT_DP * density).roundToInt()
        setPadding(0, padV, 0, padV)

        val textColumn = LinearLayout(context).apply {
            orientation = VERTICAL
            addView(InkTextView(context).apply {
                text = title
            })
            if (!subtitle.isNullOrBlank()) {
                addView(InkTextView(context).apply {
                    text = subtitle
                    textScale = InkStyle.SECONDARY_SCALE
                    setPadding(0, (SUBTITLE_GAP_DP * density).roundToInt(), 0, 0)
                })
            }
        }
        addView(textColumn, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = (SWITCH_GAP_DP * density).roundToInt()
        })
        addView(switchView, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        updateStateDescription()

        setOnClickListener {
            haptics.perform(HapticChannel.BUTTONS)
            val next = !switchView.isChecked
            switchView.isChecked = next
            updateStateDescription()
            onToggle(next)
        }
    }

    private fun updateStateDescription() {
        stateDescription = context.getString(if (switchView.isChecked) R.string.on else R.string.off)
    }

    private companion object {
        const val MIN_HEIGHT_DP = 56f
        const val PAD_V_DP = 10f
        const val SUBTITLE_GAP_DP = 3f
        const val SWITCH_GAP_DP = 16f
    }
}
