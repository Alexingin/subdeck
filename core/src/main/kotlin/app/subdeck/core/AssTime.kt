package app.subdeck.core

import java.util.Locale
import kotlin.math.abs

object AssTime {
    /** мс -> "H:MM:SS.CC" (точность ASS — сантисекунды, округляем). */
    fun format(ms: Long): String {
        val neg = ms < 0
        val cs = (abs(ms) + 5) / 10
        val h = cs / 360000
        val m = (cs / 6000) % 60
        val s = (cs / 100) % 60
        val c = cs % 100
        val str = "%d:%02d:%02d.%02d".format(Locale.ROOT, h, m, s, c)
        return if (neg) "-$str" else str
    }

    /** мс -> "HH:MM:SS,mmm" для SRT. */
    fun formatSrt(ms: Long): String {
        val v = ms.coerceAtLeast(0)
        return "%02d:%02d:%02d,%03d".format(Locale.ROOT, v / 3600000, (v / 60000) % 60, (v / 1000) % 60, v % 1000)
    }

    /**
     * Терпимый разбор: "0:01:02.34", "01:02.5", "62.34", "00:01:02,340", "-0:00:01.00".
     * Возвращает null, если строка не похожа на время.
     */
    fun parse(raw: String): Long? {
        var s = raw.trim()
        if (s.isEmpty()) return null
        var sign = 1L
        if (s.startsWith("-")) { sign = -1; s = s.substring(1) } else if (s.startsWith("+")) s = s.substring(1)
        s = s.replace(',', '.')
        val parts = s.split(':')
        if (parts.size > 3 || parts.any { it.isEmpty() }) return null
        val secPart = parts.last()
        val dot = secPart.indexOf('.')
        val wholeSec = (if (dot >= 0) secPart.substring(0, dot) else secPart).ifEmpty { "0" }.toLongOrNull() ?: return null
        val fracMs = if (dot >= 0) {
            val f = secPart.substring(dot + 1)
            if (f.isEmpty()) 0L
            else if (!f.all { it.isDigit() }) return null
            else (f + "00").substring(0, 3).toLong()
        } else 0L
        var total = wholeSec * 1000 + fracMs
        val mins = if (parts.size >= 2) parts[parts.size - 2].toLongOrNull() ?: return null else 0
        val hours = if (parts.size == 3) parts[0].toLongOrNull() ?: return null else 0
        total += mins * 60_000 + hours * 3_600_000
        return sign * total
    }
}
