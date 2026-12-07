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
        return try {
            JarFile(jarFile).use { jar ->
                val attrs = jar.manifest?.mainAttributes ?: return null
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
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Chuyển đổi .jar -> .dex (chỉ chạy lần đầu hoặc khi .jar thay đổi, các lần sau dùng lại cache)
     */
    fun loadMidletInstance(
        jarFile: File,
        profileDir: File,
        parentClassLoader: ClassLoader
    ): Result<Any> {
        return try {
            if (!jarFile.exists() || !jarFile.isFile) {
                return Result.failure(
                    IllegalArgumentException("Không tìm thấy tệp JAR: ${jarFile.absolutePath}")
                )
            }

            val manifest = parseManifest(jarFile)
                ?: return Result.failure(
                    IllegalStateException("Không tìm thấy thuộc tính MIDlet-1 hợp lệ trong MANIFEST.MF")
                )

            val dexOutDir = File(profileDir, "dex_cache").apply {
                runCatching { if (!exists()) mkdirs() }
            }
            val optDir = File(dexOutDir, "opt").apply {
                runCatching { if (!exists()) mkdirs() }
            }

            val fingerprint = "${jarFile.length()}_${jarFile.lastModified()}"
            val dexZipFile = File(dexOutDir, "converted_midlet.jar")
            val stampFile = File(dexOutDir, "converted_midlet.stamp")

            val lockKey = dexZipFile.absolutePath
            val lock = conversionLocks.computeIfAbsent(lockKey) { Any() }

            synchronized(lock) {
                val isCacheValid = runCatching {
                    dexZipFile.exists() &&
                        dexZipFile.length() > 0L &&
                        stampFile.exists() &&
                        stampFile.readText(Charsets.UTF_8).trim() == fingerprint
                }.getOrDefault(false)

                if (!isCacheValid) {
                    runCatching {
                        dexZipFile.setWritable(true)
                        if (dexZipFile.exists()) {
                            dexZipFile.delete()
                        }
                    }
                    convertJarToDexArchive(jarFile, dexZipFile)
                    runCatching {
                        stampFile.writeText(fingerprint, Charsets.UTF_8)
                    }
                }

                // Android 14+ yêu cầu tệp dex phải ở chế độ chỉ đọc (read-only)
                runCatching { dexZipFile.setReadOnly() }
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
            val instance = ctor.newInstance()
                ?: return Result.failure(
                    IllegalStateException("Không khởi tạo được đối tượng MIDlet (${manifest.mainClassName})")
                )
            Result.success(instance)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun convertJarToDexArchive(inputJar: File, outputDexJar: File) {
        val parentDir = outputDexJar.parentFile
            ?: throw IllegalStateException("Thư mục đầu ra DEX không hợp lệ")
        val tempOutput = File(parentDir, "${outputDexJar.name}.${System.nanoTime()}.tmp")
        if (tempOutput.exists()) {
            runCatching { tempOutput.delete() }
        }

        try {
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
                runCatching {
                    outputDexJar.setWritable(true)
                    outputDexJar.delete()
                }
            }
            if (!tempOutput.renameTo(outputDexJar)) {
                tempOutput.copyTo(outputDexJar, overwrite = true)
                tempOutput.delete()
            }
        } catch (t: Throwable) {
            if (tempOutput.exists()) {
                runCatching { tempOutput.delete() }
            }
            throw t
        }
    }
}
