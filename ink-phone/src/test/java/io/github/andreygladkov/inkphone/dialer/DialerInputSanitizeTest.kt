package io.github.andreygladkov.inkphone.dialer

import kotlin.test.Test
import kotlin.test.assertEquals

class DialerInputSanitizeTest {
    @Test
    fun stripsLabelsAndKeepsDialableCharacters() {
        assertEquals("+34 612 345 678", DialerScreen.sanitizeDialInput("Tel: +34 612 345 678\n"))
        assertEquals("+34 (612) 345-678", DialerScreen.sanitizeDialInput("tel:+34 (612) 345-678"))
        assertEquals("612 345 678", DialerScreen.sanitizeDialInput("Llámame al 612.345.678 porfa"))
        assertEquals("*#06#", DialerScreen.sanitizeDialInput("*#06#"))
        assertEquals("", DialerScreen.sanitizeDialInput("Solo texto sin números"))
    }
}
