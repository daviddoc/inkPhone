package io.github.andreygladkov.inkcalendar.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import androidx.core.graphics.createBitmap
import io.github.andreygladkov.ink.eink.InkStyle
import io.github.andreygladkov.ink.eink.StemFit
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Draws the multi-day Agenda widget as a single pure two-tone bitmap with crisp e-ink typography
 * and no antialiasing.
 */
class AgendaWidgetPainter(private val context: Context, private val style: InkStyle = InkStyle.of(context)) {
    private val metrics = context.resources.displayMetrics
    private val textPaint = TextPaint().also {
        it.isAntiAlias = false
        it.color = style.foreground
    }
    private val rulePaint = Paint().also {
        it.isAntiAlias = false
        it.color = style.foreground
    }

    private data class Line(val text: String, val scale: Float, val bold: Boolean = false)

    fun draw(content: AgendaWidgetContent, width: Int, height: Int): Bitmap {
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        canvas.drawColor(style.background)
        val area = Rect(0, 0, width, height).apply { inset(dp(PADDING_DP), dp(PADDING_DP)) }
        if (area.width() <= 0 || area.height() <= 0) return bitmap

        val lineHeight = height(Line("", InkStyle.SECONDARY_SCALE))
        val headerHeight = height(Line("", InkStyle.SECONDARY_SCALE, bold = true))
        val thinRule = dp(1f).coerceAtLeast(1)
        val todayRule = dp(2f).coerceAtLeast(2)
        val ruleGap = dp(RULE_GAP_DP)
        val rowGap = dp(ROW_GAP_DP)
        val sectionGap = dp(SECTION_GAP_DP)

        if (content.note != null) {
            var y = area.top
            if (y + headerHeight + ruleGap + thinRule + rowGap + lineHeight <= area.bottom) {
                drawLine(canvas, Line(content.header, InkStyle.SECONDARY_SCALE, bold = true), area.left, y, area.width())
                y += headerHeight + ruleGap
                canvas.drawRect(area.left.toFloat(), y.toFloat(), area.right.toFloat(), (y + thinRule).toFloat(), rulePaint)
                y += thinRule + rowGap + dp(2f)
            }
            if (y + lineHeight <= area.bottom) {
                drawLine(canvas, Line(content.note, InkStyle.SECONDARY_SCALE), area.left, y, area.width())
            }
            return bitmap
        }

        var y = area.top
        for ((index, section) in content.days.withIndex()) {
            if (index > 0) y += sectionGap
            val ruleHeight = if (section.isToday) todayRule else thinRule
            val minSectionHeight = headerHeight + ruleGap + ruleHeight + rowGap + lineHeight
            if (y + minSectionHeight > area.bottom) break

            drawLine(canvas, Line(section.label, InkStyle.SECONDARY_SCALE, bold = true), area.left, y, area.width())
            y += headerHeight + ruleGap
            canvas.drawRect(area.left.toFloat(), y.toFloat(), area.right.toFloat(), (y + ruleHeight).toFloat(), rulePaint)
            y += ruleHeight + rowGap

            val maxTimeWidth = section.entries
                .mapNotNull { it.time }
                .maxOfOrNull { width(Line(it, InkStyle.SECONDARY_SCALE, bold = true)) }
                ?: 0
            val timeColumn = if (maxTimeWidth == 0) 0 else min(maxTimeWidth + dp(TIME_GAP_DP), area.width() / 2)
            val markerWidth = dp(ALL_DAY_BAR_DP).coerceAtLeast(2)
            val markerGap = dp(MARKER_GAP_DP)

            for (entry in section.entries) {
                if (y + lineHeight > area.bottom) return bitmap
                if (entry.time != null) {
                    val timeLine = Line(entry.time, InkStyle.SECONDARY_SCALE, bold = true)
                    drawLine(canvas, timeLine, area.left, y, timeColumn - dp(TIME_GAP_DP))
                    drawLine(canvas, Line(entry.title, InkStyle.SECONDARY_SCALE), area.left + timeColumn, y, area.width() - timeColumn)
                } else {
                    val barInset = dp(2f)
                    val barTop = (y + barInset).coerceAtMost(y + lineHeight - 1)
                    val barBottom = (y + lineHeight - barInset).coerceAtLeast(barTop + 1)
                    canvas.drawRect(area.left.toFloat(), barTop.toFloat(), (area.left + markerWidth).toFloat(), barBottom.toFloat(), rulePaint)
                    val lead = markerWidth + markerGap
                    drawLine(canvas, Line(entry.title, InkStyle.SECONDARY_SCALE), area.left + lead, y, area.width() - lead)
                }
                y += lineHeight + rowGap
            }
        }
        return bitmap
    }

    private fun drawLine(canvas: Canvas, line: Line, left: Int, top: Int, width: Int) {
        if (width <= 0) return
        use(line)
        val text = TextUtils.ellipsize(line.text, textPaint, width.toFloat(), TextUtils.TruncateAt.END).toString()
        canvas.drawText(text, left.toFloat(), (top - textPaint.ascent()).roundToInt().toFloat(), textPaint)
    }

    private fun width(line: Line): Int {
        use(line)
        return ceil(textPaint.measureText(line.text)).toInt()
    }

    private fun height(line: Line): Int {
        use(line)
        return ceil(textPaint.descent() - textPaint.ascent()).toInt()
    }

    private fun use(line: Line) {
        textPaint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, style.textSizeSp * line.scale, metrics)
        textPaint.typeface = StemFit.typeface(textPaint.textSize, if (line.bold) maxOf(style.weight, InkStyle.BOLD_WEIGHT) else style.weight)
    }

    private fun dp(value: Float) = (value * metrics.density).roundToInt()

    private companion object {
        const val PADDING_DP = 8f
        const val RULE_GAP_DP = 2f
        const val ROW_GAP_DP = 2f
        const val SECTION_GAP_DP = 6f
        const val TIME_GAP_DP = 6f
        const val ALL_DAY_BAR_DP = 2f
        const val MARKER_GAP_DP = 5f
    }
}
