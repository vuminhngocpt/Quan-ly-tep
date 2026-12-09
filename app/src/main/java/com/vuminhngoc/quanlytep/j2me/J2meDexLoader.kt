package com.vuminhngoc.quanlytep.j2me

import android.util.Log
import dalvik.system.DexClassLoader
import java.io.File
import java.io.FileOutputStream
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Modifier
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.jar.JarEntry
import java.util.jar.JarFile
import java.util.jar.JarOutputStream

data class MidletManifestInfo(
    val name: String,
    val iconPath: String?,
    val mainClassName: String
)

object J2meDexLoader {

    private const val TAG = "J2meDexLoader"
    private val conversionLocks = ConcurrentHashMap<String, Any>()

    fun parseManifest(jarFile: File): MidletManifestInfo? {
        if (!jarFile.exists() || !jarFile.isFile || jarFile.length() <= 0L) return null
        return try {
            JarFile(jarFile).use { jar ->
                val attrs = jar.manifest?.mainAttributes ?: return null
                val midlet1 = attrs.getValue("MIDlet-1") ?: return null
                val rawParts = midlet1.split(",").map { it.trim() }
                if (rawParts.size < 3) return null

                val classPart = rawParts.last()
                val iconPart = rawParts[rawParts.size - 2].takeIf { it.isNotBlank() }
                val namePart = rawParts.dropLast(2).joinToString(", ").trim()

                val normalizedClassName = classPart
                    .removeSuffix(".class")
                    .replace('/', '.')
                    .trim()

                if (normalizedClassName.isBlank()) return null

                MidletManifestInfo(
                    name = namePart.ifBlank { jarFile.nameWithoutExtension },
                    iconPath = iconPart,
                    mainClassName = normalizedClassName
                )
            }
        } catch (t: Throwable) {
            Log.w(TAG, "parseManifest failed for ${jarFile.name}", t)
            null
        }
    }

    private fun findFallbackMidletClassName(jarFile: File, loader: DexClassLoader): String? {
        return try {
            val midletBase = Class.forName("javax.microedition.midlet.MIDlet", false, loader)
            JarFile(jarFile).use { jar ->
                val entries = jar.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.isDirectory || !entry.name.endsWith(".class", ignoreCase = true)) continue
                    if (entry.name.contains('$')) continue
                    val className = entry.name.removeSuffix(".class").replace('/', '.')
                    val loaded = try {
                        Class.forName(className, false, loader)
                    } catch (linkageErr: LinkageError) {
                        Log.w(TAG, "LinkageError inspecting candidate class $className", linkageErr)
                        null
                    } catch (_: Throwable) {
                        null
                    } ?: continue

                    if (midletBase.isAssignableFrom(loaded) && !Modifier.isAbstract(loaded.modifiers)) {
                        return className
                    }
                }
            }
            null
        } catch (t: Throwable) {
            Log.w(TAG, "findFallbackMidletClassName failed for ${jarFile.name}", t)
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
        while (true) {
            val next = when (cur) {
                is InvocationTargetException -> cur.targetException
                else -> cur.cause
            }
            if (next == null || next === cur) break
            cur = next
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
                    ensureJarResourcesIncluded(jarFile, dexZipFile)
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

            val targetClassName = manifest?.mainClassName
                ?: findFallbackMidletClassName(jarFile, loader)
                ?: return Result.failure(
                    IllegalStateException("Không tìm thấy MIDlet-1 hoặc lớp MIDlet hợp lệ trong ${jarFile.name}")
                )

            val midletClass = loader.loadClass(targetClassName)
            val ctor = midletClass.getDeclaredConstructor().apply {
                isAccessible = true
            }

            val previousLoader = Thread.currentThread().contextClassLoader
            val instance = try {
                Thread.currentThread().contextClassLoader = loader
                try {
                    ctor.newInstance()
                } catch (rawErr: Throwable) {
                    throw unwrapThrowable(rawErr)
                }
            } finally {
                runCatching {
                    Thread.currentThread().contextClassLoader = previousLoader
                }
            }

            Result.success(instance)
        } catch (t: Throwable) {
            val root = unwrapThrowable(t)
            val detail = root.message ?: root.localizedMessage ?: root.javaClass.simpleName
            Log.e(TAG, "loadMidletInstance failed for ${jarFile.name} (top=${t.javaClass.name}, root=${root.javaClass.name})", t)
            Result.failure(
                RuntimeException("Lỗi nạp MIDlet (${root.javaClass.simpleName}): $detail", root)
            )
        }
    }

    private fun ensureJarResourcesIncluded(sourceJar: File, targetDexJar: File) {
        if (!sourceJar.exists() || !targetDexJar.exists()) return
        val parentDir = targetDexJar.parentFile ?: return
        val tempMerged = File(
            parentDir,
            "merged_${System.nanoTime()}_${targetDexJar.name}"
        )
        try {
            val existingNames = HashSet<String>()
            JarFile(targetDexJar).use { existing ->
                val entries = existing.entries()
                while (entries.hasMoreElements()) {
                    existingNames.add(entries.nextElement().name)
                }
            }

            JarOutputStream(FileOutputStream(tempMerged)).use { jos ->
                val buf = ByteArray(8192)
                JarFile(targetDexJar).use { existing ->
                    val entries = existing.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        jos.putNextEntry(JarEntry(entry.name))
                        if (!entry.isDirectory) {
                            existing.getInputStream(entry).use { input ->
                                while (true) {
                                    val read = input.read(buf)
                                    if (read <= 0) break
                                    jos.write(buf, 0, read)
                                }
                            }
                        }
                        jos.closeEntry()
                    }
                }

                JarFile(sourceJar).use { src ->
                    val entries = src.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        if (entry.name.endsWith(".class", ignoreCase = true)) continue
                        if (entry.name.equals("META-INF/MANIFEST.MF", ignoreCase = true)) continue
                        if (existingNames.contains(entry.name)) continue
                        existingNames.add(entry.name)
                        jos.putNextEntry(JarEntry(entry.name))
                        if (!entry.isDirectory) {
                            src.getInputStream(entry).use { input ->
                                while (true) {
                                    val read = input.read(buf)
                                    if (read <= 0) break
                                    jos.write(buf, 0, read)
                                }
                            }
                        }
                        jos.closeEntry()
                    }
                }
            }

            targetDexJar.setWritable(true)
            if (targetDexJar.exists()) {
                targetDexJar.delete()
            }
            if (!tempMerged.renameTo(targetDexJar)) {
                tempMerged.copyTo(targetDexJar, overwrite = true)
                tempMerged.delete()
            }
        } catch (t: Throwable) {
            Log.w(TAG, "ensureJarResourcesIncluded failed for ${sourceJar.name}", t)
            if (tempMerged.exists()) {
                runCatching { tempMerged.delete() }
            }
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
                tempOutput.delete()
            }

            if (!outputDexJar.exists() || outputDexJar.length() <= 0L) {
                throw RuntimeException("Không ghi được tệp DEX cuối cùng: ${outputDexJar.absolutePath}")
            }
        } catch (t: Throwable) {
            if (tempOutput.exists()) {
                runCatching { tempOutput.delete() }
            }
            val root = unwrapThrowable(t)
            val detail = root.message ?: root.localizedMessage ?: root.javaClass.simpleName
            Log.e(TAG, "convertJarToDexArchive failed for ${inputJar.name}", t)
            throw RuntimeException("Lỗi dx (${root.javaClass.simpleName}): $detail", root)
        }
    }
}
