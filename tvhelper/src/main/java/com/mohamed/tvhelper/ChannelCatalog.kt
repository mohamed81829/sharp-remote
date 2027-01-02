package com.mohamed.tvhelper

/** Pure channel-name matching logic; unit-tested without Android. */
object ChannelCatalog {
    data class ChannelInfo(
        val id: Long,
        val displayName: String,
        val displayNumber: String,
        val inputId: String,
        val type: String = "",
        val browsable: Boolean = true
    )

    sealed interface Match {
        data class Found(val channel: ChannelInfo) : Match
        data class Ambiguous(val candidates: List<ChannelInfo>) : Match
        data object NotFound : Match
    }

    // Spoken Arabic names for channels whose stored label is often English,
    // and the reverse. Keys and values are compared after normalize().
    private val ALIASES: Map<String, Set<String>> = mapOf(
        "ناشيونال" to setOf("national geographic", "nat geo", "natgeo"),
        "ناشونال" to setOf("national geographic", "nat geo", "natgeo"),
        "ناشيونال جيوغرافيك" to setOf("national geographic", "nat geo", "natgeo"),
        "ناشيونال جيوجرافيك" to setOf("national geographic", "nat geo", "natgeo"),
        "روتانا سينما" to setOf("rotana cinema"),
        "روتانا" to setOf("rotana"),
        "ام بي سي" to setOf("mbc"),
        "الجزيرة" to setOf("al jazeera", "aljazeera"),
        "العربية" to setOf("al arabiya", "alarabiya"),
        "سي بي سي" to setOf("cbc"),
        "الحياة" to setOf("al hayah", "alhayah"),
        "النهار" to setOf("al nahar", "alnahar"),
        "دي ام سي" to setOf("dmc"),
        "اون" to setOf("on", "on tv"),
        "صدى البلد" to setOf("sada el balad")
    )

    fun normalize(text: String): String {
        val sb = StringBuilder()
        for (ch in text.lowercase()) {
            when (ch) {
                'أ', 'إ', 'آ', 'ٱ' -> sb.append('ا')
                'ى', 'ئ' -> sb.append('ي')
                'ة' -> sb.append('ه')
                'ؤ' -> sb.append('و')
                'ـ' -> Unit
                in 'ً'..'ٟ', 'ٰ' -> Unit
                else -> if (ch.isLetterOrDigit()) sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun wantedForms(query: String): Set<String> {
        val q = normalize(query)
        val forms = linkedSetOf(q)
        for ((spoken, stored) in ALIASES) {
            val spokenNorm = normalize(spoken)
            val storedNorm = stored.map(::normalize).toSet()
            if (q == spokenNorm) forms += storedNorm
            if (q in storedNorm) forms += spokenNorm
        }
        return forms.filter { it.isNotEmpty() }.toSet()
    }

    /**
     * Exact normalized/alias match first. Partial (prefix/contains) only
     * when it identifies exactly one distinct channel; otherwise the
     * caller must ask, never guess between e.g. Rotana Cinema/Drama.
     */
    fun match(channels: List<ChannelInfo>, query: String): Match {
        val wanted = wantedForms(query.trim())
        if (wanted.isEmpty() || channels.isEmpty()) return Match.NotFound
        val usable = channels.filter { it.displayName.isNotBlank() && it.inputId.isNotBlank() }
        if (usable.isEmpty()) return Match.NotFound

        val exact = usable.filter { normalize(it.displayName) in wanted }
            .distinctBy { it.id }
        if (exact.size == 1) return Match.Found(exact.single())
        if (exact.size > 1) {
            // Same name on several inputs: prefer a single browsable one.
            val browsable = exact.filter { it.browsable }
            if (browsable.size == 1) return Match.Found(browsable.single())
            return Match.Ambiguous(exact)
        }

        val partial = usable.filter { channel ->
            val name = normalize(channel.displayName)
            wanted.any { w -> name.startsWith(w) || name.contains(w) }
        }.distinctBy { it.id }
        return when (partial.size) {
            0 -> Match.NotFound
            1 -> Match.Found(partial.single())
            else -> Match.Ambiguous(partial)
        }
    }
}
