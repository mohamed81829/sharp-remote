package com.mohamed.tvhelper

/**
 * Allowlist of apps the helper may open, keyed by the name in
 * tvhelper://open/<name>. Matching is by the app's launcher *label* as
 * shown on the TV (that is the ground truth for sideloaded apps like
 * Yacine TV and الأسطورة, whose package names vary by build), with known
 * package names only as a fallback hint.
 */
data class AppEntry(
    val label: String,
    val aliases: List<String>,
    val packages: List<String> = emptyList()
)

object AppCatalog {
    val APPS: Map<String, AppEntry> = mapOf(
        "youtube" to AppEntry(
            "YouTube", listOf("youtube", "يوتيوب"),
            listOf("com.google.android.youtube.tv", "com.google.android.youtube")
        ),
        "media" to AppEntry(
            "Media", listOf("media", "الوسائط", "مشغل الوسائط"),
            listOf("com.mediatek.wwtv.mediaplayer", "com.tianci.localmedia")
        ),
        "ostora" to AppEntry(
            "الأسطورة",
            listOf("الأسطورة", "الاسطورة", "أسطورة", "ostora", "alostora", "al ostora", "ostora tv"),
            listOf(
                "com.t4w.ostora516", "com.ostoratv.com", "com.osstoratv.artoro",
                "com.tv.ostora", "ostora001.app", "alostoratv.eg"
            )
        ),
        "prime" to AppEntry(
            "Prime Video", listOf("prime video", "prime", "amazon prime video", "أمازون برايم"),
            listOf("com.amazon.amazonvideo.livingroom", "com.amazon.avod.thirdpartyclient")
        ),
        "shahid" to AppEntry(
            "شاهد", listOf("شاهد", "shahid", "shahid tv"),
            listOf("net.mbc.shahidTV", "net.mbc.shahid")
        ),
        "netflix" to AppEntry(
            "Netflix", listOf("netflix", "نتفليكس"),
            listOf("com.netflix.ninja")
        ),
        "playgames" to AppEntry(
            "Google Play Games", listOf("google play games", "play games", "ألعاب جوجل بلاي"),
            listOf("com.google.android.play.games")
        ),
        "rcupgrade" to AppEntry(
            "RC Upgrade", listOf("rc upgrade"),
            listOf("com.airoha.ble.ota")
        ),
        "demonow" to AppEntry(
            "Demo Now", listOf("demo now", "demo"),
            listOf("com.smartdevice.common.demonow", "com.coocaa.demonow.lightining", "fusion.android.tv.demo")
        ),
        "emanual" to AppEntry(
            "E-Manual", listOf("e-manual", "emanual", "manual", "الدليل"),
            listOf("com.Smartdevice.emanual", "jp.co.sharp.av.android.emanual", "com.mtc.emanual", "umc.com.emanual")
        ),
        "youtubemusic" to AppEntry(
            "YouTube Music", listOf("youtube music", "يوتيوب ميوزك"),
            listOf("com.google.android.youtube.tvmusic", "com.google.android.apps.youtube.music")
        ),
        "movies" to AppEntry(
            "Google Play Movies & TV",
            listOf("google play movies", "play movies", "movies", "أفلام جوجل بلاي"),
            listOf("com.google.android.videos")
        ),
        "xplore" to AppEntry(
            "X-plore", listOf("x-plore", "xplore"),
            listOf("com.lonelycatgames.Xplore")
        ),
        "airscreen" to AppEntry(
            "AirScreen", listOf("airscreen", "air screen"),
            listOf("com.ionitech.airscreen")
        ),
        "anydesk" to AppEntry(
            "AnyDesk", listOf("anydesk"),
            listOf("com.anydesk.anydeskandroid")
        ),
        "playstore" to AppEntry(
            "Google Play Store",
            listOf("google play store", "play store", "متجر جوجل بلاي", "متجر بلاي"),
            listOf("com.android.vending")
        ),
        "browser" to AppEntry(
            "المتصفح",
            listOf("المتصفح", "متصفح الإنترنت", "browser", "internet browser", "tv browser"),
            listOf("com.qjy.browser", "com.phlox.tvwebbrowser", "com.internet.tvbrowser")
        ),
        "sendfiles" to AppEntry(
            "Send Files to TV", listOf("send files to tv", "send files"),
            listOf("com.yablio.sendfilestotv")
        ),
        "yacine" to AppEntry(
            "Yacine TV",
            listOf("yacine tv", "yacine", "ياسين تي في", "ياسين", "yassine tv"),
            listOf(
                "com.yacine.tv.smart", "com.yacinetv.app", "com.yacinetvapps.sportlive",
                "com.yacinetv.marouaneai", "com.nilesattv.tilfazarab"
            )
        ),
        "smarters" to AppEntry(
            "IPTV Smarters Player",
            listOf("iptv smarters player", "iptv smarters", "smarters player", "smarters"),
            listOf("com.nst.iptvsmarterstvbox", "com.nst.smartersplayer", "com.smarterspro.smartersprotv")
        ),
        "urlplayer" to AppEntry(
            "Url Video Player", listOf("url video player", "video player", "مشغل الفيديو"),
            listOf("info.t4w.vp")
        ),
        "livetv" to AppEntry(
            "Live TV", listOf("live tv", "التلفزيون", "القنوات"),
            listOf("com.google.android.tv", "com.mediatek.wwtv.tvcenter")
        )
    )

    /** Alias names accepted in the link, mapped to canonical keys. */
    val ALIASES: Map<String, String> = mapOf(
        "alostora" to "ostora",
        "primevideo" to "prime",
        "amazon" to "prime",
        "games" to "playgames",
        "demo" to "demonow",
        "manual" to "emanual",
        "ytmusic" to "youtubemusic",
        "playmovies" to "movies",
        "store" to "playstore",
        "iptv" to "smarters",
        "player" to "urlplayer",
        "tv" to "livetv",
        "live_tv" to "livetv"
    )

    fun resolve(name: String): AppEntry? {
        val key = name.lowercase().trim()
        return APPS[ALIASES[key] ?: key]
    }
}
