package io.github.andreygladkov.ink.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import io.github.andreygladkov.ink.eink.InkStyle
import io.github.andreygladkov.ink.haptics.HapticChannel
import io.github.andreygladkov.ink.haptics.Haptics
import kotlin.math.roundToInt

/**
 * Minimalist circular page indicator dots (● ○ ○ ○) shown in paged headers.
 * Tapping the left half goes to the previous page; tapping the right half advances to the next page.
 */
class InkPageDots(
    context: Context,
    private val onStep: ((delta: Int) -> Unit)? = null,
) : View(context) {
    private val inkStyle = InkStyle.of(context)
    private val density = resources.displayMetrics.density
    private val haptics by lazy { Haptics.of(context) }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = inkStyle.foreground
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = inkStyle.foreground
        style = Paint.Style.STROKE
        strokeWidth = STROKE_DP * density
    }

    private var currentPage = 0
    private var totalPages = 1

    init {
        visibility = GONE
        val padH = (PAD_H_DP * density).roundToInt()
        val padV = (PAD_V_DP * density).roundToInt()
        setPadding(padH, padV, padH, padV)
        isClickable = onStep != null
    }

    fun setPages(page: Int, count: Int) {
        val safeCount = count.coerceAtLeast(1)
        val safePage = page.coerceIn(0, safeCount - 1)
        if (safePage == currentPage && safeCount == totalPages && visibility == if (safeCount > 1) VISIBLE else GONE) return
        currentPage = safePage
        totalPages = safeCount
        visibility = if (safeCount > 1) VISIBLE else GONE
        requestLayout()
        invalidate()
    }

    private fun visibleRange(): IntRange {
        if (totalPages <= MAX_DOTS) return 0 until totalPages
        val half = MAX_DOTS / 2
        val start = (currentPage - half).coerceIn(0, totalPages - MAX_DOTS)
        return start until (start + MAX_DOTS)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val dots = visibleRange().count().coerceAtLeast(1)
        val diameter = DOT_DIAMETER_DP * density
        val gap = DOT_GAP_DP * density
        val contentW = (dots * diameter + (dots - 1) * gap).roundToInt()
        val contentH = (MIN_HEIGHT_DP * density).roundToInt()
        setMeasuredDimension(
            resolveSize(contentW + paddingLeft + paddingRight, widthMeasureSpec),
            resolveSize(contentH, heightMeasureSpec),
        )
    }

    override fun onDraw(canvas: Canvas) {
        if (totalPages <= 1) return
        val range = visibleRange()
        val radius = (DOT_DIAMETER_DP * density) / 2f
        val gap = DOT_GAP_DP * density
        val cy = height / 2f
        var cx = paddingLeft + radius
        for (pageIndex in range) {
            if (pageIndex == currentPage) {
                canvas.drawCircle(cx, cy, radius, fillPaint)
            } else {
                canvas.drawCircle(cx, cy, radius - strokePaint.strokeWidth / 2f, strokePaint)
            }
            cx += radius * 2f + gap
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val step = onStep ?: return super.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP && totalPages > 1) {
            haptics.perform(HapticChannel.BUTTONS)
            val delta = if (event.x < width / 2f) -1 else 1
            step(delta)
            performClick()
            return true
        }
        return event.actionMasked == MotionEvent.ACTION_DOWN || super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()

    private companion object {
        const val DOT_DIAMETER_DP = 9f
        const val DOT_GAP_DP = 8f
        const val STROKE_DP = 1.6f
        const val PAD_H_DP = 14f
        const val PAD_V_DP = 8f
        const val MIN_HEIGHT_DP = 48f
        const val MAX_DOTS = 6
    }
}
