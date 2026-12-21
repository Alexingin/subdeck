package app.subdeck.core

enum class ShiftTarget { BOTH, START, END }

enum class SearchField { TEXT, ACTOR, STYLE, EFFECT }

object Tools {

    fun shift(doc: SubtitleDocument, ids: Set<Long>?, deltaMs: Long, target: ShiftTarget = ShiftTarget.BOTH): SubtitleDocument =
        doc.copy(events = doc.events.map { e ->
            if (ids != null && e.id !in ids) e
            else {
                val s = if (target != ShiftTarget.END) (e.start + deltaMs).coerceAtLeast(0) else e.start
                val en = if (target != ShiftTarget.START) (e.end + deltaMs).coerceAtLeast(0) else e.end
                e.copy(start = s, end = en.coerceAtLeast(s))
            }
        })

    fun sortByTime(doc: SubtitleDocument) =
        doc.copy(events = doc.events.sortedWith(compareBy({ it.start }, { it.end })))

    fun sortByActor(doc: SubtitleDocument) =
        doc.copy(events = doc.events.sortedWith(compareBy({ it.actor.lowercase() }, { it.start })))

    fun sortByStyle(doc: SubtitleDocument) =
        doc.copy(events = doc.events.sortedWith(compareBy({ it.style.lowercase() }, { it.start })))

    /**
     * Делит строку на две. [textPos] — позиция курсора в тексте (или null — пополам по словам),
     * [atMs] — время разреза (null — пропорционально длине текста).
     */
    fun split(doc: SubtitleDocument, id: Long, textPos: Int?, atMs: Long?): Pair<SubtitleDocument, Long?> {
        val idx = doc.eventIndex(id)
        if (idx < 0) return doc to null
        val e = doc.events[idx]
        val text = e.text
        val pos = snapSplit(text, (textPos ?: guessSplitPoint(text)).coerceIn(0, text.length))
        var first = text.substring(0, pos).trimEnd()
        var second = text.substring(pos).trimStart()
        if (first.endsWith("\\N")) first = first.removeSuffix("\\N").trimEnd()
        if (second.startsWith("\\N")) second = second.removePrefix("\\N").trimStart()
        // Сохраняем ведущий блок тегов во второй половине (например, {\an8}).
        val leading = Regex("""^\{[^}]*\}""").find(text)?.value
        if (leading != null && pos > leading.length && !second.startsWith("{")) second = leading + second

        val cut = atMs?.takeIf { it > e.start && it < e.end } ?: run {
            val total = OverrideTags.strip(text).length.coerceAtLeast(1)
            val part = OverrideTags.strip(text.substring(0, pos)).length
            e.start + (e.duration * part / total)
        }
        val a = e.copy(end = cut, text = first)
        val b = e.copy(id = newEventId(), start = cut, text = second)
        val list = doc.events.toMutableList()
        list[idx] = a
        list.add(idx + 1, b)
        return doc.copy(events = list) to b.id
    }

    /** Не режем внутри {тега} и посреди \N, \n, \h. */
    private fun snapSplit(text: String, pos: Int): Int {
        val open = text.lastIndexOf('{', pos - 1)
        if (open >= 0 && pos > 0) {
            val close = text.indexOf('}', open)
            if (close >= pos) return close + 1
        }
        return if (pos in 1 until text.length && text[pos - 1] == '\\' && text[pos] in "Nnh") pos - 1 else pos
    }

    private fun guessSplitPoint(text: String): Int {
        val nIdx = text.indexOf("\\N")
        if (nIdx >= 0) return nIdx
        val mid = text.length / 2
        var best = -1
        for (d in 0..text.length) {
            val l = mid - d; val r = mid + d
            if (l in text.indices && text[l] == ' ') { best = l; break }
            if (r in text.indices && text[r] == ' ') { best = r; break }
            if (l < 0 && r >= text.length) break
        }
        return if (best >= 0) best else mid
    }

    /** Склеивает выбранные строки (по порядку в документе) в одну. */
    fun merge(doc: SubtitleDocument, ids: Set<Long>, separator: String = "\\N"): Pair<SubtitleDocument, Long?> {
        val picked = doc.events.filter { it.id in ids }
        if (picked.size < 2) return doc to null
        val first = picked.first()
        val merged = first.copy(
            start = picked.minOf { it.start },
            end = picked.maxOf { it.end },
            text = picked.map { it.text }.filter { it.isNotBlank() }.joinToString(separator),
        )
        val list = mutableListOf<SubEvent>()
        for (e in doc.events) {
            if (e.id == first.id) list.add(merged)
            else if (e.id !in ids) list.add(e)
        }
        return doc.copy(events = list) to merged.id
    }

    fun duplicate(doc: SubtitleDocument, ids: Set<Long>): SubtitleDocument {
        val list = mutableListOf<SubEvent>()
        for (e in doc.events) {
            list.add(e)
            if (e.id in ids) list.add(e.copy(id = newEventId()))
        }
        return doc.copy(events = list)
    }

    fun insertAfter(doc: SubtitleDocument, afterId: Long?, defaultDuration: Long = 2000): Pair<SubtitleDocument, Long> {
        val idx = afterId?.let { doc.eventIndex(it) } ?: -1
        val prev = doc.events.getOrNull(idx)
        val next = doc.events.getOrNull(idx + 1)
        val start = prev?.end ?: 0
        var end = start + defaultDuration
        if (next != null && next.start > start) end = minOf(end, next.start)
        val e = SubEvent(start = start, end = end, style = prev?.style ?: doc.styles.firstOrNull()?.name ?: "Default", actor = prev?.actor ?: "")
        val list = doc.events.toMutableList()
        list.add(idx + 1, e)
        return doc.copy(events = list) to e.id
    }

    fun delete(doc: SubtitleDocument, ids: Set<Long>) = doc.copy(events = doc.events.filter { it.id !in ids })

    data class FindOptions(
        val query: String,
        val field: SearchField = SearchField.TEXT,
        val matchCase: Boolean = false,
        val regex: Boolean = false,
    )

    fun buildRegex(o: FindOptions): Regex? {
        if (o.query.isEmpty()) return null
        val opts = if (o.matchCase) emptySet() else setOf(RegexOption.IGNORE_CASE)
        return try {
            if (!o.regex) Regex(Regex.escape(o.query), opts)
            else try {
                // JVM: \w и \b должны понимать кириллицу
                Regex("(?U)" + o.query, opts)
            } catch (_: Exception) {
                // Android (ICU) флага (?U) не знает, но там \w и так юникодный
                Regex(o.query, opts)
            }
        } catch (_: Exception) { null }
    }

    private fun fieldOf(e: SubEvent, f: SearchField) = when (f) {
        SearchField.TEXT -> e.text
        SearchField.ACTOR -> e.actor
        SearchField.STYLE -> e.style
        SearchField.EFFECT -> e.effect
    }

    private fun withField(e: SubEvent, f: SearchField, v: String) = when (f) {
        SearchField.TEXT -> e.copy(text = v)
        SearchField.ACTOR -> e.copy(actor = v)
        SearchField.STYLE -> e.copy(style = v)
        SearchField.EFFECT -> e.copy(effect = v)
    }

    /** Индекс следующей подходящей строки после [fromIndex] (по кругу) или -1. */
    fun findNext(doc: SubtitleDocument, o: FindOptions, fromIndex: Int): Int {
        val re = buildRegex(o) ?: return -1
        val n = doc.events.size
        for (k in 1..n) {
            val i = ((fromIndex + k) % n + n) % n
            if (re.containsMatchIn(fieldOf(doc.events[i], o.field))) return i
        }
        return -1
    }

    /** Возвращает документ и число замен; -1 — ошибка в строке замены (например, ссылка на несуществующую группу). */
    fun replaceAll(doc: SubtitleDocument, o: FindOptions, replacement: String, ids: Set<Long>?): Pair<SubtitleDocument, Int> {
        val re = buildRegex(o) ?: return doc to 0
        var count = 0
        return try {
            val events = doc.events.map { e ->
                if (ids != null && e.id !in ids) return@map e
                val v = fieldOf(e, o.field)
                val matches = re.findAll(v).count()
                if (matches == 0) e
                else {
                    count += matches
                    val r = if (o.regex) re.replace(v, replacement) else re.replace(v, Regex.escapeReplacement(replacement))
                    withField(e, o.field, r)
                }
            }
            doc.copy(events = events) to count
        } catch (_: IllegalArgumentException) { doc to -1 } catch (_: IndexOutOfBoundsException) { doc to -1 }
    }

    /** Переименовывает стиль и обновляет все строки, которые на него ссылаются. */
    fun renameStyle(doc: SubtitleDocument, oldName: String, newStyle: AssStyle): SubtitleDocument {
        val styles = doc.styles.map { if (it.name == oldName) newStyle else it }
        val events = if (oldName != newStyle.name) doc.events.map { if (it.style == oldName) it.copy(style = newStyle.name) else it } else doc.events
        return doc.copy(styles = styles, events = events)
    }

    fun deleteStyle(doc: SubtitleDocument, name: String, replaceWith: String): SubtitleDocument =
        doc.copy(
            styles = doc.styles.filter { it.name != name },
            events = doc.events.map { if (it.style == name) it.copy(style = replaceWith) else it },
        )

    fun uniqueStyleName(doc: SubtitleDocument, base: String): String {
        if (doc.styles.none { it.name == base }) return base
        var n = 2
        while (doc.styles.any { it.name == "$base $n" }) n++
        return "$base $n"
    }
}
