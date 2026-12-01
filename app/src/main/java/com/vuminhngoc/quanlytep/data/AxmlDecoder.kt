package com.vuminhngoc.quanlytep.data

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

object AxmlDecoder {
    private const val CHUNK_AXML_FILE = 0x00080003
    private const val CHUNK_STRING_POOL = 0x001C0001
    private const val CHUNK_RESOURCE_IDS = 0x00080180
    private const val CHUNK_START_NAMESPACE = 0x00100100
    private const val CHUNK_END_NAMESPACE = 0x00100101
    private const val CHUNK_START_TAG = 0x00100102
    private const val CHUNK_END_TAG = 0x00100103
    private const val CHUNK_TEXT = 0x00100104

    private const val TYPE_STRING = 0x03
    private const val TYPE_INT_DEC = 0x10
    private const val TYPE_INT_HEX = 0x11
    private const val TYPE_INT_BOOLEAN = 0x12

    fun isBinaryAxml(bytes: ByteArray): Boolean {
        if (bytes.size < 8) return false
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magic = buf.int
        return magic == CHUNK_AXML_FILE || magic == 0x00000003
    }

    fun decodeToXml(bytes: ByteArray): String? {
        if (!isBinaryAxml(bytes)) return null
        return runCatching {
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            if (buf.remaining() < 8) return null
            buf.int // magic
            buf.int // fileSize

            var strings: List<String> = emptyList()
            val nsPrefixes = mutableMapOf<String, String>()
            val out = StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
            val indent = StringBuilder()

            while (buf.remaining() >= 8) {
                val chunkStart = buf.position()
                val chunkType = buf.int
                val chunkSize = buf.int
                if (chunkSize < 8 || chunkStart + chunkSize > bytes.size) break

                when (chunkType) {
                    CHUNK_STRING_POOL -> {
                        strings = parseStringPool(bytes, chunkStart, chunkSize)
                    }
                    CHUNK_RESOURCE_IDS -> {
                        // Bỏ qua bảng resource IDs
                    }
                    CHUNK_START_NAMESPACE -> {
                        if (buf.remaining() >= 16) {
                            buf.int // lineNumber
                            buf.int // comment
                            val prefixIdx = buf.int
                            val uriIdx = buf.int
                            val prefix = strings.getOrElse(prefixIdx) { "" }
                            val uri = strings.getOrElse(uriIdx) { "" }
                            if (prefix.isNotEmpty() && uri.isNotEmpty()) {
                                nsPrefixes[uri] = prefix
                            }
                        }
                    }
                    CHUNK_END_NAMESPACE -> {
                        if (buf.remaining() >= 16) {
                            buf.skip(16)
                        }
                    }
                    CHUNK_START_TAG -> {
                        if (buf.remaining() < 28) break
                        buf.int // lineNumber
                        buf.int // comment
                        val nsIdx = buf.int
                        val nameIdx = buf.int
                        val attrStart = buf.short.toInt() and 0xFFFF
                        val attrSize = buf.short.toInt() and 0xFFFF
                        val attrCount = buf.short.toInt() and 0xFFFF
                        buf.short // idIndex
                        buf.short // classIndex
                        buf.short // styleIndex

                        val tagName = strings.getOrElse(nameIdx) { "tag_$nameIdx" }.ifBlank { "tag" }
                        out.append(indent).append('<').append(escapeXml(tagName))

                        if (indent.isEmpty() && nsPrefixes.isNotEmpty()) {
                            nsPrefixes.forEach { (uri, prefix) ->
                                out.append("\n  xmlns:").append(escapeXml(prefix))
                                    .append("=\"").append(escapeXmlAttr(uri)).append('"')
                            }
                        }

                        val attrsPos = chunkStart + 24 + attrStart
                        if (attrSize >= 20 && attrsPos + attrCount * attrSize <= chunkStart + chunkSize) {
                            for (i in 0 until attrCount) {
                                val base = attrsPos + i * attrSize
                                val aNsIdx = getIntLe(bytes, base)
                                val aNameIdx = getIntLe(bytes, base + 4)
                                val aRawValIdx = getIntLe(bytes, base + 8)
                                val aTypedSize = getShortLe(bytes, base + 12) and 0xFFFF
                                val aDataType = bytes.getOrElse(base + 15) { 0 }.toInt() and 0xFF
                                val aData = getIntLe(bytes, base + 16)

                                val attrName = strings.getOrElse(aNameIdx) { "" }
                                if (attrName.isBlank() && aTypedSize == 0) continue

                                val nsUri = strings.getOrElse(aNsIdx) { "" }
                                val prefix = nsPrefixes[nsUri]
                                val fullAttrName = if (!prefix.isNullOrBlank() && !attrName.contains(':')) {
                                    "$prefix:$attrName"
                                } else {
                                    attrName.ifBlank { "attr_$i" }
                                }

                                val valStr = when {
                                    aRawValIdx >= 0 && aRawValIdx < strings.size -> strings[aRawValIdx]
                                    aDataType == TYPE_STRING && aData in strings.indices -> strings[aData]
                                    aDataType == TYPE_INT_BOOLEAN -> if (aData != 0) "true" else "false"
                                    aDataType == TYPE_INT_HEX -> "0x${aData.toUInt().toString(16)}"
                                    aDataType == TYPE_INT_DEC -> aData.toString()
                                    else -> "0x${aData.toUInt().toString(16)}"
                                }

                                out.append("\n  ").append(escapeXml(fullAttrName))
                                    .append("=\"").append(escapeXmlAttr(valStr)).append('"')
                            }
                        }

                        out.append(">\n")
                        indent.append("  ")
                    }
                    CHUNK_END_TAG -> {
                        if (buf.remaining() >= 16) {
                            buf.int // lineNumber
                            buf.int // comment
                            buf.int // nsIdx
                            val nameIdx = buf.int
                            if (indent.length >= 2) {
                                indent.setLength(indent.length - 2)
                            }
                            val tagName = strings.getOrElse(nameIdx) { "tag_$nameIdx" }.ifBlank { "tag" }
                            out.append(indent).append("</").append(escapeXml(tagName)).append(">\n")
                        }
                    }
                    CHUNK_TEXT -> {
                        if (buf.remaining() >= 20) {
                            buf.int // lineNumber
                            buf.int // comment
                            val nameIdx = buf.int
                            buf.int // unknown0
                            buf.int // unknown1
                            val text = strings.getOrElse(nameIdx) { "" }.trim()
                            if (text.isNotEmpty()) {
                                out.append(indent).append(escapeXml(text)).append('\n')
                            }
                        }
                    }
                }

                buf.position(chunkStart + chunkSize)
            }

            out.toString().trimEnd()
        }.getOrNull()
    }

    private fun parseStringPool(bytes: ByteArray, chunkStart: Int, chunkSize: Int): List<String> {
        if (chunkSize < 28 || chunkStart + chunkSize > bytes.size) return emptyList()
        val stringCount = getIntLe(bytes, chunkStart + 8).coerceAtLeast(0)
        val flags = getIntLe(bytes, chunkStart + 16)
        val stringsStart = getIntLe(bytes, chunkStart + 20)
        val isUtf8 = (flags and (1 shl 8)) != 0

        val offsetsBase = chunkStart + 28
        val dataBase = chunkStart + stringsStart
        if (stringCount == 0 || offsetsBase + stringCount * 4 > chunkStart + chunkSize) {
            return emptyList()
        }

        val result = ArrayList<String>(stringCount)
        for (i in 0 until stringCount) {
            val offset = getIntLe(bytes, offsetsBase + i * 4)
            val pos = dataBase + offset
            if (pos < 0 || pos >= chunkStart + chunkSize) {
                result.add("")
                continue
            }
            if (isUtf8) {
                val (_, p1) = readUtf8Len(bytes, pos, chunkStart + chunkSize)
                val (byteLen, p2) = readUtf8Len(bytes, p1, chunkStart + chunkSize)
                val end = (p2 + byteLen).coerceAtMost(chunkStart + chunkSize)
                if (p2 <= end && byteLen >= 0) {
                    val s = String(bytes, p2, end - p2, StandardCharsets.UTF_8)
                    result.add(sanitizeText(s))
                } else {
                    result.add("")
                }
            } else {
                val (charLen, p1) = readUtf16Len(bytes, pos, chunkStart + chunkSize)
                val byteLen = charLen * 2
                val end = (p1 + byteLen).coerceAtMost(chunkStart + chunkSize - (chunkStart + chunkSize - p1) % 2)
                if (p1 <= end && byteLen >= 0) {
                    val s = String(bytes, p1, end - p1, StandardCharsets.UTF_16LE)
                    result.add(sanitizeText(s))
                } else {
                    result.add("")
                }
            }
        }
        return result
    }

    private fun readUtf8Len(bytes: ByteArray, pos: Int, limit: Int): Pair<Int, Int> {
        if (pos >= limit) return 0 to pos
        val first = bytes[pos].toInt() and 0xFF
        return if ((first and 0x80) != 0 && pos + 1 < limit) {
            val second = bytes[pos + 1].toInt() and 0xFF
            (((first and 0x7F) shl 8) or second) to (pos + 2)
        } else {
            first to (pos + 1)
        }
    }

    private fun readUtf16Len(bytes: ByteArray, pos: Int, limit: Int): Pair<Int, Int> {
        if (pos + 1 >= limit) return 0 to pos
        val first = getShortLe(bytes, pos) and 0xFFFF
        return if ((first and 0x8000) != 0 && pos + 3 < limit) {
            val second = getShortLe(bytes, pos + 2) and 0xFFFF
            (((first and 0x7FFF) shl 16) or second) to (pos + 4)
        } else {
            first to (pos + 2)
        }
    }

    private fun sanitizeText(raw: String): String =
        raw.replace("\u0000", "").replace("\uFFFD", "")

    private fun escapeXml(s: String): String =
        s.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")

    private fun escapeXmlAttr(s: String): String =
        escapeXml(s).replace("\"", "&quot;")

    private fun getShortLe(b: ByteArray, off: Int): Int =
        ((b[off + 1].toInt() and 0xFF) shl 8) or (b[off].toInt() and 0xFF)

    private fun getIntLe(b: ByteArray, off: Int): Int =
        ((b[off + 3].toInt() and 0xFF) shl 24) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            (b[off].toInt() and 0xFF)

    private fun ByteBuffer.skip(n: Int) {
        position((position() + n).coerceAtMost(limit()))
    }
}
