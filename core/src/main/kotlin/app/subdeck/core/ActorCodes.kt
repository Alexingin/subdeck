package app.subdeck.core

/**
 * Распред: в поле «актёр» стоят роли — номера ("4", "2 5"), имена персонажей ("Наруто", "Наруто, Саске") и т.п.
 * Пользователь задаёт «роль → актёр», парные и групповые строки собираются автоматически.
 */
object ActorCodes {
    const val CODES_KEY = "SubDeck Codes"

    /** Явные разделители нескольких ролей в одном поле. */
    private val SEPARATORS = Regex("""\s*[,/+;&]\s*""")
    private val NUMERIC_SPLIT = Regex("""[^\p{N}]+""")

    data class CodeInfo(val code: String, val lineCount: Int)

    data class Group(val raw: String, val codes: List<String>, val lineCount: Int)

    data class ActorStat(val name: String, val total: Int, val solo: Int, val inGroups: Int)

    /** Поле состоит только из цифр и разделителей («2 5», «1, 3»). */
    fun isCodeField(actor: String): Boolean {
        val a = actor.trim()
        return a.isNotEmpty() && a.any { it.isDigit() } && a.all { it.isDigit() || !it.isLetterOrDigit() }
    }

    /**
     * Делит поле на роли:
     *  - только цифры → любые не-цифры разделяют («2 5», «2,5»); слитное «25» — номер 25;
     *  - иначе разделители `,` `/` `+` `;` `&`; пробел не делит («Ли Рок» — одна роль).
     */
    fun tokens(actor: String): List<String> {
        val a = actor.trim()
        if (a.isEmpty()) return emptyList()
        val parts = if (isCodeField(a)) a.split(NUMERIC_SPLIT) else a.split(SEPARATORS)
        return parts.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    /** Заменяет/убирает роли в поле, сохраняя его разделитель. [f] возвращает null — убрать роль. */
    fun mapTokens(actor: String, f: (String) -> String?): String {
        val t = tokens(actor)
        if (t.isEmpty()) return actor
        val joiner = if (isCodeField(actor)) (NUMERIC_SPLIT.find(actor.trim())?.value ?: " ")
        else SEPARATORS.find(actor)?.value ?: ", "
        return t.mapNotNull { f(it)?.trim()?.ifEmpty { null } }.distinct().joinToString(joiner)
    }

    fun hasActor(actor: String, name: String): Boolean = name in tokens(actor)

    private fun sortKey(code: String) = code.toIntOrNull() ?: Int.MAX_VALUE

    /** Все роли из строк (кроме комментариев) с числом строк. Номера — по возрастанию, затем по частоте. */
    fun collect(doc: SubtitleDocument): List<CodeInfo> {
        val counts = LinkedHashMap<String, Int>()
        for (e in doc.events) {
            if (e.isComment) continue
            for (t in tokens(e.actor)) counts[t] = (counts[t] ?: 0) + 1
        }
        return counts.entries
            .sortedWith(compareBy<Map.Entry<String, Int>>({ sortKey(it.key) }, { -it.value }, { it.key.lowercase() }))
            .map { CodeInfo(it.key, it.value) }
    }

    /** Сочетания (поля с 2+ ролями), по убыванию числа строк. */
    fun groups(doc: SubtitleDocument): List<Group> {
        val m = LinkedHashMap<String, Pair<List<String>, Int>>()
        for (e in doc.events) {
            if (e.isComment) continue
            val t = tokens(e.actor)
            if (t.size < 2) continue
            val key = e.actor.trim()
            m[key] = t to ((m[key]?.second ?: 0) + 1)
        }
        return m.map { Group(it.key, it.value.first, it.value.second) }.sortedByDescending { it.lineCount }
    }

    /** Итог по актёрам с учётом текущего соответствия (роли без актёра считаются как есть). */
    fun stats(doc: SubtitleDocument, map: Map<String, String> = emptyMap()): List<ActorStat> {
        val total = LinkedHashMap<String, IntArray>()
        for (e in doc.events) {
            if (e.isComment) continue
            val names = tokens(e.actor).map { map[it]?.trim()?.ifEmpty { null } ?: it }.distinct()
            for (n in names) {
                val arr = total.getOrPut(n) { IntArray(2) }
                if (names.size == 1) arr[0]++ else arr[1]++
            }
        }
        return total.map { ActorStat(it.key, it.value[0] + it.value[1], it.value[0], it.value[1]) }
            .sortedByDescending { it.total }
    }

    fun unassignedCount(doc: SubtitleDocument): Int = doc.events.count { !it.isComment && it.actor.isBlank() }

    /** Во что превратится поле после применения (null — не изменится). */
    fun resolve(actor: String, map: Map<String, String>, joiner: String): String? {
        val t = tokens(actor)
        if (t.none { map[it]?.isNotBlank() == true }) return null
        return t.map { map[it]?.trim()?.ifEmpty { null } ?: it }.distinct().joinToString(joiner)
    }

    /**
     * Применяет соответствие. [split] — строку с несколькими ролями размножить: по копии на каждого актёра.
     * Возвращает новый документ и число изменённых строк.
     */
    fun apply(
        doc: SubtitleDocument,
        map: Map<String, String>,
        joiner: String = "; ",
        split: Boolean = false,
    ): Pair<SubtitleDocument, Int> {
        val clean = map.mapValues { it.value.trim() }.filter { it.value.isNotEmpty() }
        var changed = 0
        val out = ArrayList<SubEvent>(doc.events.size)
        for (e in doc.events) {
            val t = tokens(e.actor)
            if (t.none { it in clean }) { out.add(e); continue }
            val names = t.map { clean[it] ?: it }.distinct()
            changed++
            if (split && names.size > 1) {
                names.forEachIndexed { i, n -> out.add(e.copy(id = if (i == 0) e.id else newEventId(), actor = n)) }
            } else out.add(e.copy(actor = names.joinToString(joiner)))
        }
        var d = doc.copy(events = out)
        // запоминаем соответствие в файле, чтобы можно было повторить
        val saved = (load(doc) + clean).entries.joinToString("|") { "${esc(it.key)}=${esc(it.value)}" }
        d = d.withInfo(CODES_KEY, saved.ifEmpty { null })
        // список актёров: убираем расписанные роли, добавляем актёров
        val replaced = clean.filter { it.key != it.value }.keys
        val stored = Actors.stored(d).filter { it !in replaced }
        d = d.withInfo(SubtitleDocument.ACTORS_KEY, (stored + clean.values.distinct()).distinct().joinToString("|").ifEmpty { null })
        return d to changed
    }

    private fun esc(s: String) = s.replace("%", "%25").replace("|", "%7C").replace("=", "%3D")
    private fun unesc(s: String) = s.replace("%7C", "|").replace("%3D", "=").replace("%25", "%")

    fun load(doc: SubtitleDocument): Map<String, String> =
        doc.info(CODES_KEY)?.split('|')?.mapNotNull {
            val i = it.indexOf('=')
            if (i > 0) unesc(it.substring(0, i).trim()) to unesc(it.substring(i + 1).trim()) else null
        }?.toMap() ?: emptyMap()
}
