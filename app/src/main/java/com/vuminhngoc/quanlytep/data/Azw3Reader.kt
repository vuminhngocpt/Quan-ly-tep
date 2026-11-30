package com.vuminhngoc.quanlytep.data

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

object Azw3Reader {

    fun isAzw3File(name: String): Boolean {
        val lower = name.lowercase()
        return lower.endsWith(".azw3") || lower.endsWith(".azw") || lower.endsWith(".mobi")
    }

    fun extractReadableText(file: File, maxChars: Int = 250_000): String {
        if (!file.exists() || !file.isFile) {
            return "Không tìm thấy tệp AZW3 trên bộ nhớ."
        }

        val bytes = runCatching {
            FileInputStream(file).use { input ->
                val cap = minOf(file.length(), 24L * 1024L * 1024L).toInt().coerceAtLeast(1)
                val buf = ByteArray(cap)
                var total = 0
                while (total < buf.size) {
                    val n = input.read(buf, total, buf.size - total)
                    if (n <= 0) break
                    total += n
                }
                buf.copyOf(total)
            }
        }.getOrElse {
            return "Không thể đọc tệp AZW3: ${it.message ?: it.javaClass.simpleName}"
        }

        if (bytes.isEmpty()) {
            return "Tệp AZW3 trống."
        }

        // 1. Thử đọc cấu trúc PalmDB / MOBI / AZW3 chuẩn
        val pdbText = extractFromPalmDb(bytes, maxChars)
        if (!pdbText.isNullOrBlank()) {
            return pdbText
        }

        // 2. Fallback nếu không phải PalmDB chuẩn
        val fallback = extractCleanHtmlOrText(bytes, StandardCharsets.UTF_8, maxChars)
        if (fallback.isNotBlank()) {
            return fallback
        }

        return "Tệp AZW3 có thể được bảo vệ DRM hoặc dùng thuật toán nén đặc biệt nên không thể đọc văn bản thuần."
    }

    private fun extractFromPalmDb(bytes: ByteArray, maxChars: Int): String? {
        // PalmDB header tối thiểu 78 bytes, mỗi record entry 8 bytes
        if (bytes.size < 86) return null

        val typeStr = ascii(bytes, 60, 4)
        val creatorStr = ascii(bytes, 64, 4)
        val numRecords = readUInt16BE(bytes, 76)
        if (numRecords <= 0 || numRecords > 50_000) return null

        val tableEnd = 78 + numRecords * 8
        if (bytes.size < tableEnd) return null

        val offsets = IntArray(numRecords)
        for (i in 0 until numRecords) {
            offsets[i] = readUInt32BE(bytes, 78 + i * 8)
        }

        fun recordSlice(index: Int): ByteArray? {
            if (index !in 0 until numRecords) return null
            val start = offsets[index]
            val end = if (index + 1 < numRecords) offsets[index + 1] else bytes.size
            if (start < 0 || end <= start || end > bytes.size) return null
            return bytes.copyOfRange(start, end)
        }

        val rec0 = recordSlice(0) ?: return null
        if (rec0.size < 16) return null

        val compression = readUInt16BE(rec0, 0) // 1 = none, 2 = PalmDOC, 17480 = HUFF/CDIC
        val textRecordCount = readUInt16BE(rec0, 8).coerceAtLeast(0)
        val encryptionType = if (rec0.size >= 14) readUInt16BE(rec0, 12) else 0

        // Kiểm tra MOBI header nếu có
        var charset: Charset = StandardCharsets.UTF_8
        val mobiIndex = findAscii(rec0, "MOBI", 16, minOf(rec0.size, 260))
        if (mobiIndex >= 0 && mobiIndex + 28 <= rec0.size) {
            val encodingCode = readUInt32BE(rec0, mobiIndex + 12)
            charset = when (encodingCode) {
                1252L -> runCatching { Charset.forName("windows-1252") }.getOrDefault(StandardCharsets.ISO_8859_1)
                65001L -> StandardCharsets.UTF_8
                else -> StandardCharsets.UTF_8
            }
        }

        val looksLikePalmBook = typeStr == "BOOK" || creatorStr == "MOBI" || mobiIndex >= 0
        if (!looksLikePalmBook) return null

        if (encryptionType != 0) {
            return "Tệp AZW3 được mã hóa DRM (loại $encryptionType) nên không thể hiển thị nội dung."
        }

        if (compression == 17480) {
            return "Tệp AZW3 sử dụng nén HUFF/CDIC nên trình đọc hiện tại chưa giải nén trực tiếp được."
        }

        val maxTextRec = if (textRecordCount > 0) {
            minOf(numRecords - 1, textRecordCount)
        } else {
            minOf(numRecords - 1, 256)
        }

        val assembled = StringBuilder()
        for (i in 1..maxTextRec) {
            if (assembled.length >= maxChars * 2) break
            val recBytes = recordSlice(i) ?: continue
            val decoded = when (compression) {
                1 -> String(recBytes, charset)
                2 -> String(decompressPalmDoc(recBytes), charset)
                else -> continue
            }
            val cleanedRec = cleanHtmlAndNoise(decoded)
            if (cleanedRec.isNotBlank() && !isMostlyGarbage(cleanedRec)) {
                assembled.append(cleanedRec).append("\n\n")
            }
        }

        val finalText = normalizeWhitespace(assembled.toString())
        if (finalText.length < 20) return null

        return if (finalText.length > maxChars) {
            finalText.take(maxChars) + "\n\n... (Đã hiển thị $maxChars ký tự đầu tiên)"
        } else {
            finalText
        }
    }

    private fun decompressPalmDoc(input: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(input.size * 2)
        var i = 0
        val n = input.size
        while (i < n) {
            val c = input[i].toInt() and 0xFF
            i++
            when {
                c == 0 -> out.write(0)
                c in 1..8 -> {
                    val literalCount = c
                    val end = minOf(n, i + literalCount)
                    while (i < end) {
                        out.write(input[i].toInt() and 0xFF)
                        i++
                    }
                }
                c in 0x09..0x7F -> out.write(c)
                c in 0x80..0xBF -> {
                    if (i >= n) break
                    val c2 = input[i].toInt() and 0xFF
                    i++
                    val pair = (c shl 8) or c2
                    val distance = (pair ushr 3) and 0x07FF
                    val length = (pair and 0x07) + 3
                    val curSize = out.size()
                    if (distance in 1..curSize) {
                        val history = out.toByteArray()
                        for (k in 0 until length) {
                            val srcIdx = curSize - distance + (k % distance)
                            if (srcIdx in history.indices) {
                                out.write(history[srcIdx].toInt() and 0xFF)
                            }
                        }
                    }
                }
                else -> {
                    // 0xC0..0xFF -> space + (c ^ 0x80)
                    out.write(' '.code)
                    out.write(c xor 0x80)
                }
            }
        }
        return out.toByteArray()
    }

    private fun extractCleanHtmlOrText(bytes: ByteArray, charset: Charset, maxChars: Int): String {
        val rawText = String(bytes, charset)
        val htmlBlocks = extractHtmlChunks(rawText)
        val sourceText = if (htmlBlocks.isNotBlank()) htmlBlocks else extractPrintableRuns(bytes, charset)
        val cleaned = normalizeWhitespace(cleanHtmlAndNoise(sourceText))

        if (cleaned.isBlank() || isMostlyGarbage(cleaned)) {
            return ""
        }

        return if (cleaned.length > maxChars) {
            cleaned.take(maxChars) + "\n\n... (Đã hiển thị $maxChars ký tự đầu tiên)"
        } else {
            cleaned
        }
    }

    private fun cleanHtmlAndNoise(raw: String): String {
        return raw
            .replace("\uFFFD", "")
            .replace(Regex("""(?is)<style[^>]*>.*?</style>"""), " ")
            .replace(Regex("""(?is)<script[^>]*>.*?</script>"""), " ")
            .replace(Regex("""(?is)<head[^>]*>.*?</head>"""), " ")
            .replace(Regex("""(?i)<br\s*/?>"""), "\n")
            .replace(Regex("""(?i)</(p|div|h1|h2|h3|h4|h5|h6|li|tr|blockquote|section|article|header|footer)>"""), "\n")
            .replace(Regex("""<[^>]+>"""), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace(Regex("""&#(\d+);""")) { m ->
                val code = m.groupValues[1].toIntOrNull()
                if (code != null && code in 32..0x10FFFF) String(Character.toChars(code)) else " "
            }
            .replace(Regex("""&#x([0-9a-fA-F]+);""")) { m ->
                val code = m.groupValues[1].toIntOrNull(16)
                if (code != null && code in 32..0x10FFFF) String(Character.toChars(code)) else " "
            }
    }

    private fun normalizeWhitespace(text: String): String {
        return text
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace(Regex("""[ \t\x0B\f]+"""), " ")
            .replace(Regex(""" *\n *"""), "\n")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }

    private fun isMostlyGarbage(text: String): Boolean {
        if (text.isEmpty()) return true
        var validChars = 0
        var weirdChars = 0
        for (ch in text) {
            when {
                ch == '\uFFFD' || ch.code < 0x20 && ch != '\n' && ch != '\t' -> weirdChars++
                ch.isLetterOrDigit() || ch.isWhitespace() || ch in ".,!?;:'\"()-–—…/\\@#$%^&*+=[]{}<>|~`" -> validChars++
                else -> weirdChars++
            }
        }
        val total = validChars + weirdChars
        if (total == 0) return true
        return (weirdChars.toFloat() / total.toFloat()) > 0.25f
    }

    private fun extractHtmlChunks(text: String): String {
        val sb = StringBuilder()
        val regex = Regex("""(?is)<(?:p|div|h[1-6]|article|section|blockquote)[^>]*>.*?</(?:p|div|h[1-6]|article|section|blockquote)>""")
        for (match in regex.findAll(text)) {
            if (sb.length >= 350_000) break
            val candidate = cleanHtmlAndNoise(match.value)
            if (candidate.length >= 16 && !isMostlyGarbage(candidate)) {
                sb.append(match.value).append("\n")
            }
        }
        return sb.toString()
    }

    private fun extractPrintableRuns(bytes: ByteArray, charset: Charset): String {
        val sb = StringBuilder()
        var start = -1
        for (i in bytes.indices) {
            val b = bytes[i].toInt() and 0xFF
            val isTextByte = b == 0x09 || b == 0x0A || b == 0x0D || b in 0x20..0x7E || b >= 0x80
            if (isTextByte) {
                if (start == -1) start = i
            } else {
                if (start != -1 && i - start >= 32) {
                    val run = String(bytes, start, i - start, charset)
                    if (!isMostlyGarbage(cleanHtmlAndNoise(run))) {
                        sb.append(run).append('\n')
                        if (sb.length >= 350_000) break
                    }
                }
                start = -1
            }
        }
        if (start != -1 && bytes.size - start >= 32 && sb.length < 350_000) {
            val run = String(bytes, start, bytes.size - start, charset)
            if (!isMostlyGarbage(cleanHtmlAndNoise(run))) {
                sb.append(run)
            }
        }
        return sb.toString()
    }

    private fun ascii(bytes: ByteArray, offset: Int, len: Int): String {
        if (offset < 0 || offset + len > bytes.size) return ""
        return String(bytes, offset, len, StandardCharsets.US_ASCII)
    }

    private fun readUInt16BE(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)
    }

    private fun readUInt32BE(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)
    }

    private fun findAscii(haystack: ByteArray, needle: String, from: Int, toExclusive: Int): Int {
        val target = needle.toByteArray(StandardCharsets.US_ASCII)
        if (target.isEmpty()) return -1
        val end = minOf(toExclusive, haystack.size) - target.size
        for (i in maxOf(0, from)..end) {
            var matched = true
            for (j in target.indices) {
                if (haystack[i + j] != target[j]) {
                    matched = false
                    break
                }
            }
            if (matched) return i
        }
        return -1
    }
}
