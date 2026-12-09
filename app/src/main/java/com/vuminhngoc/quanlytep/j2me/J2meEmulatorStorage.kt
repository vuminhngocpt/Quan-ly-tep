package com.vuminhngoc.quanlytep.j2me

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Locale

data class J2meSavedSession(
    val jarId: String,
    val jarName: String,
    val jarPath: String,
    val lastLaunchedEpochMs: Long,
    val launchCount: Int,
    val screenWidth: Int = 240,
    val screenHeight: Int = 320,
    val e72KeypadEnabled: Boolean = true,
    val e72CompactLayout: Boolean = false,
    val rmsStores: Map<String, List<String>> = emptyMap(),
    val appStateNotes: String = ""
)

class J2meEmulatorStorage(private val context: Context) {

    private val ioLock = Any()

    private val rootDir: File by lazy {
        val base = context.filesDir ?: context.cacheDir
        ensureDir(File(base, "j2me_profiles"))
    }

    private val sharedDir: File by lazy {
        val base = context.filesDir ?: context.cacheDir
        ensureDir(File(base, "j2me_shared_storage"))
    }

    private fun ensureDir(dir: File): File {
        runCatching {
            if (!dir.exists()) {
                dir.mkdirs()
            }
        }
        return dir
    }

    private fun sha256Hex(input: String): String {
        val digest = runCatching {
            MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        }.getOrElse {
            input.hashCode().toString().toByteArray(Charsets.UTF_8)
        }
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun buildJarId(jarName: String, jarPath: String): String {
        val cleanName = jarName.trim().lowercase(Locale.ROOT).ifBlank { "midlet.jar" }
        val cleanPath = jarPath.trim()
        val namePrefix = cleanName
            .replace(Regex("""[^a-z0-9._-]"""), "_")
            .trim('_')
            .take(12)
            .ifBlank { "jar" }
        val pathHash = sha256Hex(cleanPath).take(12)
        val combinedHash = sha256Hex("$cleanName|$cleanPath").take(12)
        return "${namePrefix}_${pathHash}_${combinedHash}"
    }

    fun profileDir(jarId: String): File =
        ensureDir(File(rootDir, sanitizeId(jarId)))

    fun rmsDir(jarId: String): File =
        ensureDir(File(profileDir(jarId), "rms"))

    fun sharedStorageDir(): File = ensureDir(sharedDir)

    fun resolveVirtualFile(jarId: String, relativePath: String): File {
        val base = ensureDir(File(profileDir(jarId), "files"))
        val normalized = relativePath
            .replace('\\', '/')
            .trimStart('/')
            .split('/')
            .filter { it.isNotEmpty() && it != "." && it != ".." }
            .joinToString("/")
        val target = if (normalized.isEmpty()) base else File(base, normalized)
        val canonicalBase = runCatching { base.canonicalFile }.getOrDefault(base)
        val canonicalTarget = runCatching { target.canonicalFile }.getOrDefault(target)
        val isInside = canonicalTarget.path == canonicalBase.path ||
            canonicalTarget.path.startsWith(canonicalBase.path + File.separator)
        return if (isInside) canonicalTarget else base
    }

    private fun sanitizeId(rawId: String): String {
        val trimmed = rawId.trim()
        if (trimmed.isEmpty()) return "default_jar"
        return trimmed.replace(Regex("""[^a-zA-Z0-9._-]"""), "_").take(64).ifBlank { "default_jar" }
    }

    private fun sessionFile(jarId: String): File =
        File(profileDir(jarId), "session_state.json")

    private fun sanitizeStoreFileName(storeName: String): String {
        val cleaned = storeName
            .replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
            .trim('_')
            .ifBlank { "default_rms" }
            .take(44)
        val suffix = sha256Hex(storeName).take(8)
        return "${cleaned}_$suffix.rms.json"
    }

    private fun writeTextAtomic(targetFile: File, content: String): Boolean {
        return runCatching {
            val parent = targetFile.parentFile ?: return@runCatching false
            ensureDir(parent)
            val tmpFile = File(parent, ".${targetFile.name}.${Thread.currentThread().id}.${System.nanoTime()}.tmp")
            tmpFile.writeText(content, Charsets.UTF_8)
            if (targetFile.exists() && !targetFile.delete()) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
                return@runCatching true
            }
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }
            true
        }.getOrDefault(false)
    }

    private fun syncRmsStoreFile(jarId: String, storeName: String, records: List<String>) {
        runCatching {
            val storeFile = File(rmsDir(jarId), sanitizeStoreFileName(storeName))
            val payload = JSONObject().apply {
                put("storeName", storeName)
                put("updatedAtEpochMs", System.currentTimeMillis())
                put("records", JSONArray(records))
            }
            writeTextAtomic(storeFile, payload.toString(2))
        }
    }

    fun loadOrCreateSession(jarName: String, jarPath: String): J2meSavedSession {
        val safeName = jarName.trim().ifBlank { "midlet.jar" }
        val id = buildJarId(safeName, jarPath)
        synchronized(ioLock) {
            val file = runCatching { sessionFile(id) }.getOrNull()
            if (file == null || !file.exists() || !file.isFile) {
                return J2meSavedSession(
                    jarId = id,
                    jarName = safeName,
                    jarPath = jarPath,
                    lastLaunchedEpochMs = System.currentTimeMillis(),
                    launchCount = 0
                )
            }
            return runCatching {
                val obj = JSONObject(file.readText(Charsets.UTF_8))
                val rmsObj = obj.optJSONObject("rmsStores") ?: JSONObject()
                val rmsMap = linkedMapOf<String, List<String>>()
                val keys = rmsObj.keys()
                while (keys.hasNext()) {
                    val storeName = keys.next()
                    val arr = rmsObj.optJSONArray(storeName) ?: JSONArray()
                    rmsMap[storeName] = List(arr.length()) { idx -> arr.optString(idx, "") }
                }
                J2meSavedSession(
                    jarId = sanitizeId(obj.optString("jarId", id)),
                    jarName = obj.optString("jarName", safeName).ifBlank { safeName },
                    jarPath = obj.optString("jarPath", jarPath),
                    lastLaunchedEpochMs = obj.optLong("lastLaunchedEpochMs", 0L).coerceAtLeast(0L),
                    launchCount = obj.optInt("launchCount", 0).coerceAtLeast(0),
                    screenWidth = obj.optInt("screenWidth", 240).coerceIn(96, 4096),
                    screenHeight = obj.optInt("screenHeight", 320).coerceIn(96, 4096),
                    e72KeypadEnabled = obj.optBoolean("e72KeypadEnabled", true),
                    e72CompactLayout = obj.optBoolean("e72CompactLayout", false),
                    rmsStores = rmsMap,
                    appStateNotes = obj.optString("appStateNotes", "")
                )
            }.getOrElse {
                J2meSavedSession(
                    jarId = id,
                    jarName = safeName,
                    jarPath = jarPath,
                    lastLaunchedEpochMs = System.currentTimeMillis(),
                    launchCount = 0
                )
            }
        }
    }

    fun saveSession(session: J2meSavedSession, incrementLaunch: Boolean = false): J2meSavedSession {
        val safeName = session.jarName.trim().ifBlank { "midlet.jar" }
        val cleanId = sanitizeId(session.jarId.ifBlank { buildJarId(safeName, session.jarPath) })
        synchronized(ioLock) {
            val toSave = session.copy(
                jarId = cleanId,
                jarName = safeName,
                lastLaunchedEpochMs = System.currentTimeMillis(),
                launchCount = if (incrementLaunch) (session.launchCount + 1).coerceAtLeast(1) else session.launchCount.coerceAtLeast(0)
            )
            runCatching {
                val json = JSONObject().apply {
                    put("jarId", toSave.jarId)
                    put("jarName", toSave.jarName)
                    put("jarPath", toSave.jarPath)
                    put("lastLaunchedEpochMs", toSave.lastLaunchedEpochMs)
                    put("launchCount", toSave.launchCount)
                    put("screenWidth", toSave.screenWidth)
                    put("screenHeight", toSave.screenHeight)
                    put("e72KeypadEnabled", toSave.e72KeypadEnabled)
                    put("e72CompactLayout", toSave.e72CompactLayout)
                    put("appStateNotes", toSave.appStateNotes)

                    val rmsJson = JSONObject()
                    toSave.rmsStores.forEach { (storeName, records) ->
                        rmsJson.put(storeName, JSONArray(records))
                    }
                    put("rmsStores", rmsJson)
                }
                writeTextAtomic(sessionFile(toSave.jarId), json.toString(2))
            }
            return toSave
        }
    }

    fun upsertRmsRecord(
        session: J2meSavedSession,
        storeName: String,
        recordValue: String,
        recordIndex: Int? = null
    ): J2meSavedSession {
        val cleanStore = storeName.trim().ifBlank { "default_rms" }
        synchronized(ioLock) {
            val current = session.rmsStores[cleanStore].orEmpty().toMutableList()
            if (recordIndex != null && recordIndex in current.indices) {
                current[recordIndex] = recordValue
            } else {
                current.add(recordValue)
            }
            val updated = session.copy(rmsStores = session.rmsStores + (cleanStore to current.toList()))
            val saved = saveSession(updated, incrementLaunch = false)
            syncRmsStoreFile(saved.jarId, cleanStore, current)
            return saved
        }
    }

    fun deleteRmsRecord(
        session: J2meSavedSession,
        storeName: String,
        recordIndex: Int
    ): J2meSavedSession {
        val cleanStore = storeName.trim().ifBlank { "default_rms" }
        synchronized(ioLock) {
            val current = session.rmsStores[cleanStore].orEmpty().toMutableList()
            if (recordIndex !in current.indices) return session
            current.removeAt(recordIndex)
            val updated = session.copy(rmsStores = session.rmsStores + (cleanStore to current.toList()))
            val saved = saveSession(updated, incrementLaunch = false)
            syncRmsStoreFile(saved.jarId, cleanStore, current)
            return saved
        }
    }

    fun clearSavedData(jarId: String, jarName: String, jarPath: String): J2meSavedSession {
        val safeName = jarName.trim().ifBlank { "midlet.jar" }
        val cleanId = sanitizeId(jarId.ifBlank { buildJarId(safeName, jarPath) })
        synchronized(ioLock) {
            runCatching {
                val dir = File(rootDir, cleanId)
                if (dir.exists()) {
                    dir.deleteRecursively()
                }
                ensureDir(dir)
                ensureDir(File(dir, "rms"))
                ensureDir(File(dir, "files"))
            }
            return saveSession(
                J2meSavedSession(
                    jarId = cleanId,
                    jarName = safeName,
                    jarPath = jarPath,
                    lastLaunchedEpochMs = System.currentTimeMillis(),
                    launchCount = 0
                ),
                incrementLaunch = false
            )
        }
    }
}
