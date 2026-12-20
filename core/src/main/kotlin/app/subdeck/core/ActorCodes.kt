package app.subdeck.core

/**
 * Распред по номерам: в поле «актёр» стоят коды ("4", "2 5", "1 2 3 4 6", "25"),
 * пользователь задаёт «код → имя», парные/групповые строки собираются автоматически.
 */
object ActorCodes {
    const val CODES_KEY = "SubDeck Codes"

    data class CodeInfo(val code: String, val lineCount: Int)

    data class Group(val raw: String, val codes: List<String>, val lineCount: Int)

    /**
     * Разбивает поле актёра на коды. Разделители — всё, кроме букв и цифр.
     * Слитное "25" делится на цифры, если такого кода нет, а каждая цифра — известный код.
     */
    fun tokens(actor: String, known: Set<String>): List<String> {
        val raw = actor.split(Regex("""[^\p{L}\p{N}]+""")).filter { it.isNotEmpty() }
        return raw.flatMap { t ->
            if (t in known) listOf(t)
            else if (t.length > 1 && t.all { it.isDigit() } && t.all { it.toString() in known }) t.map { it.toString() }
            else listOf(t)
        }
    }

    /** Похоже ли поле на распред номерами (только цифры и разделители). */
    fun isCodeField(actor: String): Boolean {
        val a = actor.trim()
        return a.isNotEmpty() && a.any { it.isDigit() } && a.all { it.isDigit() || !it.isLetterOrDigit() }
    }

    /** Одиночные коды (поле состоит из одного токена) — базовый «словарь». */
    fun baseCodes(doc: SubtitleDocument, extra: Set<String> = emptySet()): Set<String> {
        val singles = doc.events.mapNotNull { e ->
            val a = e.actor.trim()
            if (isCodeField(a)) a.split(Regex("""[^\p{N}]+""")).filter { it.isNotEmpty() }.singleOrNull() else null
        }.toSet()
        val digits = (singles + extra).filter { it.length == 1 }.toSet()
        // «25» — это пара 2+5, если оба номера есть сами по себе; иначе — отдельный номер 25
        return singles.filter { it.length == 1 || !it.all { c -> c.toString() in digits } }.toSet() + extra
    }

    /** Все коды, встречающиеся в строках (включая входящие в пары), с числом строк. */
    fun collect(doc: SubtitleDocument): List<CodeInfo> {
        val base = baseCodes(doc)
        val counts = LinkedHashMap<String, Int>()
        for (e in doc.events) {
            if (!isCodeField(e.actor)) continue
            for (t in tokens(e.actor, base).distinct()) counts[t] = (counts[t] ?: 0) + 1
        }
        return counts.entries
            .sortedWith(compareBy({ it.key.toIntOrNull() ?: Int.MAX_VALUE }, { it.key }))
            .map { CodeInfo(it.key, it.value) }
    }

    /** Группы (строки с 2+ кодами). */
    fun groups(doc: SubtitleDocument): List<Group> {
        val base = baseCodes(doc)
        val m = LinkedHashMap<String, Pair<List<String>, Int>>()
        for (e in doc.events) {
            val a = e.actor.trim()
            if (!isCodeField(a)) continue
            val t = tokens(a, base)
            if (t.size < 2) continue
            val prev = m[a]
            m[a] = t to ((prev?.second ?: 0) + 1)
        }
        return m.map { Group(it.key, it.value.first, it.value.second) }.sortedByDescending { it.lineCount }
    }

    fun resolve(actor: String, map: Map<String, String>, base: Set<String>, joiner: String): String? {
        if (!isCodeField(actor)) return null
        val t = tokens(actor, base)
        if (t.none { map[it]?.isNotBlank() == true }) return null
        return t.map { map[it]?.trim()?.ifEmpty { null } ?: it }.distinct().joinToString(joiner)
    }

    /**
     * Применяет соответствие. [split] — строку с несколькими кодами размножить: по копии на каждого актёра.
     * Возвращает новый документ и число изменённых строк.
     */
    fun apply(
        doc: SubtitleDocument,
        map: Map<String, String>,
        joiner: String = ", ",
        split: Boolean = false,
    ): Pair<SubtitleDocument, Int> {
        val clean = map.mapValues { it.value.trim() }.filter { it.value.isNotEmpty() }
        val base = baseCodes(doc, clean.keys)
        var changed = 0
        val out = ArrayList<SubEvent>(doc.events.size)
        for (e in doc.events) {
            val names = if (isCodeField(e.actor)) tokens(e.actor, base).map { clean[it] ?: it }.distinct() else null
            if (names == null || tokens(e.actor, base).none { it in clean }) { out.add(e); continue }
            changed++
            if (split && names.size > 1) {
                names.forEachIndexed { i, n -> out.add(e.copy(id = if (i == 0) e.id else newEventId(), actor = n)) }
            } else out.add(e.copy(actor = names.joinToString(joiner)))
        }
        var d = doc.copy(events = out)
        // запоминаем словарь в файле, чтобы можно было повторить
        val saved = (load(doc) + clean).entries.joinToString("|") { "${it.key}=${it.value.replace("|", "/").replace("=", "-")}" }
        d = d.withInfo(CODES_KEY, saved.ifEmpty { null })
        // список актёров: убираем коды, добавляем имена
        val stored = Actors.stored(d).filter { !isCodeField(it) }
        val newNames = clean.values.distinct()
        d = d.withInfo(SubtitleDocument.ACTORS_KEY, (stored + newNames).distinct().joinToString("|").ifEmpty { null })
        return d to changed
    }

    fun load(doc: SubtitleDocument): Map<String, String> =
        doc.info(CODES_KEY)?.split('|')?.mapNotNull {
            val i = it.indexOf('=')
            if (i > 0) it.substring(0, i).trim() to it.substring(i + 1).trim() else null
        }?.toMap() ?: emptyMap()
}
