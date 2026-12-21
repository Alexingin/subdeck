package app.subdeck.core

object AssFormat {
    private val STYLE_FORMAT = listOf(
        "Name", "Fontname", "Fontsize", "PrimaryColour", "SecondaryColour", "OutlineColour",
        "BackColour", "Bold", "Italic", "Underline", "StrikeOut", "ScaleX", "ScaleY", "Spacing",
        "Angle", "BorderStyle", "Outline", "Shadow", "Alignment", "MarginL", "MarginR", "MarginV",
        "Encoding",
    )
    private val EVENT_FORMAT = listOf(
        "Layer", "Start", "End", "Style", "Name", "MarginL", "MarginR", "MarginV", "Effect", "Text",
    )
    private val SSA_EVENT_FORMAT = listOf(
        "Marked", "Start", "End", "Style", "Name", "MarginL", "MarginR", "MarginV", "Effect", "Text",
    )

    private val SECTIONS_AFTER_ATTACHMENT = setOf(
        "[script info]", "[v4 styles]", "[v4+ styles]", "[events]", "[fonts]", "[graphics]",
        "[aegisub project garbage]", "[aegisub extradata]",
    )

    fun looksLikeAss(text: String): Boolean =
        text.contains("[Script Info]", ignoreCase = true) || text.contains("[Events]", ignoreCase = true)

    fun parse(content: String): SubtitleDocument {
        val info = mutableListOf<InfoEntry>()
        val styles = mutableListOf<AssStyle>()
        val events = mutableListOf<SubEvent>()
        val extra = mutableListOf<RawSection>()

        var section = ""
        var isSsa = false
        var styleFormat: List<String>? = null
        var eventFormat: List<String>? = null
        var extraName: String? = null
        var extraLines = mutableListOf<String>()

        fun flushExtra() {
            val n = extraName
            if (n != null) {
                while (extraLines.isNotEmpty() && extraLines.last().isBlank()) extraLines.removeAt(extraLines.size - 1)
                extra.add(RawSection(n, extraLines.toList()))
            }
            extraName = null
            extraLines = mutableListOf()
        }

        content.removePrefix("\uFEFF").lineSequence().forEach { rawLine ->
            val line = rawLine.trimEnd('\r')
            val trimmed = line.trim()
            // Во вложениях данные закодированы символами вплоть до '[' и ']', поэтому там верим только известным заголовкам.
            val inAttachment = section.equals("fonts", true) || section.equals("graphics", true)
            if (trimmed.startsWith("[") && trimmed.endsWith("]") &&
                (!inAttachment || trimmed.lowercase() in SECTIONS_AFTER_ATTACHMENT)
            ) {
                flushExtra()
                section = trimmed.substring(1, trimmed.length - 1).trim()
                when (section.lowercase()) {
                    "script info", "v4+ styles", "events" -> {}
                    "v4 styles" -> isSsa = true
                    else -> extraName = section
                }
                return@forEach
            }
            when (section.lowercase()) {
                "script info" -> {
                    if (trimmed.isEmpty()) return@forEach
                    if (trimmed.startsWith(";")) {
                        // Наш собственный заголовок не сохраняем, чтобы не плодить его при пересохранении.
                        if (!trimmed.contains("SubDeck")) info.add(InfoEntry(";", line))
                        return@forEach
                    }
                    val colon = line.indexOf(':')
                    if (colon > 0) info.add(InfoEntry(line.substring(0, colon).trim(), line.substring(colon + 1).trim()))
                }
                "v4+ styles", "v4 styles" -> {
                    val (key, value) = splitKey(line) ?: return@forEach
                    when (key.lowercase()) {
                        "format" -> styleFormat = value.split(',').map { it.trim() }
                        "style" -> styles.add(parseStyle(value, styleFormat ?: STYLE_FORMAT, isSsa))
                    }
                }
                "events" -> {
                    val (key, value) = splitKey(line) ?: return@forEach
                    when (key.lowercase()) {
                        "format" -> eventFormat = value.split(',').map { it.trim() }
                        "dialogue", "comment" -> events.add(
                            parseEvent(value, eventFormat ?: if (isSsa) SSA_EVENT_FORMAT else EVENT_FORMAT, key.equals("comment", true)),
                        )
                    }
                }
                else -> if (extraName != null) extraLines.add(line)
            }
        }
        flushExtra()

        return SubtitleDocument(
            scriptInfo = info.ifEmpty { SubtitleDocument.defaultInfo() },
            styles = styles.ifEmpty { listOf(AssStyle()) },
            events = events,
            extraSections = extra,
        )
    }

    private fun splitKey(line: String): Pair<String, String>? {
        val colon = line.indexOf(':')
        if (colon <= 0) return null
        return line.substring(0, colon).trim() to line.substring(colon + 1).trimStart()
    }

    private fun splitFields(value: String, count: Int): List<String> {
        val parts = value.split(',', limit = count)
        return parts + List((count - parts.size).coerceAtLeast(0)) { "" }
    }

    private fun bool(s: String?): Boolean = s?.trim()?.let { it != "0" && it.isNotEmpty() } ?: false
    private fun dbl(s: String?, def: Double): Double = s?.trim()?.toDoubleOrNull() ?: def
    private fun int(s: String?, def: Int): Int = s?.trim()?.toDoubleOrNull()?.toInt() ?: def

    private fun legacyAlignment(v: Int): Int = when (v) {
        5 -> 7; 6 -> 8; 7 -> 9
        9 -> 4; 10 -> 5; 11 -> 6
        else -> v
    }

    private fun parseStyle(value: String, format: List<String>, isSsa: Boolean): AssStyle {
        val f = splitFields(value, format.size)
        val m = format.mapIndexed { i, k -> k.lowercase() to f[i].trim() }.toMap()
        val d = AssStyle()
        val outlineColor = m["outlinecolour"] ?: m["tertiarycolour"]
        val align = int(m["alignment"], 2)
        return AssStyle(
            name = m["name"]?.ifEmpty { "Default" } ?: "Default",
            fontName = m["fontname"] ?: d.fontName,
            fontSize = dbl(m["fontsize"], d.fontSize),
            primary = m["primarycolour"]?.let { AssColor.parse(it) } ?: d.primary,
            secondary = m["secondarycolour"]?.let { AssColor.parse(it) } ?: d.secondary,
            outlineColor = outlineColor?.let { AssColor.parse(it) } ?: d.outlineColor,
            back = m["backcolour"]?.let { AssColor.parse(it) } ?: d.back,
            bold = bool(m["bold"]),
            italic = bool(m["italic"]),
            underline = bool(m["underline"]),
            strikeOut = bool(m["strikeout"]),
            scaleX = dbl(m["scalex"], 100.0),
            scaleY = dbl(m["scaley"], 100.0),
            spacing = dbl(m["spacing"], 0.0),
            angle = dbl(m["angle"], 0.0),
            borderStyle = int(m["borderstyle"], 1),
            outline = dbl(m["outline"], d.outline),
            shadow = dbl(m["shadow"], d.shadow),
            alignment = (if (isSsa) legacyAlignment(align) else align).coerceIn(1, 9),
            marginL = int(m["marginl"], 0),
            marginR = int(m["marginr"], 0),
            marginV = int(m["marginv"], 0),
            encoding = int(m["encoding"], 1),
        )
    }

    /**
     * Чинит строки, где в поле Name (или Effect) попала запятая: «...,Default,Иванов, Цуркан,0,0,0,,текст».
     * Ищем, где начинаются три числовых отступа, и склеиваем всё до них в Name.
     */
    private fun repairFields(value: String, format: List<String>): List<String>? {
        val nameIdx = format.indexOfFirst { it.equals("name", true) || it.equals("actor", true) }
        val mIdx = format.indexOfFirst { it.equals("marginl", true) }
        val textIdx = format.indexOfFirst { it.equals("text", true) }
        if (nameIdx < 0 || mIdx != nameIdx + 1 || textIdx != format.size - 1) return null
        val all = value.split(',')
        if (all.size <= format.size) return null
        val isInt = { s: String -> s.trim().isEmpty() || s.trim().toIntOrNull() != null }
        // сколько лишних запятых «съело» поле Name
        val maxExtra = all.size - format.size
        for (extra in 1..maxExtra) {
            val m = nameIdx + 1 + extra
            if (m + 2 < all.size && isInt(all[m]) && isInt(all[m + 1]) && isInt(all[m + 2]) &&
                !isInt(all[nameIdx + 1])
            ) {
                val head = all.subList(0, nameIdx)
                val name = noComma(all.subList(nameIdx, m).joinToString(",").trim())
                val tail = all.subList(m, all.size)
                val restCount = format.size - nameIdx - 1
                val rest = tail.subList(0, restCount - 1) + tail.subList(restCount - 1, tail.size).joinToString(",")
                return head + name + rest
            }
        }
        return null
    }

    private fun parseEvent(value: String, format: List<String>, comment: Boolean): SubEvent {
        val f = repairFields(value, format) ?: splitFields(value, format.size)
        val m = HashMap<String, String>()
        format.forEachIndexed { i, k -> m[k.lowercase()] = if (k.equals("text", true)) f[i] else f[i].trim() }
        val layerRaw = m["layer"]
        return SubEvent(
            isComment = comment,
            layer = layerRaw?.toIntOrNull() ?: 0,
            start = AssTime.parse(m["start"] ?: "") ?: 0,
            end = AssTime.parse(m["end"] ?: "") ?: 0,
            style = m["style"]?.removePrefix("*")?.ifEmpty { "Default" } ?: "Default",
            actor = m["name"] ?: m["actor"] ?: "",
            marginL = m["marginl"]?.toIntOrNull() ?: 0,
            marginR = m["marginr"]?.toIntOrNull() ?: 0,
            marginV = m["marginv"]?.toIntOrNull() ?: 0,
            effect = m["effect"] ?: "",
            text = m["text"] ?: "",
        )
    }

    private fun num(v: Double): String =
        if (v == Math.floor(v) && !v.isInfinite() && kotlin.math.abs(v) < 1e12) v.toLong().toString()
        else "%.2f".format(java.util.Locale.ROOT, v).trimEnd('0').trimEnd('.')

    private fun b(v: Boolean) = if (v) "-1" else "0"

    fun styleLine(s: AssStyle): String = "Style: " + listOf(
        s.name, s.fontName, num(s.fontSize), s.primary.toAss(), s.secondary.toAss(),
        s.outlineColor.toAss(), s.back.toAss(), b(s.bold), b(s.italic), b(s.underline), b(s.strikeOut),
        num(s.scaleX), num(s.scaleY), num(s.spacing), num(s.angle), s.borderStyle.toString(),
        num(s.outline), num(s.shadow), s.alignment.toString(), s.marginL.toString(),
        s.marginR.toString(), s.marginV.toString(), s.encoding.toString(),
    ).joinToString(",")

    /** Запятая в полях Style/Name/Effect ломает строку ASS — как Aegisub, пишем вместо неё «;». */
    private fun noComma(s: String) = s.replace(Regex("""\s*,\s*"""), "; ")

    fun eventLine(e: SubEvent): String = (if (e.isComment) "Comment: " else "Dialogue: ") + listOf(
        e.layer.toString(), AssTime.format(e.start), AssTime.format(e.end), noComma(e.style), noComma(e.actor),
        e.marginL.toString(), e.marginR.toString(), e.marginV.toString(), noComma(e.effect),
        e.text.replace("\r", "").replace("\n", "\\N"),
    ).joinToString(",")

    fun write(doc: SubtitleDocument): String {
        val sb = StringBuilder()
        val nl = "\n"
        sb.append("[Script Info]").append(nl)
        sb.append("; Script generated by SubDeck").append(nl)
        var hasType = false
        for (e in doc.scriptInfo) {
            if (e.isComment) { sb.append(e.value).append(nl); continue }
            if (e.key.equals("ScriptType", true)) { hasType = true; sb.append("ScriptType: v4.00+").append(nl); continue }
            sb.append(e.key).append(": ").append(e.value).append(nl)
        }
        if (!hasType) sb.append("ScriptType: v4.00+").append(nl)
        sb.append(nl)

        val (garbage, rest) = doc.extraSections.partition { it.name.startsWith("Aegisub Project", true) }
        for (s in garbage) appendSection(sb, s)

        sb.append("[V4+ Styles]").append(nl)
        sb.append("Format: ").append(STYLE_FORMAT.joinToString(", ")).append(nl)
        for (s in doc.styles) sb.append(styleLine(s)).append(nl)
        sb.append(nl)

        val (before, after) = rest.partition { it.name.equals("Fonts", true) || it.name.equals("Graphics", true) }
        for (s in before) appendSection(sb, s)

        sb.append("[Events]").append(nl)
        sb.append("Format: ").append(EVENT_FORMAT.joinToString(", ")).append(nl)
        for (e in doc.events) sb.append(eventLine(e)).append(nl)

        for (s in after) { sb.append(nl); appendSection(sb, s, trailingBlank = false) }
        return sb.toString()
    }

    private fun appendSection(sb: StringBuilder, s: RawSection, trailingBlank: Boolean = true) {
        sb.append('[').append(s.name).append(']').append('\n')
        s.lines.forEach { sb.append(it).append('\n') }
        if (trailingBlank) sb.append('\n')
    }
}
