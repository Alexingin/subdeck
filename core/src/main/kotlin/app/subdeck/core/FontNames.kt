package app.subdeck.core

/** Читает имя семейства и начертание из таблицы 'name' шрифта TTF/OTF/TTC. */
object FontNames {
    data class Info(val family: String, val subfamily: String, val fullName: String) {
        val bold: Boolean get() = subfamily.contains("bold", true) || fullName.contains("bold", true)
        val italic: Boolean get() = subfamily.contains("italic", true) || subfamily.contains("oblique", true)
    }

    fun read(bytes: ByteArray): Info? = try {
        var base = 0
        if (tag(bytes, 0) == "ttcf") base = u32(bytes, 12).toInt()
        val numTables = u16(bytes, base + 4)
        var nameOffset = -1
        for (i in 0 until numTables) {
            val rec = base + 12 + i * 16
            if (tag(bytes, rec) == "name") { nameOffset = u32(bytes, rec + 8).toInt(); break }
        }
        if (nameOffset < 0) null else parseName(bytes, nameOffset)
    } catch (_: Exception) { null }

    private fun parseName(b: ByteArray, off: Int): Info? {
        val count = u16(b, off + 2)
        val strOff = off + u16(b, off + 4)
        val found = HashMap<Int, String>()
        val priority = HashMap<Int, Int>()
        for (i in 0 until count) {
            val r = off + 6 + i * 12
            val platform = u16(b, r)
            val encoding = u16(b, r + 2)
            val lang = u16(b, r + 4)
            val nameId = u16(b, r + 6)
            val len = u16(b, r + 8)
            val o = strOff + u16(b, r + 10)
            if (nameId !in listOf(1, 2, 4, 16, 17)) continue
            if (o + len > b.size) continue
            val (value, prio) = when {
                platform == 3 && (encoding == 1 || encoding == 10) ->
                    String(b, o, len, Charsets.UTF_16BE) to (if (lang == 0x409) 3 else 2)
                platform == 0 -> String(b, o, len, Charsets.UTF_16BE) to 2
                platform == 1 && encoding == 0 -> String(b, o, len, Charsets.ISO_8859_1) to 1
                else -> continue
            }
            if ((priority[nameId] ?: -1) < prio) { found[nameId] = value; priority[nameId] = prio }
        }
        // ID 1/2 — то, как шрифт называют в ASS (GDI-имя); 16/17 — «типографское» семейство.
        val family = found[1] ?: found[16] ?: return null
        return Info(family.trim(), (found[2] ?: found[17] ?: "Regular").trim(), (found[4] ?: family).trim())
    }

    private fun u16(b: ByteArray, o: Int) = ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)
    private fun u32(b: ByteArray, o: Int) = (u16(b, o).toLong() shl 16) or u16(b, o + 2).toLong()
    private fun tag(b: ByteArray, o: Int) = String(b, o, 4, Charsets.ISO_8859_1)
}
