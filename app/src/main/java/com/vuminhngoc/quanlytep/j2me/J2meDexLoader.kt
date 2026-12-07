package com.vuminhngoc.quanlytep.j2me

import dalvik.system.DexClassLoader
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.jar.JarFile

data class MidletManifestInfo(
    val name: String,
    val iconPath: String?,
    val mainClassName: String
)

object J2meDexLoader {

    private val conversionLocks = ConcurrentHashMap<String, Any>()

    fun parseManifest(jarFile: File): MidletManifestInfo? {
        if (!jarFile.exists() || !jarFile.isFile) return null
        return runCatching {
            JarFile(jarFile).use { jar ->
                val attrs = jar.manifest?.mainAttributes ?: return null
                // Ví dụ: "Lich Van Nien, /icon.png, vn.lich.MainMIDlet"
                val midlet1 = attrs.getValue("MIDlet-1") ?: return null
                val parts = midlet1.split(",").map { it.trim() }
                if (parts.size < 3 || parts[2].isBlank()) return null

                val normalizedClassName = parts[2]
                    .removeSuffix(".class")
                    .replace('/', '.')
                    .trim()

                if (normalizedClassName.isBlank()) return null

                MidletManifestInfo(
                    name = parts[0].ifBlank { jarFile.nameWithoutExtension },
                    iconPath = parts[1].takeIf { it.isNotBlank() },
                    mainClassName = normalizedClassName
                )
            }
        }.getOrNull()
    }

    /**
     * Chuyển đổi .jar -> .dex (chỉ chạy lần đầu hoặc khi .jar thay đổi, các lần sau dùng lại cache)
     */
    fun loadMidletInstance(
        jarFile: File,
        profileDir: File,
        parentClassLoader: ClassLoader
    ): Result<Any> = runCatching {
        if (!jarFile.exists() || !jarFile.isFile) {
            throw IllegalArgumentException("Không tìm thấy tệp JAR: ${jarFile.absolutePath}")
        }

        val manifest = parseManifest(jarFile)
            ?: throw IllegalStateException("Không tìm thấy thuộc tính MIDlet-1 hợp lệ trong MANIFEST.MF")

        val dexOutDir = File(profileDir, "dex_cache").apply {
            if (!exists()) mkdirs()
        }
        val optDir = File(dexOutDir, "opt").apply {
            if (!exists()) mkdirs()
        }

        val fingerprint = "${jarFile.length()}_${jarFile.lastModified()}"
        val dexZipFile = File(dexOutDir, "converted_midlet.jar")
        val stampFile = File(dexOutDir, "converted_midlet.stamp")

        val lockKey = dexZipFile.absolutePath
        val lock = conversionLocks.computeIfAbsent(lockKey) { Any() }

        synchronized(lock) {
            val isCacheValid = dexZipFile.exists() &&
                dexZipFile.length() > 0L &&
                stampFile.exists() &&
                stampFile.readText().trim() == fingerprint

            if (!isCacheValid) {
                dexZipFile.setWritable(true)
                if (dexZipFile.exists()) {
                    dexZipFile.delete()
                }
                convertJarToDexArchive(jarFile, dexZipFile)
                stampFile.writeText(fingerprint)
            }

            // Android 14+ yêu cầu tệp dex phải ở chế độ chỉ đọc (read-only)
            dexZipFile.setReadOnly()
        }

        val loader = DexClassLoader(
            dexZipFile.absolutePath,
            optDir.absolutePath,
            null,
            parentClassLoader
        )

        val midletClass = loader.loadClass(manifest.mainClassName)
        val ctor = midletClass.getDeclaredConstructor().apply {
            isAccessible = true
        }
        ctor.newInstance()
    }

    private fun convertJarToDexArchive(inputJar: File, outputDexJar: File) {
        val tempOutput = File(outputDexJar.parentFile, "${outputDexJar.name}.tmp")
        if (tempOutput.exists()) {
            tempOutput.delete()
        }

        try {
            // Sử dụng com.android.dx.command.Main (nếu dùng dalvik-dx)
            val dxMainClass = Class.forName("com.android.dx.command.Main")
            val mainMethod = dxMainClass.getMethod("main", Array<String>::class.java)
            val args = arrayOf(
                "--dex",
                "--no-strict",
                "--output=${tempOutput.absolutePath}",
                inputJar.absolutePath
            )
            mainMethod.invoke(null, args as Any)

            if (!tempOutput.exists() || tempOutput.length() == 0L) {
                throw RuntimeException("Chuyển đổi DEX thất bại cho ${inputJar.name}")
            }

            if (outputDexJar.exists()) {
                outputDexJar.setWritable(true)
                outputDexJar.delete()
            }
            if (!tempOutput.renameTo(outputDexJar)) {
                tempOutput.copyTo(outputDexJar, overwrite = true)
                tempOutput.delete()
            }
        } catch (e: Exception) {
            if (tempOutput.exists()) {
                tempOutput.delete()
            }
            throw e
        }
    }
}