package com.vuminhngoc.quanlytep.j2me

import dalvik.system.DexClassLoader
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.security.MessageDigest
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
        if (!jarFile.exists() || !jarFile.isFile || jarFile.length() <= 0L) return null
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

    private fun sha256Short(input: String): String {
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(input.toByteArray(Charsets.UTF_8))
            digest.take(8).joinToString("") { "%02x".format(it) }
        }.getOrElse {
            Integer.toHexString(input.hashCode())
        }
    }

    private fun unwrapThrowable(t: Throwable): Throwable {
        var cur: Throwable = t
        while (cur is InvocationTargetException && cur.targetException != null) {
            cur = cur.targetException!!
        }
        return cur
    }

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
            if (jarFile.length() <= 0L) {
                return Result.failure(
                    IllegalArgumentException("Tệp JAR rỗng: ${jarFile.name}")
                )
            }

            val manifest = parseManifest(jarFile)
                ?: return Result.failure(
                    IllegalStateException("Không tìm thấy thuộc tính MIDlet-1 hợp lệ trong MANIFEST.MF")
                )

            val dexOutDir = File(profileDir, "dex_cache").apply {
                if (!exists() && !mkdirs() && !exists()) {
                    return Result.failure(
                        IllegalStateException("Không thể tạo thư mục bộ nhớ đệm DEX: $absolutePath")
                    )
                }
            }
            val optDir = File(dexOutDir, "opt").apply {
                if (!exists()) {
                    runCatching { mkdirs() }
                }
            }

            val jarKey = sha256Short(jarFile.absolutePath)
            val fingerprint = "${jarFile.length()}_${jarFile.lastModified()}"
            val dexZipFile = File(dexOutDir, "midlet_$jarKey.jar")
            val stampFile = File(dexOutDir, "midlet_$jarKey.stamp")

            val lock = conversionLocks.computeIfAbsent(dexZipFile.absolutePath) { Any() }

            synchronized(lock) {
                val isCacheValid = runCatching {
                    dexZipFile.exists() &&
                        dexZipFile.length() > 0L &&
                        stampFile.exists() &&
                        stampFile.readText(Charsets.UTF_8).trim() == fingerprint
                }.getOrDefault(false)

                if (!isCacheValid) {
                    runCatching {
                        if (dexZipFile.exists()) {
                            dexZipFile.setWritable(true)
                            dexZipFile.delete()
                        }
                        if (stampFile.exists()) {
                            stampFile.delete()
                        }
                    }
                    convertJarToDexArchive(jarFile, dexZipFile)
                    if (dexZipFile.exists() && dexZipFile.length() > 0L) {
                        runCatching {
                            stampFile.writeText(fingerprint, Charsets.UTF_8)
                        }
                    }
                }

                // Android 14+ yêu cầu tệp dex phải ở chế độ chỉ đọc (read-only) khi nạp
                runCatching { dexZipFile.setReadOnly() }
            }

            if (!dexZipFile.exists() || dexZipFile.length() <= 0L) {
                return Result.failure(
                    IllegalStateException("Tệp DEX đầu ra không tồn tại hoặc rỗng.")
                )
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
            val root = unwrapThrowable(t)
            val detail = root.localizedMessage ?: root.message ?: root.javaClass.simpleName
            Result.failure(
                RuntimeException("Lỗi nạp MIDlet (${root.javaClass.simpleName}): $detail", root)
            )
        }
    }

    private fun convertJarToDexArchive(inputJar: File, outputDexJar: File) {
        val parentDir = outputDexJar.parentFile
            ?: throw IllegalStateException("Thư mục đầu ra DEX không hợp lệ")
        if (!parentDir.exists() && !parentDir.mkdirs() && !parentDir.exists()) {
            throw IllegalStateException("Không thể tạo thư mục đầu ra DEX: ${parentDir.absolutePath}")
        }

        val tempOutput = File(parentDir, "tmp_${System.nanoTime()}_${outputDexJar.name}")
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

            if (!tempOutput.exists() || tempOutput.length() <= 0L) {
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
                runCatching { tempOutput.delete() }
            }

            if (!outputDexJar.exists() || outputDexJar.length() <= 0L) {
                throw RuntimeException("Không ghi được tệp DEX cuối cùng: ${outputDexJar.absolutePath}")
            }
        } catch (t: Throwable) {
            if (tempOutput.exists()) {
                runCatching { tempOutput.delete() }
            }
            val root = unwrapThrowable(t)
            val detail = root.localizedMessage ?: root.message ?: root.javaClass.simpleName
            throw RuntimeException("Lỗi dx (${root.javaClass.simpleName}): $detail", root)
        }
    }
}
