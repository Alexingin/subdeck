package app.subdeck.core

import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Регрессии: места, где редактор мог испортить файл или упасть. */
class RobustnessTest {
    @Test fun embeddedFontLineLookingLikeSectionIsKept() {
        // Вложения кодируются символами 33..96, поэтому строка может начинаться с '[' и кончаться ']'
        val src = "[Script Info]\nScriptType: v4.00+\n\n[Fonts]\nfontname: a.ttf\nABCDEF\n[ABCDEF]\nGHIJ\n\n" +
            "[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n" +
            "Dialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,Привет\n"
        val d = AssFormat.parse(src)
        assertEquals(listOf("Fonts"), d.extraSections.map { it.name })
        assertEquals(listOf("fontname: a.ttf", "ABCDEF", "[ABCDEF]", "GHIJ"), d.extraSections[0].lines)
        assertEquals(d.extraSections, AssFormat.parse(AssFormat.write(d)).extraSections)
        assertEquals(1, d.events.size)
    }

    @Test fun srtKeepsColourPositionAndUnknownTags() {
        val srt = "1\n00:00:01,000 --> 00:00:02,000\n{\\an8}<font color=\"#FF8000\">Вывеска</font> <вздох> <laugh>\n\n"
        val out = SrtFormat.write(SrtFormat.parse(srt))
        assertEquals("1\n00:00:01,000 --> 00:00:02,000\n{\\an8}<font color=\"#FF8000\">Вывеска</font> <вздох> <laugh>\n\n", out)
    }

    @Test fun srtClosesColourAtLineEnd() {
        val d = SubtitleDocument(events = listOf(SubEvent(start = 0, end = 1000, text = "{\\c&H0000FF&}Красный")))
        assertTrue(SrtFormat.write(d).contains("<font color=\"#FF0000\">Красный</font>\n"))
    }

    @Test fun splitNeverCutsInsideTagOrBreak() {
        val e = SubEvent(start = 0, end = 2000, text = "Раз {\\i1}два\\Nтри")
        val d = SubtitleDocument(events = listOf(e))
        for (pos in 1 until e.text.length) {
            val (r, _) = Tools.split(d, e.id, pos, null)
            for (x in r.events) {
                assertEquals(x.text.count { it == '{' }, x.text.count { it == '}' }, "pos=$pos: ${x.text}")
                assertTrue(!x.text.endsWith("\\") && !x.text.startsWith("N"), "pos=$pos: ${x.text}")
            }
        }
    }

    @Test fun badReplacementDoesNotThrow() {
        val d = SubtitleDocument(events = listOf(SubEvent(text = "Цена 5")))
        for (r in listOf("$9", "$", "\\")) {
            assertEquals(d to -1, Tools.replaceAll(d, Tools.FindOptions("(\\d)", regex = true), r, null), "замена «$r»")
        }
        assertNotNull(Tools.buildRegex(Tools.FindOptions("\\w+", regex = true)))
    }

    @Test fun codesWithReservedCharsRoundTrip() {
        val d = SubtitleDocument(events = listOf(SubEvent(actor = "A=B"), SubEvent(actor = "Мать|Отец")))
        val map = mapOf("A=B" to "Иванов", "Мать|Отец" to "Петрова")
        val (r, n) = ActorCodes.apply(d, map)
        assertEquals(2, n)
        assertEquals(map, ActorCodes.load(AssFormat.parse(AssFormat.write(r))))
    }

    @Test fun timesUseAsciiDigitsInAnyLocale() {
        val old = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG-u-nu-arab"))
            assertEquals("0:00:01.00", AssTime.format(1000))
            assertEquals("00:00:01,000", AssTime.formatSrt(1000))
            assertTrue(AssFormat.styleLine(AssStyle(fontSize = 48.5)).contains(",48.5,"))
        } finally { Locale.setDefault(old) }
    }

    @Test fun parsersSurviveGarbage() {
        val rnd = java.util.Random(7)
        val alphabet = "{}\\(),:;[]<>&HNnt0129abcpos \nDialogue:"
        repeat(20000) {
            val s = buildString { repeat(rnd.nextInt(60)) { append(alphabet[rnd.nextInt(alphabet.length)]) } }
            OverrideTags.parseLine(s, AssStyle()) { null }
            OverrideTags.strip(s)
            SrtFormat.assToHtml(s)
            SrtFormat.htmlToAss(s)
            AssFormat.parse("[Events]\nDialogue: $s\n[V4+ Styles]\nStyle: $s")
            ActorCodes.tokens(s)
        }
    }
}
