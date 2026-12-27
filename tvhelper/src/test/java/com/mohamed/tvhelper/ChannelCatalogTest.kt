package com.mohamed.tvhelper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelCatalogTest {
    private fun ch(id: Long, name: String, number: String = "$id", browsable: Boolean = true) =
        ChannelCatalog.ChannelInfo(id, name, number, "input/$id", "TYPE_DVB_S", browsable)

    private val channels = listOf(
        ch(1, "National Geographic", "101"),
        ch(2, "Rotana Cinema", "102"),
        ch(3, "Rotana Drama", "103"),
        ch(4, "الجزيرة", "104"),
        ch(5, "MBC Masr", "105")
    )

    @Test fun exactEnglish() {
        val m = ChannelCatalog.match(channels, "Rotana Cinema")
        assertTrue(m is ChannelCatalog.Match.Found)
        assertEquals(2L, (m as ChannelCatalog.Match.Found).channel.id)
    }

    @Test fun arabicAliasToEnglishLabel() {
        val m = ChannelCatalog.match(channels, "ناشيونال جيوغرافيك")
        assertEquals(1L, (m as ChannelCatalog.Match.Found).channel.id)
        val r = ChannelCatalog.match(channels, "روتانا سينما")
        assertEquals(2L, (r as ChannelCatalog.Match.Found).channel.id)
    }

    @Test fun arabicNormalization() {
        // ة/ه and diacritics must not matter.
        val m = ChannelCatalog.match(channels, "الجزيره")
        assertEquals(4L, (m as ChannelCatalog.Match.Found).channel.id)
    }

    @Test fun uniquePartial() {
        val m = ChannelCatalog.match(channels, "National")
        assertEquals(1L, (m as ChannelCatalog.Match.Found).channel.id)
    }

    @Test fun ambiguousPartialNeverGuesses() {
        val m = ChannelCatalog.match(channels, "Rotana")
        assertTrue(m is ChannelCatalog.Match.Ambiguous)
        assertEquals(2, (m as ChannelCatalog.Match.Ambiguous).candidates.size)
    }

    @Test fun notFoundAndEmpty() {
        assertEquals(ChannelCatalog.Match.NotFound, ChannelCatalog.match(channels, "قناة مش موجودة"))
        assertEquals(ChannelCatalog.Match.NotFound, ChannelCatalog.match(emptyList(), "Rotana Cinema"))
        assertEquals(ChannelCatalog.Match.NotFound, ChannelCatalog.match(channels, "  "))
    }

    @Test fun duplicateNamePrefersSingleBrowsable() {
        val dup = listOf(ch(10, "Rotana Cinema", browsable = false), ch(11, "Rotana Cinema"))
        val m = ChannelCatalog.match(dup, "روتانا سينما")
        assertEquals(11L, (m as ChannelCatalog.Match.Found).channel.id)
    }

    @Test fun duplicateNameBothBrowsableIsAmbiguous() {
        val dup = listOf(ch(10, "Rotana Cinema"), ch(11, "Rotana Cinema"))
        assertTrue(ChannelCatalog.match(dup, "Rotana Cinema") is ChannelCatalog.Match.Ambiguous)
    }
}
