package app.subdeck.core

data class Tag(val name: String, val arg: String) {
    /** Аргументы в скобках: \pos(1,2) -> ["1","2"]. */
    val args: List<String>
        get() {
            val a = arg.trim()
            if (!a.startsWith("(")) return if (a.isEmpty()) emptyList() else listOf(a)
            val inner = a.removePrefix("(").removeSuffix(")")
            return inner.split(',').map { it.trim() }
        }
}

/** Состояние форматирования фрагмента текста после применения тегов. */
data class RunState(
    val fontName: String,
    val fontSize: Double,
    val bold: Boolean,
    val italic: Boolean,
    val underline: Boolean,
    val strikeOut: Boolean,
    val primary: AssColor,
    val secondary: AssColor,
    val outlineColor: AssColor,
    val back: AssColor,
    val borderX: Double,
    val borderY: Double,
    val shadowX: Double,
    val shadowY: Double,
    val scaleX: Double,
    val scaleY: Double,
    val spacing: Double,
    val blur: Double,
    val drawing: Int,
) {
    companion object {
        fun from(s: AssStyle) = RunState(
            fontName = s.fontName, fontSize = s.fontSize, bold = s.bold, italic = s.italic,
            underline = s.underline, strikeOut = s.strikeOut, primary = s.primary,
            secondary = s.secondary, outlineColor = s.outlineColor, back = s.back,
            borderX = s.outline, borderY = s.outline, shadowX = s.shadow, shadowY = s.shadow,
            scaleX = s.scaleX, scaleY = s.scaleY, spacing = s.spacing, blur = 0.0, drawing = 0,
        )
    }
}

sealed interface Piece
data class TextPiece(val text: String, val state: RunState) : Piece
/** Жёсткий перенос \N. */
data object HardBreak : Piece
/** Мягкий перенос \n (работает только при WrapStyle 2). */
data object SoftBreak : Piece

data class ParsedLine(
    val pieces: List<Piece>,
    val alignment: Int,
    val pos: Pair<Double, Double>?,
    val move: Move?,
    val fade: Pair<Int, Int>?,
    val rotation: Double,
    val origin: Pair<Double, Double>?,
)

data class Move(val x1: Double, val y1: Double, val x2: Double, val y2: Double, val t1: Int, val t2: Int)

object OverrideTags {
    // Порядок важен: длинные имена раньше коротких префиксов.
    private val NAMES = listOf(
        "xbord", "ybord", "xshad", "yshad", "iclip", "alpha", "fscx", "fscy", "fade", "move",
        "clip", "bord", "shad", "blur", "fad", "pos", "org", "frx", "fry", "frz", "fsp", "pbo",
        "fax", "fay", "fs", "fn", "fe", "fr", "an", "be", "kf", "ko", "1c", "2c", "3c", "4c",
        "1a", "2a", "3a", "4a", "a", "b", "i", "u", "s", "c", "k", "K", "q", "r", "p", "t",
    )

    fun parseBlock(block: String): List<Tag> {
        val res = mutableListOf<Tag>()
        var i = 0
        while (i < block.length) {
            if (block[i] != '\\') { i++; continue }
            i++
            val name = NAMES.firstOrNull { block.startsWith(it, i) }
            if (name == null) {
                // неизвестный тег — пропускаем до следующего '\'
                while (i < block.length && block[i] != '\\') i++
                continue
            }
            i += name.length
            val argStart = i
            if (i < block.length && block[i] == '(') {
                var depth = 0
                while (i < block.length) {
                    if (block[i] == '(') depth++
                    if (block[i] == ')') { depth--; if (depth == 0) { i++; break } }
                    i++
                }
            } else {
                while (i < block.length && block[i] != '\\' && block[i] != '(') i++
                if (i < block.length && block[i] == '(') {
                    // \t(...) без пробела не попадёт сюда; на всякий случай съедаем скобки
                    var depth = 0
                    while (i < block.length) {
                        if (block[i] == '(') depth++
                        if (block[i] == ')') { depth--; if (depth == 0) { i++; break } }
                        i++
                    }
                }
            }
            res.add(Tag(name, block.substring(argStart, i)))
        }
        return res
    }

    /** Убирает {...}, \N -> разделитель, \h -> пробел. */
    fun strip(text: String, lineBreak: String = " "): String {
        val sb = StringBuilder()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '{') {
                val close = text.indexOf('}', i)
                if (close < 0) { sb.append(text, i, text.length); break }
                i = close + 1; continue
            }
            if (c == '\\' && i + 1 < text.length) {
                when (text[i + 1]) {
                    'N' -> { sb.append(lineBreak); i += 2; continue }
                    'n' -> { sb.append(lineBreak); i += 2; continue }
                    'h' -> { sb.append(' '); i += 2; continue }
                }
            }
            sb.append(c); i++
        }
        return sb.toString()
    }

    fun isDrawing(text: String): Boolean = Regex("""\\p[1-9]""").containsMatchIn(text)

    /** Количество «значимых» символов (буквы и цифры) — для CPS. */
    fun visibleChars(text: String): Int = strip(text).count { it.isLetterOrDigit() }

    fun cps(e: SubEvent): Double {
        val d = e.duration
        if (d <= 0) return 0.0
        return visibleChars(e.text) * 1000.0 / d
    }

    private fun d(s: String?) = s?.trim()?.toDoubleOrNull()

    private fun alphaOf(arg: String): Int? {
        val s = arg.trim().removePrefix("&").removePrefix("H").removePrefix("h").trimEnd('&')
        return s.toIntOrNull(16)?.coerceIn(0, 255)
    }

    private fun colorOf(arg: String): AssColor? = AssColor.parse(arg)?.copy(a = 0)

    /** Разбирает строку на фрагменты с итоговым форматированием — для рендера. */
    fun parseLine(text: String, baseStyle: AssStyle, styleLookup: (String) -> AssStyle?): ParsedLine {
        val pieces = mutableListOf<Piece>()
        var state = RunState.from(baseStyle)
        var alignment = baseStyle.alignment
        var alignmentSet = false
        var pos: Pair<Double, Double>? = null
        var move: Move? = null
        var fade: Pair<Int, Int>? = null
        var rotation = baseStyle.angle
        var origin: Pair<Double, Double>? = null
        val buf = StringBuilder()

        fun flush() {
            if (buf.isNotEmpty()) {
                if (state.drawing == 0) pieces.add(TextPiece(buf.toString(), state))
                buf.setLength(0)
            }
        }

        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '{') {
                val close = text.indexOf('}', i)
                if (close < 0) { buf.append(text, i, text.length); break }
                flush()
                for (tag in parseBlock(text.substring(i + 1, close))) {
                    val a = tag.arg
                    val args = tag.args
                    state = when (tag.name) {
                        "b" -> state.copy(bold = (a.trim().toIntOrNull() ?: 0).let { it == 1 || it >= 500 })
                        "i" -> state.copy(italic = a.trim() == "1")
                        "u" -> state.copy(underline = a.trim() == "1")
                        "s" -> state.copy(strikeOut = a.trim() == "1")
                        "fn" -> state.copy(fontName = a.trim().ifEmpty { baseStyle.fontName })
                        "fs" -> {
                            val t = a.trim()
                            val v = d(t.removePrefix("+").removePrefix("-"))
                            when {
                                v == null -> state.copy(fontSize = baseStyle.fontSize)
                                t.startsWith("+") -> state.copy(fontSize = state.fontSize * (1 + v / 10))
                                t.startsWith("-") -> state.copy(fontSize = state.fontSize * (1 - v / 10))
                                else -> state.copy(fontSize = v)
                            }
                        }
                        "fscx" -> state.copy(scaleX = d(a) ?: baseStyle.scaleX)
                        "fscy" -> state.copy(scaleY = d(a) ?: baseStyle.scaleY)
                        "fsp" -> state.copy(spacing = d(a) ?: baseStyle.spacing)
                        "bord" -> (d(a) ?: baseStyle.outline).let { state.copy(borderX = it, borderY = it) }
                        "xbord" -> state.copy(borderX = d(a) ?: baseStyle.outline)
                        "ybord" -> state.copy(borderY = d(a) ?: baseStyle.outline)
                        "shad" -> (d(a) ?: baseStyle.shadow).let { state.copy(shadowX = it, shadowY = it) }
                        "xshad" -> state.copy(shadowX = d(a) ?: baseStyle.shadow)
                        "yshad" -> state.copy(shadowY = d(a) ?: baseStyle.shadow)
                        "blur", "be" -> state.copy(blur = d(a) ?: 0.0)
                        "c", "1c" -> state.copy(primary = (colorOf(a) ?: baseStyle.primary).copy(a = state.primary.a))
                        "2c" -> state.copy(secondary = (colorOf(a) ?: baseStyle.secondary).copy(a = state.secondary.a))
                        "3c" -> state.copy(outlineColor = (colorOf(a) ?: baseStyle.outlineColor).copy(a = state.outlineColor.a))
                        "4c" -> state.copy(back = (colorOf(a) ?: baseStyle.back).copy(a = state.back.a))
                        "alpha" -> alphaOf(a)?.let {
                            state.copy(
                                primary = state.primary.copy(a = it), secondary = state.secondary.copy(a = it),
                                outlineColor = state.outlineColor.copy(a = it), back = state.back.copy(a = it),
                            )
                        } ?: state.copy(
                            primary = state.primary.copy(a = baseStyle.primary.a),
                            secondary = state.secondary.copy(a = baseStyle.secondary.a),
                            outlineColor = state.outlineColor.copy(a = baseStyle.outlineColor.a),
                            back = state.back.copy(a = baseStyle.back.a),
                        )
                        "1a" -> state.copy(primary = state.primary.copy(a = alphaOf(a) ?: baseStyle.primary.a))
                        "2a" -> state.copy(secondary = state.secondary.copy(a = alphaOf(a) ?: baseStyle.secondary.a))
                        "3a" -> state.copy(outlineColor = state.outlineColor.copy(a = alphaOf(a) ?: baseStyle.outlineColor.a))
                        "4a" -> state.copy(back = state.back.copy(a = alphaOf(a) ?: baseStyle.back.a))
                        "r" -> {
                            val name = a.trim()
                            RunState.from(if (name.isEmpty()) baseStyle else styleLookup(name) ?: baseStyle)
                        }
                        "p" -> state.copy(drawing = a.trim().toIntOrNull() ?: 0)
                        else -> {
                            when (tag.name) {
                                "an" -> if (!alignmentSet) a.trim().toIntOrNull()?.takeIf { it in 1..9 }?.let { alignment = it; alignmentSet = true }
                                "a" -> if (!alignmentSet) a.trim().toIntOrNull()?.let { v ->
                                    // устаревшее SSA-выравнивание
                                    val m = when (v) { 1, 2, 3 -> v; 5, 6, 7 -> v + 2; 9, 10, 11 -> v - 5; else -> null }
                                    m?.let { alignment = it; alignmentSet = true }
                                }
                                "pos" -> if (pos == null && move == null && args.size >= 2) {
                                    val x = d(args[0]); val y = d(args[1])
                                    if (x != null && y != null) pos = x to y
                                }
                                "move" -> if (pos == null && move == null && args.size >= 4) {
                                    val v = args.map { d(it) }
                                    if (v.take(4).all { it != null }) move = Move(
                                        v[0]!!, v[1]!!, v[2]!!, v[3]!!,
                                        v.getOrNull(4)?.toInt() ?: 0, v.getOrNull(5)?.toInt() ?: 0,
                                    )
                                }
                                "fad" -> if (fade == null && args.size >= 2) {
                                    val t1 = d(args[0]); val t2 = d(args[1])
                                    if (t1 != null && t2 != null) fade = t1.toInt() to t2.toInt()
                                }
                                "fr", "frz" -> d(a)?.let { rotation = it }
                                "org" -> if (args.size >= 2) {
                                    val x = d(args[0]); val y = d(args[1])
                                    if (x != null && y != null) origin = x to y
                                }
                            }
                            state
                        }
                    }
                }
                i = close + 1
                continue
            }
            if (c == '\\' && i + 1 < text.length) {
                when (text[i + 1]) {
                    'N' -> { flush(); pieces.add(HardBreak); i += 2; continue }
                    'n' -> { flush(); pieces.add(SoftBreak); i += 2; continue }
                    'h' -> { buf.append('\u00A0'); i += 2; continue }
                }
            }
            buf.append(c); i++
        }
        flush()
        return ParsedLine(pieces, alignment, pos, move, fade, rotation, origin)
    }
}
