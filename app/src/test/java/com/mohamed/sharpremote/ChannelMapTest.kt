package com.mohamed.sharpremote
import android.view.KeyEvent
import org.junit.Assert.*
import org.junit.Test
class ChannelMapTest {
    @Test fun aliasesAndNormalization() {
        assertEquals("national geographic", ChannelMap.normalize("ناشيونال جيوغرافيك"))
        assertEquals("rotana cinema", ChannelMap.normalize("روتانا سينما"))
        assertEquals(ChannelMap.normalize("Rotana Cinema"), ChannelMap.normalize("روتانا سينما"))
    }
    @Test fun digitsAndBounds() {
        assertEquals(listOf(KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_3), ChannelMap.digitKeys(123))
        assertFalse(ChannelMap.validNumber(0)); assertFalse(ChannelMap.validNumber(10000))
    }
    @Test fun roundTripRejectsBad() {
        val m = mapOf("rotana cinema" to 42)
        assertEquals(m, ChannelMap.decode(ChannelMap.encode(m)))
        assertTrue(ChannelMap.decode("x\t0\ny").isEmpty())
    }
}
