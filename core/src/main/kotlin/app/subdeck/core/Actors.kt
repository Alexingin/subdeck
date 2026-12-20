package app.subdeck.core

data class ActorInfo(val name: String, val lineCount: Int)

/**
 * Работа с актёрами. В ASS нет отдельного списка актёров — он выводится из поля Name строк.
 * Чтобы можно было заранее завести актёров (до расстановки), список дополнительно хранится
 * в [Script Info] под ключом "SubDeck Actors" (имена через "|"). Aegisub такой ключ сохраняет.
 */
object Actors {
    private const val SEP = "|"

    fun stored(doc: SubtitleDocument): List<String> =
        // старые версии могли сохранить сюда «Иванов, Цуркан» — делим на отдельных актёров
        doc.info(SubtitleDocument.ACTORS_KEY)?.split(SEP)?.flatMap { ActorCodes.tokens(it) }?.distinct() ?: emptyList()

    private fun withStored(doc: SubtitleDocument, names: List<String>): SubtitleDocument {
        val clean = names.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        return doc.withInfo(SubtitleDocument.ACTORS_KEY, if (clean.isEmpty()) null else clean.joinToString(SEP))
    }

    /** Все актёры: сначала сохранённый порядок, затем найденные в строках (по первому появлению). */
    fun list(doc: SubtitleDocument): List<ActorInfo> {
        val counts = LinkedHashMap<String, Int>()
        for (n in stored(doc)) counts[n] = 0
        for (e in doc.events) {
            // «Петров, Сидоров» — строка засчитывается обоим
            for (a in ActorCodes.tokens(e.actor)) counts[a] = (counts[a] ?: 0) + 1
        }
        return counts.map { ActorInfo(it.key, it.value) }
    }

    /** Первый актёр поля («Петров; Сидоров» → «Петров») — для цвета метки. */
    fun primaryOf(field: String): String = ActorCodes.tokens(field).firstOrNull() ?: field.trim()

    fun names(doc: SubtitleDocument): List<String> = list(doc).map { it.name }

    fun add(doc: SubtitleDocument, name: String): SubtitleDocument {
        val n = name.trim()
        if (n.isEmpty()) return doc
        val current = names(doc)
        return if (n in current) withStored(doc, current) else withStored(doc, current + n)
    }

    /** Переименование актёра во всех строках. Если новое имя уже есть — фактически слияние. */
    fun rename(doc: SubtitleDocument, old: String, new: String): SubtitleDocument {
        val n = new.trim()
        if (n.isEmpty() || n == old) return doc
        val order = names(doc).map { if (it == old) n else it }.distinct()
        val events = doc.events.map { if (ActorCodes.hasActor(it.actor, old)) it.copy(actor = ActorCodes.mapTokens(it.actor) { t -> if (t == old) n else t }) else it }
        return withStored(doc.copy(events = events), order)
    }

    fun merge(doc: SubtitleDocument, from: Collection<String>, into: String): SubtitleDocument {
        var d = doc
        for (f in from) if (f != into) d = rename(d, f, into)
        return d
    }

    /** Удаляет актёра из списка; [clearLines] — также очищает поле у его строк. */
    fun remove(doc: SubtitleDocument, name: String, clearLines: Boolean = true): SubtitleDocument {
        val events = if (clearLines) doc.events.map { if (ActorCodes.hasActor(it.actor, name)) it.copy(actor = ActorCodes.mapTokens(it.actor) { t -> if (t == name) null else t }) else it } else doc.events
        val d = doc.copy(events = events)
        return withStored(d, names(d).filter { it != name })
    }

    fun moveInList(doc: SubtitleDocument, name: String, delta: Int): SubtitleDocument {
        val l = names(doc).toMutableList()
        val i = l.indexOf(name)
        if (i < 0) return doc
        val j = (i + delta).coerceIn(0, l.size - 1)
        l.removeAt(i); l.add(j, name)
        return withStored(doc, l)
    }

    fun assign(doc: SubtitleDocument, ids: Set<Long>, actor: String): SubtitleDocument {
        val a = actor.trim()
        var r = doc.copy(events = doc.events.map { if (it.id in ids) it.copy(actor = a) else it })
        for (t in ActorCodes.tokens(a)) r = add(r, t)
        return r
    }

    /** Актёр = имя стиля (для скриптов, где персонажи разведены по стилям). */
    fun fromStyle(doc: SubtitleDocument, ids: Set<Long>?): SubtitleDocument {
        val d = doc.copy(events = doc.events.map { if ((ids == null || it.id in ids) && !it.isComment) it.copy(actor = it.style) else it })
        return withStored(d, names(d))
    }

    private val PREFIX_COLON = Regex("""^\s*(\{[^}]*\})?\s*([^\s:{}\\][^:{}\\]{0,30}?)\s*:\s+(.+)$""")
    private val PREFIX_BRACKET = Regex("""^\s*(\{[^}]*\})?\s*\[([^\]]{1,32})\]\s*(.+)$""")
    private val PREFIX_DASH = Regex("""^\s*(\{[^}]*\})?\s*([^\s:{}\\\-–—][^:{}\\\-–—]{0,30}?)\s+[-–—]\s+(.+)$""")

    enum class PrefixStyle(val title: String) {
        COLON("Имя: реплика"),
        BRACKETS("[Имя] реплика"),
        DASH("Имя — реплика"),
    }

    data class Extracted(val id: Long, val actor: String, val newText: String)

    /** Находит строки вида «Имя: реплика», не трогая документ (для предпросмотра). */
    fun findPrefixed(doc: SubtitleDocument, style: PrefixStyle, ids: Set<Long>?): List<Extracted> {
        val re = when (style) {
            PrefixStyle.COLON -> PREFIX_COLON
            PrefixStyle.BRACKETS -> PREFIX_BRACKET
            PrefixStyle.DASH -> PREFIX_DASH
        }
        return doc.events.mapNotNull { e ->
            if (ids != null && e.id !in ids) return@mapNotNull null
            val m = re.find(e.text) ?: return@mapNotNull null
            val tags = m.groupValues[1]
            val name = m.groupValues[2].trim()
            if (name.isEmpty() || name.any { it.isDigit() } && name.all { it.isDigit() || it == ':' }) return@mapNotNull null
            Extracted(e.id, name, tags + m.groupValues[3])
        }
    }

    fun applyExtracted(doc: SubtitleDocument, items: List<Extracted>): SubtitleDocument {
        val map = items.associateBy { it.id }
        val d = doc.copy(events = doc.events.map { e -> map[e.id]?.let { e.copy(actor = it.actor, text = it.newText) } ?: e })
        return withStored(d, names(d))
    }

    /** Стабильный цвет для актёра (ARGB). */
    fun colorFor(name: String): Int {
        if (name.isEmpty()) return 0xFF808080.toInt()
        val palette = intArrayOf(
            0xFFE57373.toInt(), 0xFF64B5F6.toInt(), 0xFF81C784.toInt(), 0xFFFFB74D.toInt(),
            0xFFBA68C8.toInt(), 0xFF4DD0E1.toInt(), 0xFFF06292.toInt(), 0xFFAED581.toInt(),
            0xFF9575CD.toInt(), 0xFFFFD54F.toInt(), 0xFF4DB6AC.toInt(), 0xFFFF8A65.toInt(),
            0xFF7986CB.toInt(), 0xFFA1887F.toInt(), 0xFF90A4AE.toInt(), 0xFFDCE775.toInt(),
        )
        var h = 0
        for (c in name) h = h * 31 + c.code
        return palette[Math.floorMod(h, palette.size)]
    }
}
