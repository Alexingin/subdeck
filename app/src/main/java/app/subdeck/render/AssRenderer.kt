package app.subdeck.render

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import app.subdeck.core.AssColor
import app.subdeck.core.HardBreak
import app.subdeck.core.OverrideTags
import app.subdeck.core.RunState
import app.subdeck.core.SoftBreak
import app.subdeck.core.SubEvent
import app.subdeck.core.SubtitleDocument
import app.subdeck.core.TextPiece
import kotlin.math.max

/**
 * Упрощённый рендер ASS на android.graphics.Canvas.
 * Поддержано: стили, \b \i \u \s \fn \fs \fscx \fscy \fsp \bord \shad \c \1c-\4c \alpha \1a-\4a \r,
 * \an \a \pos \move \fad \frz \org \blur, \N \n \h, WrapStyle 0-3, BorderStyle 1/3, раскладка без наложений.
 * Не поддержано (пока): \t, \clip, \frx/\fry, рисование \p, караоке-подсветка.
 */
class AssRenderer(private val fonts: FontManager) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val ratioCache = HashMap<Typeface, Float>()

    private class Run(val text: String, val state: RunState, var width: Float, val ascent: Float, val descent: Float)
    private class Line(val runs: MutableList<Run> = mutableListOf()) {
        var width = 0f
        var ascent = 0f
        var descent = 0f
    }

    private data class Placed(val left: Float, val top: Float, val right: Float, val bottom: Float)

    fun render(canvas: Canvas, doc: SubtitleDocument, timeMs: Long, width: Float, height: Float) {
        if (width <= 0 || height <= 0) return
        val (resX, resY) = doc.playRes
        val sx = width / resX
        val sy = height / resY
        val active = doc.events.withIndex()
            .filter { (_, e) -> !e.isComment && timeMs >= e.start && timeMs < e.end && e.text.isNotEmpty() }
            .sortedWith(compareBy({ it.value.layer }, { it.index }))
            .map { it.value }
        val placed = HashMap<Int, MutableList<Placed>>()
        for (e in active) {
            try {
                renderEvent(canvas, doc, e, timeMs, sx, sy, width, height, resX, resY, placed)
            } catch (_: Exception) {
                // кривая строка не должна ронять весь кадр
            }
        }
    }

    private fun configure(state: RunState, sx: Float, sy: Float) {
        val tf = fonts.typeface(state.fontName, state.bold, state.italic)
        paint.typeface = tf
        val ratio = ratioCache.getOrPut(tf) {
            paint.textSize = 100f
            val fm = paint.fontMetrics
            val h = fm.descent - fm.ascent
            if (h > 0) 100f / h else 1f
        }
        val sYs = (state.scaleY / 100.0).toFloat().coerceAtLeast(0.01f)
        val sXs = (state.scaleX / 100.0).toFloat().coerceAtLeast(0.01f)
        val size = (state.fontSize.toFloat() * sy * ratio * sYs).coerceIn(0.5f, 2000f)
        paint.textSize = size
        paint.textScaleX = (sXs * sx) / (sYs * sy)
        paint.letterSpacing = if (size > 0) (state.spacing.toFloat() * sx) / size else 0f
        paint.isUnderlineText = state.underline
        paint.isStrikeThruText = state.strikeOut
        paint.maskFilter = null
    }

    private fun measure(text: String, state: RunState, sx: Float, sy: Float): Run {
        configure(state, sx, sy)
        val fm = paint.fontMetrics
        return Run(text, state, paint.measureText(text), fm.ascent, fm.descent)
    }

    private val tokenRe = Regex("""\S+\s*|\s+""")

    private fun renderEvent(
        canvas: Canvas, doc: SubtitleDocument, e: SubEvent, timeMs: Long,
        sx: Float, sy: Float, width: Float, height: Float, resX: Int, resY: Int,
        placed: HashMap<Int, MutableList<Placed>>,
    ) {
        val style = doc.style(e.style)
        val parsed = OverrideTags.parseLine(e.text, style) { name -> doc.styles.firstOrNull { it.name == name } }
        val mL = if (e.marginL != 0) e.marginL else style.marginL
        val mR = if (e.marginR != 0) e.marginR else style.marginR
        val mV = if (e.marginV != 0) e.marginV else style.marginV
        val wrapStyle = doc.wrapStyle
        val maxW = max(1f, (resX - mL - mR) * sx)

        // --- разбиение на абзацы по \N
        val paragraphs = mutableListOf<MutableList<Run>>(mutableListOf())
        for (p in parsed.pieces) {
            when (p) {
                is HardBreak -> paragraphs.add(mutableListOf())
                is SoftBreak -> if (wrapStyle == 2) paragraphs.add(mutableListOf())
                    else paragraphs.last().add(measure(" ", RunState.from(style), sx, sy))
                is TextPiece -> for (m in tokenRe.findAll(p.text)) paragraphs.last().add(measure(m.value, p.state, sx, sy))
            }
        }

        val baseRun = measure("", RunState.from(style), sx, sy)
        val lines = mutableListOf<Line>()
        for (tokens in paragraphs) {
            if (tokens.isEmpty()) {
                lines.add(Line().apply { ascent = baseRun.ascent; descent = baseRun.descent }); continue
            }
            var wrapped = wrap(tokens, maxW, wrapStyle)
            if (wrapStyle == 0 && wrapped.size > 1) {
                // «умный» перенос: выравниваем длины строк (верхняя шире)
                val n = wrapped.size
                var lo = tokens.sumOf { it.width.toDouble() }.toFloat() / n
                var hi = maxW
                repeat(14) {
                    val mid = (lo + hi) / 2
                    if (wrap(tokens, mid, wrapStyle).size <= n) hi = mid else lo = mid
                }
                wrapped = wrap(tokens, hi, wrapStyle)
            }
            lines.addAll(wrapped)
        }
        lines.removeAll { it.runs.isEmpty() && it.ascent == 0f && it.descent == 0f }
        if (lines.isEmpty()) return

        // метрики строк
        for (l in lines) {
            if (l.runs.isNotEmpty()) {
                // убираем пробелы в конце строки из ширины
                val last = l.runs.last()
                val trimmed = last.text.trimEnd()
                if (trimmed.length != last.text.length) {
                    configure(last.state, sx, sy)
                    last.width = paint.measureText(trimmed)
                }
                l.width = l.runs.sumOf { it.width.toDouble() }.toFloat()
                l.ascent = l.runs.minOf { it.ascent }
                l.descent = l.runs.maxOf { it.descent }
            }
        }
        val blockW = lines.maxOf { it.width }
        val blockH = lines.sumOf { (it.descent - it.ascent).toDouble() }.toFloat()

        val an = parsed.alignment
        val h = (an - 1) % 3          // 0 лево, 1 центр, 2 право
        val v = (an - 1) / 3          // 0 низ, 1 середина, 2 верх

        val pos: Pair<Double, Double>? = parsed.pos ?: parsed.move?.let { m ->
            val t = (timeMs - e.start).toDouble()
            var t1 = m.t1.toDouble(); var t2 = m.t2.toDouble()
            if (t1 == 0.0 && t2 == 0.0) { t1 = 0.0; t2 = e.duration.toDouble() }
            val k = if (t2 <= t1) 1.0 else ((t - t1) / (t2 - t1)).coerceIn(0.0, 1.0)
            (m.x1 + (m.x2 - m.x1) * k) to (m.y1 + (m.y2 - m.y1) * k)
        }

        var left: Float
        var top: Float
        val anchorX: Float
        val anchorY: Float
        if (pos != null) {
            anchorX = (pos.first * sx).toFloat()
            anchorY = (pos.second * sy).toFloat()
            left = anchorX - when (h) { 0 -> 0f; 1 -> blockW / 2; else -> blockW }
            top = anchorY - when (v) { 0 -> blockH; 1 -> blockH / 2; else -> 0f }
        } else {
            left = when (h) {
                0 -> mL * sx
                1 -> (mL + (resX - mL - mR) / 2f) * sx - blockW / 2
                else -> (resX - mR) * sx - blockW
            }
            top = when (v) {
                0 -> (resY - mV) * sy - blockH
                1 -> (height - blockH) / 2
                else -> mV * sy
            }
            // раскладка без наложений
            val group = placed.getOrPut(v) { mutableListOf() }
            var guard = 0
            while (guard++ < 50) {
                val hit = group.firstOrNull { it.left < left + blockW && it.right > left && it.top < top + blockH && it.bottom > top }
                    ?: break
                top = if (v == 0) hit.top - blockH else hit.bottom
            }
            group.add(Placed(left, top, left + blockW, top + blockH))
            anchorX = left + when (h) { 0 -> 0f; 1 -> blockW / 2; else -> blockW }
            anchorY = top + when (v) { 0 -> blockH; 1 -> blockH / 2; else -> 0f }
        }

        // прозрачность от \fad
        val fadeK = parsed.fade?.let { (fin, fout) ->
            val t = timeMs - e.start
            val d = e.duration
            when {
                fin > 0 && t < fin -> t.toFloat() / fin
                fout > 0 && t > d - fout -> ((d - t).toFloat() / fout)
                else -> 1f
            }.coerceIn(0f, 1f)
        } ?: 1f

        val borderScale = if (doc.scaledBorderAndShadow) sy else 1f

        canvas.save()
        if (parsed.rotation != 0.0) {
            val ox = parsed.origin?.let { (it.first * sx).toFloat() } ?: anchorX
            val oy = parsed.origin?.let { (it.second * sy).toFloat() } ?: anchorY
            canvas.rotate(-parsed.rotation.toFloat(), ox, oy)
        }

        // Проходы: плашка/тень -> контур -> заливка (по всему событию, чтобы контур не перекрывал соседние буквы)
        for (pass in 0..2) {
            var y = top
            for (l in lines) {
                var x = left + when (h) { 0 -> 0f; 1 -> (blockW - l.width) / 2; else -> blockW - l.width }
                val baseline = y - l.ascent
                if (style.borderStyle == 3 && l.runs.isNotEmpty()) {
                    val st = l.runs.first().state
                    val pad = (st.borderX * borderScale).toFloat()
                    val rect = RectF(x - pad, y - pad, x + l.width + pad, y + (l.descent - l.ascent) + pad)
                    paint.style = Paint.Style.FILL
                    paint.maskFilter = null
                    if (pass == 0) {
                        val sh = (st.shadowX * borderScale).toFloat()
                        if (sh > 0) {
                            paint.color = applyAlpha(st.back, fadeK)
                            canvas.drawRect(RectF(rect.left + sh, rect.top + sh, rect.right + sh, rect.bottom + sh), paint)
                        }
                        paint.color = applyAlpha(st.outlineColor, fadeK)
                        canvas.drawRect(rect, paint)
                    }
                }
                for (r in l.runs) {
                    configure(r.state, sx, sy)
                    val st = r.state
                    val bord = ((st.borderX + st.borderY) / 2 * borderScale).toFloat()
                    val blur = (st.blur * borderScale).toFloat()
                    when (pass) {
                        0 -> if (style.borderStyle != 3) {
                            val shX = (st.shadowX * borderScale).toFloat()
                            val shY = (st.shadowY * borderScale).toFloat()
                            if ((shX != 0f || shY != 0f) && st.back.a < 255) {
                                if (blur > 0) paint.maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
                                paint.color = applyAlpha(st.back, fadeK)
                                if (bord > 0) {
                                    paint.style = Paint.Style.STROKE
                                    paint.strokeWidth = bord * 2
                                    paint.strokeJoin = Paint.Join.ROUND
                                    canvas.drawText(r.text, x + shX, baseline + shY, paint)
                                }
                                paint.style = Paint.Style.FILL
                                canvas.drawText(r.text, x + shX, baseline + shY, paint)
                            }
                        }
                        1 -> if (style.borderStyle != 3 && bord > 0 && st.outlineColor.a < 255) {
                            if (blur > 0) paint.maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
                            paint.color = applyAlpha(st.outlineColor, fadeK)
                            paint.style = Paint.Style.STROKE
                            paint.strokeWidth = bord * 2
                            paint.strokeJoin = Paint.Join.ROUND
                            paint.strokeMiter = 4f
                            canvas.drawText(r.text, x, baseline, paint)
                        }
                        2 -> if (st.primary.a < 255) {
                            if (blur > 0 && bord == 0f) paint.maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
                            paint.color = applyAlpha(st.primary, fadeK)
                            paint.style = Paint.Style.FILL
                            canvas.drawText(r.text, x, baseline, paint)
                        }
                    }
                    paint.maskFilter = null
                    x += r.width
                }
                y += l.descent - l.ascent
            }
        }
        canvas.restore()
    }

    private fun wrap(tokens: List<Run>, maxW: Float, wrapStyle: Int): List<Line> {
        val lines = mutableListOf(Line())
        var w = 0f
        for (t in tokens) {
            val cur = lines.last()
            val tw = t.width
            val trimmedW = if (t.text.isNotBlank() && t.text.last().isWhitespace()) tw * t.text.trimEnd().length / t.text.length else tw
            if (wrapStyle != 2 && cur.runs.isNotEmpty() && w + trimmedW > maxW && t.text.isNotBlank()) {
                lines.add(Line(mutableListOf(t)))
                w = tw
            } else {
                if (cur.runs.isEmpty() && t.text.isBlank() && lines.size > 1) continue
                cur.runs.add(t)
                w += tw
            }
        }
        return lines
    }

    private fun applyAlpha(c: AssColor, k: Float): Int {
        val a = ((255 - c.a) * k).toInt().coerceIn(0, 255)
        return (a shl 24) or (c.r shl 16) or (c.g shl 8) or c.b
    }
}
