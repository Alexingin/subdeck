package app.subdeck.core

object SrtFormat {
    private val TIME_RE = Regex(
        """(\d+:\d{1,2}:\d{1,2}(?:[.,]\d{1,3})?)\s*-->\s*(\d+:\d{1,2}:\d{1,2}(?:[.,]\d{1,3})?)""",
    )
    private val TAG_RE = Regex("""<\s*(/?)\s*([a-zA-Z]+)([^>]*)>""")
    private val COLOR_RE = Regex("""color\s*=\s*["']?#?([0-9a-fA-F]{6})""", RegexOption.IGNORE_CASE)

    fun parse(content: String): SubtitleDocument {
        val lines = content.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val events = mutableListOf<SubEvent>()
        var i = 0
        while (i < lines.size) {
            val m = TIME_RE.find(lines[i])
            if (m == null) { i++; continue }
            val start = AssTime.parse(m.groupValues[1]) ?: 0
            val end = AssTime.parse(m.groupValues[2]) ?: start
            i++
            val text = mutableListOf<String>()
            while (i < lines.size && lines[i].isNotBlank()) {
                // Следующий блок без пустой строки-разделителя: номер + таймкод.
                if (i + 1 < lines.size && lines[i].trim().all { it.isDigit() } && TIME_RE.containsMatchIn(lines[i + 1])) break
                text.add(lines[i]); i++
            }
            events.add(SubEvent(start = start, end = end, text = htmlToAss(text.joinToString("\n"))))
        }
        return SubtitleDocument.newDocument().copy(events = events)
    }

    fun htmlToAss(src: String): String {
        val withBreaks = src.replace("\n", "\\N")
        return TAG_RE.replace(withBreaks) { mr ->
            val closing = mr.groupValues[1] == "/"
            when (mr.groupValues[2].lowercase()) {
                "i" -> if (closing) "{\\i0}" else "{\\i1}"
                "b" -> if (closing) "{\\b0}" else "{\\b1}"
                "u" -> if (closing) "{\\u0}" else "{\\u1}"
                "s" -> if (closing) "{\\s0}" else "{\\s1}"
                "font" -> if (closing) "{\\c}" else {
                    COLOR_RE.find(mr.groupValues[3])?.let { c ->
                        AssColor.parseHexRgb(c.groupValues[1])?.let { "{\\c${it.toAssTag()}}" }
                    } ?: ""
                }
                else -> mr.value // <laugh> и подобное — это текст, а не разметка
            }
        }
    }

    fun assToHtml(src: String): String {
        val sb = StringBuilder()
        var fontOpen = false
        fun closeFont() { if (fontOpen) sb.append("</font>"); fontOpen = false }
        var i = 0
        while (i < src.length) {
            val c = src[i]
            if (c == '{') {
                val close = src.indexOf('}', i)
                if (close < 0) { sb.append(src.substring(i)); break }
                val block = src.substring(i + 1, close)
                for (tag in OverrideTags.parseBlock(block)) {
                    when (tag.name) {
                        "i" -> sb.append(if (tag.arg.trim() == "1") "<i>" else "</i>")
                        "b" -> sb.append(if ((tag.arg.trim().toIntOrNull() ?: 0) > 0) "<b>" else "</b>")
                        "u" -> sb.append(if (tag.arg.trim() == "1") "<u>" else "</u>")
                        "s" -> sb.append(if (tag.arg.trim() == "1") "<s>" else "</s>")
                        "c", "1c" -> {
                            closeFont()
                            AssColor.parse(tag.arg)?.let { sb.append("<font color=\"").append(it.toHexRgb()).append("\">"); fontOpen = true }
                        }
                        "r" -> closeFont()
                        // положение вверху экрана понимает большинство плееров
                        "an" -> sb.append("{\\an").append(tag.arg.trim()).append('}')
                    }
                }
                i = close + 1
                continue
            }
            if (c == '\\' && i + 1 < src.length) {
                when (src[i + 1]) {
                    'N', 'n' -> { sb.append('\n'); i += 2; continue }
                    'h' -> { sb.append(' '); i += 2; continue }
                }
            }
            sb.append(c); i++
        }
        closeFont()
        return sb.toString()
    }

    fun write(doc: SubtitleDocument): String {
        val sb = StringBuilder()
        var n = 1
        for (e in doc.events) {
            if (e.isComment) continue
            if (OverrideTags.isDrawing(e.text)) continue
            sb.append(n++).append('\n')
            sb.append(AssTime.formatSrt(e.start)).append(" --> ").append(AssTime.formatSrt(e.end)).append('\n')
            sb.append(assToHtml(e.text).trimEnd('\n')).append("\n\n")
        }
        return sb.toString()
    }
}
