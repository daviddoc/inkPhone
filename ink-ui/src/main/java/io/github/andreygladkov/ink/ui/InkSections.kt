package io.github.andreygladkov.ink.ui

import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import kotlin.math.roundToInt

private const val SECTION_TOP_DP = 22f
private const val SECTION_BOTTOM_DP = 10f
private const val RULE_GAP_DP = 14f
private const val SECTION_SCALE = 0.84f
private const val SECTION_LETTER_SPACING = 0.06f

/**
 * Minimalist launcher section header:
 * `• SECTION TITLE   .........................`
 */
fun LinearLayout.addSection(title: String) {
    val density = resources.displayMetrics.density
    val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, (SECTION_TOP_DP * density).roundToInt(), 0, (SECTION_BOTTOM_DP * density).roundToInt())
    }
    row.addView(InkTextView(context).apply {
        text = "• ${title.uppercase()}"
        textScale = SECTION_SCALE
        letterSpacing = SECTION_LETTER_SPACING
        isBold = false
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    })
    val dots = DottedDrawable(context)
    row.addView(
        View(context).apply { background = dots },
        LinearLayout.LayoutParams(0, dots.intrinsicHeight, 1f).apply {
            marginStart = (RULE_GAP_DP * density).roundToInt()
        },
    )
    addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
}
