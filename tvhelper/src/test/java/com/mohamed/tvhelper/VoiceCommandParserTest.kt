package com.mohamed.tvhelper

import com.mohamed.tvhelper.VoiceCommandParser.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCommandParserTest {

    private fun parse(text: String) = VoiceCommandParser.parse(text)

    @Test fun homeAndBack() {
        assertEquals(Kind.HOME, parse("هوم").kind)
        assertEquals(Kind.HOME, parse("ارجع للرئيسية").kind)
        assertEquals(Kind.HOME, parse("الشاشة الرئيسية").kind)
        assertEquals(Kind.BACK, parse("رجوع").kind)
        assertEquals(Kind.BACK, parse("ارجع").kind)
    }

    @Test fun volumeWithCounts() {
        assertEquals(Kind.VOLUME_UP, parse("علي الصوت").kind)
        assertEquals(1, parse("علي الصوت").count)
        assertEquals(3, parse("علي الصوت ٣").count)
        assertEquals(2, parse("ارفع الصوت مرتين").count)
        assertEquals(Kind.VOLUME_DOWN, parse("وطي الصوت").kind)
        assertEquals(5, parse("قلل الصوت خمسة").count)
        assertEquals(Kind.MUTE, parse("اكتم الصوت").kind)
    }

    @Test fun browserSettingsYoutube() {
        assertEquals(Kind.BROWSER, parse("افتح المتصفح").kind)
        assertEquals(Kind.SETTINGS, parse("افتح الإعدادات").kind)
        assertEquals("main", parse("افتح الإعدادات").arg)
        assertEquals("wifi", parse("افتح إعدادات الواي فاي").arg)
        assertEquals("accessibility", parse("افتح إعدادات إمكانية الوصول").arg)
        val yt = parse("افتح يوتيوب")
        assertEquals(Kind.APP, yt.kind)
        assertEquals("youtube", yt.arg)
        assertEquals("livetv", parse("افتح التلفزيون").arg)
    }

    @Test fun channelByNameExplicitAndBare() {
        val explicit = parse("قناة ناشيونال")
        assertEquals(Kind.CHANNEL, explicit.kind)
        assertTrue(explicit.explicit)
        assertEquals("ناشيونال", explicit.arg)
        val spoken = parse("شغل قناة روتانا سينما")
        assertEquals(Kind.CHANNEL, spoken.kind)
        assertEquals("روتانا سينما", spoken.arg)
        val bare = parse("ناشيونال")
        assertEquals(Kind.CHANNEL, bare.kind)
        assertEquals("ناشيونال", bare.arg)
    }

    @Test fun youtubeSearch() {
        val cmd = parse("دور في يوتيوب على أغاني أطفال")
        assertEquals(Kind.YOUTUBE_SEARCH, cmd.kind)
        assertEquals("اغاني اطفال", cmd.arg)
    }

    @Test fun favoritesLastAndList() {
        val add = parse("ضيف قناة ناشيونال للمفضلة")
        assertEquals(Kind.ADD_FAVORITE, add.kind)
        assertEquals("ناشيونال", add.arg)
        assertEquals(Kind.FAVORITES, parse("المفضلة").kind)
        assertEquals(Kind.LAST_CHANNEL, parse("آخر قناة").kind)
        assertEquals(Kind.CHANNEL_LIST, parse("اعرض القنوات").kind)
    }

    @Test fun openAppLabelAndUnknown() {
        val app = parse("افتح إكس بلور")
        assertEquals(Kind.APP_LABEL, app.kind)
        assertEquals(Kind.UNKNOWN, parse("السلام عليكم").kind)
        assertEquals(Kind.UNKNOWN, parse("").kind)
        assertEquals(Kind.HELP, parse("تقدر تعمل ايه").kind)
    }

    @Test fun synonymsAndMishearings() {
        assertEquals(Kind.HOME, parse("القائمة الرئيسية").kind)
        assertEquals(Kind.BACK, parse("للخلف").kind)
        assertEquals(Kind.VOLUME_UP, parse("كبر الصوت").kind)
        assertEquals(Kind.VOLUME_DOWN, parse("صغر الصوت").kind)
        assertEquals(Kind.BROWSER, parse("افتح البراوزر").kind)
        assertEquals("youtube", parse("افتح يوتوب").arg)
        assertEquals("ناشيونال", parse("قناة ناشونال").arg)
        assertEquals("ناشيونال", VoiceCommandParser.canonicalChannel("ناشينال"))
    }

    @Test fun normalizationDiacriticsAndForms() {
        assertEquals("الاعدادات", VoiceCommandParser.normalize("الإعْدَادَات"))
        assertEquals(Kind.BROWSER, parse("اِفْتَح الْمُتَصَفِّح").kind)
        assertEquals(Kind.TUNING, parse("افتح إعدادات التردد").kind)
    }
}
