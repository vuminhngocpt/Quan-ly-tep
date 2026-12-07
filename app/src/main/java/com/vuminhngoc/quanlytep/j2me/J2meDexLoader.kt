package com.vuminhngoc.quanlytep.j2me

import dalvik.system.DexClassLoader
import java.io.File
import java.util.jar.JarFile

data class MidletManifestInfo(
    val name: String,
    val iconPath: String?,
    val mainClassName: String
)

object J2meDexLoader {

    fun parseManifest(jarFile: File): MidletManifestInfo? {
        return runCatching {
            JarFile(jarFile).use { jar ->
                val attrs = jar.manifest?.mainAttributes ?: return null
                // Ví dụ: "Lich Van Nien, /icon.png, vn.lich.MainMIDlet"
                val midlet1 = attrs.getValue("MIDlet-1") ?: return null
                val parts = midlet1.split(",").map { it.trim() }
                if (parts.size < 3 || parts[2].isBlank()) return null
                MidletManifestInfo(
                    name = parts[0].ifBlank { jarFile.nameWithoutExtension },
                    iconPath = parts[1].takeIf { it.isNotBlank() },
                    mainClassName = parts[2]
                )
            }
        }.getOrNull()
    }

    /**
     * Chuyển đổi .jar -> .dex (chỉ chạy lần đầu, các lần sau dùng lại file .dex đã cache)
     */
    fun loadMidletInstance(
        jarFile: File,
        profileDir: File,
        parentClassLoader: ClassLoader
    ): Result<Any> = runCatching {
        val manifest = parseManifest(jarFile)
            ?: throw IllegalStateException("Không tìm thấy thuộc tính MIDlet-1 trong MANIFEST.MF")

        val dexOutDir = File(profileDir, "dex_cache").apply { if (!exists()) mkdirs() }
        val dexZipFile = File(dexOutDir, "converted_midlet.jar")

        if (!dexZipFile.exists() || dexZipFile.length() == 0L) {
            convertJarToDexArchive(jarFile, dexZipFile)
        }

        // Android 14+ yêu cầu tệp dex phải ở chế độ chỉ đọc (read-only)
        dexZipFile.setReadOnly()

        val optDir = File(dexOutDir, "opt").apply { if (!exists()) mkdirs() }
        val loader = DexClassLoader(
            dexZipFile.absolutePath,
            optDir.absolutePath,
            null,
            parentClassLoader
        )

        val midletClass = loader.loadClass(manifest.mainClassName)
        midletClass.getDeclaredConstructor().newInstance()
    }

    private fun convertJarToDexArchive(inputJar: File, outputDexJar: File) {
        // Sử dụng com.android.dx.command.Main (nếu dùng dalvik-dx)
        val dxMainClass = Class.forName("com.android.dx.command.Main")
        val mainMethod = dxMainClass.getMethod("main", Array<String>::class.java)
        val args = arrayOf(
            "--dex",
            "--no-strict",
            "--output=${outputDexJar.absolutePath}",
            inputJar.absolutePath
        )
        mainMethod.invoke(null, args)

        if (!outputDexJar.exists() || outputDexJar.length() == 0L) {
            throw RuntimeException("Chuyển đổi DEX thất bại cho ${inputJar.name}")
        }
    }
}
