package com.mohamed.sharpremote

import android.view.KeyEvent
import java.text.Normalizer

/** Learned name -> channel-number map for TVs whose tuner keeps channels
 * outside TvContract (Mohamed's Sharp: TvContract is empty). Pure logic. */
object ChannelMap {
    private val aliases = mapOf(
        "ناشيونال جيوغرافيك" to "national geographic",
        "ناشيونال جغرافيك" to "national geographic",
        "روتانا سينما" to "rotana cinema"
    )
    fun normalize(raw: String): String {
        var s = Normalizer.normalize(raw, Normalizer.Form.NFKC).lowercase().trim()
        s = s.replace(Regex("[\u064B-\u0652\u0670]"), "")
            .replace('أ','ا').replace('إ','ا').replace('آ','ا')
            .replace('ة','ه').replace('ى','ي').replace('ؤ','و').replace('ئ','ي')
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
            .replace(Regex(" +"), " ")
        return aliases[s] ?: s
    }
    fun validNumber(n: Int) = n in 1..9999
    fun digitKeys(number: Int): List<Int> {
        require(validNumber(number))
        return number.toString().map { KeyEvent.KEYCODE_0 + (it - '0') }
    }
    fun encode(map: Map<String, Int>): String =
        map.entries.joinToString("\n") { "${it.key}\t${it.value}" }
    fun decode(raw: String?): Map<String, Int> = raw.orEmpty().lines().mapNotNull {
        val p = it.split("\t"); val n = p.getOrNull(1)?.toIntOrNull()
        if (p.size == 2 && p[0].isNotBlank() && n != null && validNumber(n)) p[0] to n else null
    }.toMap()
}
