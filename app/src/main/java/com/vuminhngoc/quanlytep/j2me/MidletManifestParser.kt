package com.vuminhngoc.quanlytep.j2me

import android.util.Log
import java.io.File
import java.util.Locale
import java.util.jar.JarFile

data class MidletEntrySpec(
    val name: String,
    val iconPath: String?,
    val mainClassName: String
)

data class ParsedMidletManifest(
    val name: String,
    val iconPath: String?,
    val mainClassName: String,
    val version: String?,
    val vendor: String?,
    val configuration: String?,
    val profile: String?,
    val midlets: List<MidletEntrySpec>,
    val properties: Map<String, String>
) {
    fun toLegacyManifestInfo(): MidletManifestInfo = MidletManifestInfo(
        name = name,
        iconPath = iconPath,
        mainClassName = mainClassName
    )
}

object MidletManifestParser {

    private const val TAG = "MidletManifestParser"

    fun parse(jarFile: File, jadFile: File? = findSiblingJad(jarFile)): ParsedMidletManifest? {
        if (!jarFile.exists() || !jarFile.isFile || jarFile.length() <= 0L) return null

        val mergedProps = linkedMapOf<String, String>()

        // 1. Đọc thuộc tính từ META-INF/MANIFEST.MF bên trong JAR
        runCatching {
            JarFile(jarFile).use { jar ->
                val mainAttrs = jar.manifest?.mainAttributes
                if (mainAttrs != null) {
                    for ((keyObj, valObj) in mainAttrs.entries) {
                        val k = keyObj?.toString()?.trim().orEmpty()
                        val v = valObj?.toString()?.trim().orEmpty()
                        if (k.isNotEmpty()) {
                            mergedProps[k] = v
                        }
                    }
                }
                // Fallback nếu jar.manifest null nhưng META-INF/MANIFEST.MF tồn tại dưới dạng entry thô
                if (mergedProps.isEmpty()) {
                    val entry = jar.getJarEntry("META-INF/MANIFEST.MF")
                    if (entry != null) {
                        jar.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { reader ->
                            parseKeyValueLines(reader.readLines(), mergedProps)
                        }
                    }
                }
            }
        }.onFailure { t ->
            Log.w(TAG, "Failed reading MANIFEST.MF from ${jarFile.name}", t)
        }

        // 2. Đọc thêm thuộc tính từ tệp .jad (nếu có)
        if (jadFile != null && jadFile.exists() && jadFile.isFile && jadFile.length() > 0L) {
            runCatching {
                val jadProps = linkedMapOf<String, String>()
                val lines = jadFile.readLines(Charsets.UTF_8)
                parseKeyValueLines(lines, jadProps)
                jadProps.forEach { (k, v) ->
                    if (!mergedProps.containsKey(k) || mergedProps[k].isNullOrBlank()) {
                        mergedProps[k] = v
                    }
                }
            }.onFailure { t ->
                Log.w(TAG, "Failed reading JAD file ${jadFile.name}", t)
            }
        }

        if (mergedProps.isEmpty()) return null

        val midlets = extractMidlets(mergedProps, jarFile.nameWithoutExtension)
        val primary = midlets.firstOrNull() ?: return null

        val appName = mergedProps.getIgnoreCase("MIDlet-Name")
            ?.takeIf { it.isNotBlank() }
            ?: primary.name.ifBlank { jarFile.nameWithoutExtension }

        return ParsedMidletManifest(
            name = appName,
            iconPath = primary.iconPath,
            mainClassName = primary.mainClassName,
            version = mergedProps.getIgnoreCase("MIDlet-Version")?.takeIf { it.isNotBlank() },
            vendor = mergedProps.getIgnoreCase("MIDlet-Vendor")?.takeIf { it.isNotBlank() },
            configuration = mergedProps.getIgnoreCase("MicroEdition-Configuration")?.takeIf { it.isNotBlank() },
            profile = mergedProps.getIgnoreCase("MicroEdition-Profile")?.takeIf { it.isNotBlank() },
            midlets = midlets,
            properties = mergedProps.toMap()
        )
    }

    fun findSiblingJad(jarFile: File): File? {
        val parent = jarFile.parentFile ?: return null
        val baseName = jarFile.nameWithoutExtension
        val candidates = listOf(
            File(parent, "$baseName.jad"),
            File(parent, "$baseName.JAD")
        )
        return candidates.firstOrNull { it.exists() && it.isFile }
    }

    private fun parseKeyValueLines(rawLines: List<String>, target: MutableMap<String, String>) {
        val unfolded = ArrayList<String>(rawLines.size)
        for (line in rawLines) {
            val cleanLine = line.trimEnd('\r')
            if (cleanLine.isEmpty()) continue
            if ((cleanLine.startsWith(" ") || cleanLine.startsWith("\t")) && unfolded.isNotEmpty()) {
                val lastIdx = unfolded.lastIndex
                unfolded[lastIdx] = unfolded[lastIdx] + cleanLine.substring(1)
            } else {
                unfolded.add(cleanLine)
            }
        }

        for (entry in unfolded) {
            val colonIdx = entry.indexOf(':')
            if (colonIdx <= 0) continue
            val key = entry.substring(0, colonIdx).trim()
            val value = entry.substring(colonIdx + 1).trim()
            if (key.isNotEmpty()) {
                target[key] = value
            }
        }
    }

    private fun extractMidlets(
        props: Map<String, String>,
        fallbackName: String
    ): List<MidletEntrySpec> {
        val midletEntries = props.entries
            .mapNotNull { (k, v) ->
                val match = Regex("""^MIDlet-(\d+)$""", RegexOption.IGNORE_CASE).matchEntire(k.trim())
                val index = match?.groupValues?.getOrNull(1)?.toIntOrNull()
                if (index != null && index >= 1) index to v else null
            }
            .sortedBy { it.first }

        val parsed = ArrayList<MidletEntrySpec>(midletEntries.size)
        for ((idx, rawSpec) in midletEntries) {
            val spec = parseMidletSpecLine(rawSpec, "$fallbackName #$idx")
            if (spec != null) {
                parsed.add(spec)
            }
        }
        return parsed
    }

    private fun parseMidletSpecLine(rawSpec: String, defaultName: String): MidletEntrySpec? {
        val parts = rawSpec.split(",").map { it.trim() }
        if (parts.size < 3) return null

        val classPart = parts.last()
        val iconPart = parts[parts.size - 2].takeIf { it.isNotBlank() }
        val namePart = parts.dropLast(2).joinToString(", ").trim()

        val normalizedClassName = classPart
            .removeSuffix(".class")
            .replace('/', '.')
            .trim()

        if (normalizedClassName.isBlank()) return null

        return MidletEntrySpec(
            name = namePart.ifBlank { defaultName },
            iconPath = iconPart,
            mainClassName = normalizedClassName
        )
    }

    private fun Map<String, String>.getIgnoreCase(targetKey: String): String? {
        this[targetKey]?.let { return it }
        val lowerTarget = targetKey.lowercase(Locale.ROOT)
        return entries.firstOrNull { it.key.lowercase(Locale.ROOT) == lowerTarget }?.value
    }
}
