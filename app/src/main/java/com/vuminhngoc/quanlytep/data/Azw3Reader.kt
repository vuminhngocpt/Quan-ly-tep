package com.vuminhngoc.quanlytep.data

import java.io.File
import java.io.FileInputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

object Azw3Reader {

    fun isAzw3File(name: String): Boolean =
        name.lowercase().endsWith(".azw3") || name.lowercase().endsWith(".azw")

    fun extractReadableText(file: File, maxChars: Int = 250_000): String {
        if (!file.exists() || !file.isFile) {
            return "Không tìm thấy tệp AZW3 trên bộ nhớ."
        }

        val bytes = FileInputStream(file).use { input ->
            val cap = minOf(file.length(), 16L * 1024L * 1024L).toInt().coerceAtLeast(1)
            val buf = ByteArray(cap)
            var total = 0
            while (total < buf.size) {
                val n = input.read(buf, total, buf.size - total)
                if (n <= 0) break
                total += n
            }
            buf.copyOf(total)
        }

        if (bytes.isEmpty()) {
            return "Tệp AZW3 trống."
        }

        // Kiểm tra dấu hiệu tệp có mã hóa DRM của Amazon
        val headerSample = String(bytes.copyOfRange(0, minOf(bytes.size, 256)), StandardCharsets.ISO_8859_1)
        if (headerSample.contains("TPZ") || headerSample.contains("DRM")) {
            val plainFallback = extractCleanHtmlOrText(bytes, maxChars)
            if (plainFallback.length < 120) {
                return "Tệp AZW3 có thể được bảo vệ DRM hoặc nén đặc biệt nên không trích xuất trực tiếp được toàn văn."
            }
            return plainFallback
        }

        return extractCleanHtmlOrText(bytes, maxChars)
    }

    private fun extractCleanHtmlOrText(bytes: ByteArray, maxChars: Int): String {
        val utf8 = String(bytes, StandardCharsets.UTF_8)
        val htmlBlocks = extractHtmlChunks(utf8)
        val rawSource = if (htmlBlocks.isNotEmpty()) htmlBlocks else extractPrintableRuns(bytes, StandardCharsets.UTF_8)

        val cleaned = rawSource
            .replace(Regex("""(?is)<style.*?>.*?</style>"""), " ")
            .replace(Regex("""(?is)<script.*?>.*?</script>"""), " ")
            .replace(Regex("""(?i)<br\s*/?>"""), "\n")
            .replace(Regex("""(?i)</(p|div|h1|h2|h3|h4|h5|h6|li|tr|blockquote)>"""), "\n")
            .replace(Regex("""<[^>]+>"""), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace(Regex("""[ \t\x0B\f\r]+"""), " ")
            .replace(Regex(""" *\n *"""), "\n")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()

        if (cleaned.isEmpty()) {
            return "Không thể trích xuất văn bản đọc được từ tệp AZW3 này."
        }

        return if (cleaned.length > maxChars) {
            cleaned.take(maxChars) + "\n\n... (Đã hiển thị ${maxChars} ký tự đầu tiên)"
        } else {
            cleaned
        }
    }

    private fun extractHtmlChunks(text: String): String {
        val sb = StringBuilder()
        val regex = Regex("""(?is)<(?:html|body|p|div|h[1-6])[^>]*>.*?</(?:html|body|p|div|h[1-6])>""")
        for (match in regex.findAll(text)) {
            if (sb.length >= 300_000) break
            sb.append(match.value).append("\n")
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
                if (start != -1 && i - start >= 24) {
                    sb.append(String(bytes, start, i - start, charset)).append('\n')
                    if (sb.length >= 300_000) break
                }
                start = -1
            }
        }
        if (start != -1 && bytes.size - start >= 24 && sb.length < 300_000) {
            sb.append(String(bytes, start, bytes.size - start, charset))
        }
        return sb.toString()
    }
}
