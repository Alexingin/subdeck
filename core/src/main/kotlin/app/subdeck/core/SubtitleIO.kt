package app.subdeck.core

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

enum class SubFormat(val ext: String, val mime: String) {
    ASS("ass", "text/x-ssa"),
    SRT("srt", "application/x-subrip");

    companion object {
        fun fromName(name: String?): SubFormat? = when (name?.substringAfterLast('.', "")?.lowercase()) {
            "ass", "ssa" -> ASS
            "srt" -> SRT
            else -> null
        }
    }
}

object SubtitleIO {
    /** Определяет кодировку: BOM -> UTF-8 (строгая проверка) -> windows-1251. */
    fun decode(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte())
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte())
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte())
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            String(bytes, Charset.forName("windows-1251"))
        }
    }

    fun parse(text: String, nameHint: String?): Pair<SubtitleDocument, SubFormat> {
        val byName = SubFormat.fromName(nameHint)
        val fmt = when {
            byName != null -> byName
            AssFormat.looksLikeAss(text) -> SubFormat.ASS
            else -> SubFormat.SRT
        }
        val doc = if (fmt == SubFormat.ASS) AssFormat.parse(text) else SrtFormat.parse(text)
        return doc to fmt
    }

    fun encode(doc: SubtitleDocument, fmt: SubFormat): ByteArray {
        val text = when (fmt) {
            SubFormat.ASS -> AssFormat.write(doc)
            SubFormat.SRT -> SrtFormat.write(doc)
        }
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        return bom + text.toByteArray(Charsets.UTF_8)
    }
}
