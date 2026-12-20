package app.subdeck.core

import java.util.concurrent.atomic.AtomicLong

/** Цвет в терминах ASS: alpha 0 = непрозрачный, 255 = полностью прозрачный. */
data class AssColor(val r: Int, val g: Int, val b: Int, val a: Int = 0) {
    /** Формат для стилей: &HAABBGGRR */
    fun toAss(): String = "&H%02X%02X%02X%02X".format(a, b, g, r)

    /** Формат для тегов override (\c): &HBBGGRR& */
    fun toAssTag(): String = "&H%02X%02X%02X&".format(b, g, r)

    /** Android ARGB (alpha 255 = непрозрачный). */
    fun toArgb(): Int = ((255 - a) shl 24) or (r shl 16) or (g shl 8) or b

    fun toHexRgb(): String = "#%02X%02X%02X".format(r, g, b)

    companion object {
        val WHITE = AssColor(255, 255, 255)
        val BLACK = AssColor(0, 0, 0)

        fun fromArgb(argb: Int): AssColor = AssColor(
            r = (argb shr 16) and 0xFF,
            g = (argb shr 8) and 0xFF,
            b = argb and 0xFF,
            a = 255 - ((argb ushr 24) and 0xFF),
        )

        /** Разбирает &HAABBGGRR, &HBBGGRR&, H00FFFFFF и десятичную запись (SSA). */
        fun parse(raw: String): AssColor? {
            var s = raw.trim()
            if (s.isEmpty()) return null
            val isHex = s.startsWith("&H", true) || s.startsWith("H", true) || s.startsWith("0x", true)
            s = s.removePrefix("&").removePrefix("H").removePrefix("h")
                .removePrefix("0x").removePrefix("0X").trimEnd('&')
            val v: Long = if (isHex) {
                s.toLongOrNull(16) ?: return null
            } else {
                s.toLongOrNull() ?: s.toLongOrNull(16) ?: return null
            }
            return AssColor(
                r = (v and 0xFF).toInt(),
                g = ((v shr 8) and 0xFF).toInt(),
                b = ((v shr 16) and 0xFF).toInt(),
                a = ((v shr 24) and 0xFF).toInt(),
            )
        }

        fun parseHexRgb(hex: String): AssColor? {
            val s = hex.trim().removePrefix("#")
            if (s.length != 6) return null
            val v = s.toIntOrNull(16) ?: return null
            return AssColor((v shr 16) and 0xFF, (v shr 8) and 0xFF, v and 0xFF)
        }
    }
}

data class AssStyle(
    val name: String = "Default",
    val fontName: String = "Arial",
    val fontSize: Double = 64.0,
    val primary: AssColor = AssColor.WHITE,
    val secondary: AssColor = AssColor(255, 0, 0),
    val outlineColor: AssColor = AssColor.BLACK,
    val back: AssColor = AssColor(0, 0, 0, 0),
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strikeOut: Boolean = false,
    val scaleX: Double = 100.0,
    val scaleY: Double = 100.0,
    val spacing: Double = 0.0,
    val angle: Double = 0.0,
    /** 1 = контур + тень, 3 = непрозрачная плашка. */
    val borderStyle: Int = 1,
    val outline: Double = 3.0,
    val shadow: Double = 1.0,
    /** Нумпад-выравнивание 1..9. */
    val alignment: Int = 2,
    val marginL: Int = 40,
    val marginR: Int = 40,
    val marginV: Int = 40,
    val encoding: Int = 1,
)

private val idCounter = AtomicLong(1)
fun newEventId(): Long = idCounter.getAndIncrement()

data class SubEvent(
    val id: Long = newEventId(),
    val isComment: Boolean = false,
    val layer: Int = 0,
    val start: Long = 0,
    val end: Long = 5000,
    val style: String = "Default",
    val actor: String = "",
    val marginL: Int = 0,
    val marginR: Int = 0,
    val marginV: Int = 0,
    val effect: String = "",
    val text: String = "",
) {
    val duration: Long get() = end - start
}

data class InfoEntry(val key: String, val value: String) {
    val isComment: Boolean get() = key.startsWith(";")
}

data class RawSection(val name: String, val lines: List<String>)

data class SubtitleDocument(
    val scriptInfo: List<InfoEntry> = defaultInfo(),
    val styles: List<AssStyle> = listOf(AssStyle()),
    val events: List<SubEvent> = emptyList(),
    val extraSections: List<RawSection> = emptyList(),
) {
    fun info(key: String): String? =
        scriptInfo.firstOrNull { !it.isComment && it.key.equals(key, true) }?.value

    fun withInfo(key: String, value: String?): SubtitleDocument {
        val idx = scriptInfo.indexOfFirst { !it.isComment && it.key.equals(key, true) }
        val list = scriptInfo.toMutableList()
        when {
            value == null && idx >= 0 -> list.removeAt(idx)
            value == null -> {}
            idx >= 0 -> list[idx] = InfoEntry(list[idx].key, value)
            else -> list.add(InfoEntry(key, value))
        }
        return copy(scriptInfo = list)
    }

    /** PlayRes с теми же умолчаниями, что и у libass. */
    val playRes: Pair<Int, Int>
        get() {
            val x = info("PlayResX")?.trim()?.toIntOrNull()?.takeIf { it > 0 }
            val y = info("PlayResY")?.trim()?.toIntOrNull()?.takeIf { it > 0 }
            return when {
                x == null && y == null -> 384 to 288
                y == null -> x!! to (if (x == 1280) 1024 else x * 3 / 4)
                x == null -> (if (y == 1024) 1280 else y * 4 / 3) to y
                else -> x to y
            }
        }

    val wrapStyle: Int get() = info("WrapStyle")?.trim()?.toIntOrNull() ?: 0

    val scaledBorderAndShadow: Boolean
        get() = info("ScaledBorderAndShadow")?.trim()?.equals("no", true) != true

    fun style(name: String): AssStyle =
        styles.firstOrNull { it.name == name }
            ?: styles.firstOrNull { it.name.equals(name, true) }
            ?: styles.firstOrNull { it.name == "Default" }
            ?: styles.firstOrNull()
            ?: AssStyle()

    fun eventIndex(id: Long): Int = events.indexOfFirst { it.id == id }

    companion object {
        const val ACTORS_KEY = "SubDeck Actors"

        fun defaultInfo(): List<InfoEntry> = listOf(
            InfoEntry("Title", "New subtitles"),
            InfoEntry("ScriptType", "v4.00+"),
            InfoEntry("WrapStyle", "0"),
            InfoEntry("ScaledBorderAndShadow", "yes"),
            InfoEntry("YCbCr Matrix", "TV.709"),
            InfoEntry("PlayResX", "1920"),
            InfoEntry("PlayResY", "1080"),
        )

        fun newDocument(): SubtitleDocument = SubtitleDocument(
            events = listOf(SubEvent(start = 0, end = 5000)),
        )
    }
}
