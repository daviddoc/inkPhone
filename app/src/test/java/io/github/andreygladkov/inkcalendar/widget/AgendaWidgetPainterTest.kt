package io.github.andreygladkov.inkcalendar.widget

import android.content.Context
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import io.github.andreygladkov.ink.A9_QUALIFIERS
import io.github.andreygladkov.ink.assertPureBlackAndWhite
import io.github.andreygladkov.ink.pixels
import io.github.andreygladkov.inkcalendar.Fixtures.TODAY
import io.github.andreygladkov.inkcalendar.Fixtures.ZONE
import io.github.andreygladkov.inkcalendar.Fixtures.at
import io.github.andreygladkov.inkcalendar.Fixtures.utcDay
import io.github.andreygladkov.inkcalendar.events.Occurrence
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = A9_QUALIFIERS)
class AgendaWidgetPainterTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val density = context.resources.displayMetrics.density
    private val content = AgendaWidgetContent.of(
        context,
        Instant.ofEpochMilli(at(TODAY, 8)),
        ZONE,
        listOf(
            Occurrence(1, utcDay(TODAY), utcDay(TODAY.plusDays(1)), true, "День рождения", 1, "", "", "", false),
            Occurrence(2, at(TODAY, 9), at(TODAY, 10), false, "Стендап", 1, "", "", "", false),
            Occurrence(3, at(TODAY.plusDays(1), 11), at(TODAY.plusDays(1), 12), false, "Созвон", 1, "", "", "", false),
            Occurrence(4, at(TODAY.plusDays(3), 15), at(TODAY.plusDays(3), 16), false, "Врач", 1, "", "", "", false),
        ),
    )

    @Test fun everyShapeIsTwoToneAndDrawsSomething() {
        listOf(120f to 73f, 180f to 110f, 300f to 180f, 250f to 320f).forEach { (width, height) ->
            val picture = AgendaWidgetPainter(context).draw(content, px(width), px(height))
            assertPureBlackAndWhite(picture)
            assertTrue(picture.pixels().count { it == Color.BLACK } > 100, "$width×$height")
        }
    }

    @Test fun emptyStateIsPureBlackAndWhite() {
        val empty = AgendaWidgetContent.of(context, Instant.ofEpochMilli(at(TODAY, 8)), ZONE, emptyList())
        val picture = AgendaWidgetPainter(context).draw(empty, px(240f), px(140f))
        assertPureBlackAndWhite(picture)
        assertTrue(picture.pixels().count { it == Color.BLACK } > 50)
    }

    private fun px(dp: Float) = (dp * density).roundToInt()
}
