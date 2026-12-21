package app.subdeck.render

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import app.subdeck.core.FontNames
import java.io.File

/**
 * Шрифты для рендера: пользовательские (импортированные в память приложения) + системные.
 * В ASS шрифт задаётся именем семейства, поэтому для каждого файла читаем его имя из таблицы 'name'.
 */
class FontManager(private val context: Context) {
    private data class Entry(val file: File, val info: FontNames.Info)

    private val dir = File(context.filesDir, "fonts").apply { mkdirs() }
    // reload() работает в фоне, typeface() — при рисовании кадра
    @Volatile private var entries: Map<String, List<Entry>> = emptyMap()
    @Volatile private var files: List<Entry> = emptyList()
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Typeface>()

    /** Читает файлы шрифтов целиком — вызывать не из главного потока. */
    fun reload() {
        val map = HashMap<String, MutableList<Entry>>()
        val all = mutableListOf<Entry>()
        dir.listFiles()?.forEach { f ->
            val info = FontNames.read(f.readBytes()) ?: FontNames.Info(f.nameWithoutExtension, "Regular", f.nameWithoutExtension)
            all.add(Entry(f, info))
            map.getOrPut(info.family.lowercase()) { mutableListOf() }.add(Entry(f, info))
            // также доступен по имени файла
            map.getOrPut(f.nameWithoutExtension.lowercase()) { mutableListOf() }.add(Entry(f, info))
        }
        entries = map
        files = all
        cache.clear()
    }

    fun userFamilies(): List<Pair<String, String>> =
        files.map { it.info.fullName to it.file.name }.sortedBy { it.first }

    fun familyNames(): List<String> =
        files.map { it.info.family }.distinct().sorted()

    /** Копирует шрифты в память приложения. Возвращает количество импортированных. */
    fun import(uris: List<Uri>): Int {
        var n = 0
        for (u in uris) {
            try {
                val bytes = context.contentResolver.openInputStream(u)?.use { it.readBytes() } ?: continue
                val info = FontNames.read(bytes) ?: continue
                val safe = info.fullName.replace(Regex("[^\\p{L}\\p{N} _.-]"), "_")
                val ext = if (bytes.size > 4 && String(bytes, 0, 4, Charsets.ISO_8859_1) == "OTTO") "otf" else "ttf"
                File(dir, "$safe.$ext").writeBytes(bytes)
                n++
            } catch (_: Exception) {}
        }
        reload()
        return n
    }

    fun delete(fileName: String) {
        File(dir, fileName).delete()
        reload()
    }

    fun typeface(name: String, bold: Boolean, italic: Boolean): Typeface {
        val key = "${name.lowercase()}|$bold|$italic"
        cache[key]?.let { return it }
        val style = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        val tf = userTypeface(name, bold, italic, style) ?: systemTypeface(name, style)
        cache[key] = tf
        return tf
    }

    private fun userTypeface(name: String, bold: Boolean, italic: Boolean, style: Int): Typeface? {
        val list = entries[name.trim().lowercase()] ?: return null
        val exact = list.firstOrNull { it.info.bold == bold && it.info.italic == italic }
        val chosen = exact ?: list.firstOrNull { !it.info.bold && !it.info.italic } ?: list.first()
        return try {
            val base = Typeface.createFromFile(chosen.file)
            // нет нужного начертания — синтетическое
            val need = (if (bold && !chosen.info.bold) Typeface.BOLD else 0) or (if (italic && !chosen.info.italic) Typeface.ITALIC else 0)
            if (need != 0) Typeface.create(base, need) else base
        } catch (_: Exception) { null }
    }

    private fun systemTypeface(name: String, style: Int): Typeface {
        val n = name.trim().lowercase()
        val family = when {
            n.isEmpty() -> "sans-serif"
            n.contains("times") || n.contains("georgia") || n.contains("serif") && !n.contains("sans") -> "serif"
            n.contains("courier") || n.contains("mono") || n.contains("consol") -> "monospace"
            n.contains("comic") -> "casual"
            n.contains("condensed") || n.contains("narrow") -> "sans-serif-condensed"
            else -> name.trim()
        }
        return Typeface.create(family, style)
    }
}
