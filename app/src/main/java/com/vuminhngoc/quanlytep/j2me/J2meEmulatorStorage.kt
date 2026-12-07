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
    val screenWidth: Int = 320,
    val screenHeight: Int = 240,
    val e72KeypadEnabled: Boolean = true,
    val e72CompactLayout: Boolean = false,
    val rmsStores: Map<String, List<String>> = emptyMap(),
    val appStateNotes: String = ""
)

class J2meEmulatorStorage(private val context: Context) {

    private val rootDir: File by lazy {
        val base = context.filesDir ?: context.cacheDir
        File(base, "j2me_profiles").apply {
            runCatching { if (!exists()) mkdirs() }
        }
    }

    private fun ensureDir(dir: File): File {
        runCatching {
            if (!dir.exists()) {
                dir.mkdirs()
            }
        }
        return dir
    }

    fun buildJarId(jarName: String, jarPath: String): String {
        val raw = "${jarName.trim().lowercase(Locale.ROOT)}|${jarPath.trim()}"
        val digest = runCatching {
            MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        }.getOrElse {
            raw.toByteArray(Charsets.UTF_8)
        }
        return digest.joinToString("") { "%02x".format(it) }.take(24).ifBlank { "default_jar" }
    }

    fun profileDir(jarId: String): File =
        ensureDir(File(rootDir, jarId.ifBlank { "default_jar" }))

    fun rmsDir(jarId: String): File =
        ensureDir(File(profileDir(jarId), "rms"))

    private fun sessionFile(jarId: String): File =
        File(profileDir(jarId), "session_state.json")

    private fun sanitizeStoreFileName(storeName: String): String {
        val cleaned = storeName
            .replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
            .trim('_')
            .ifBlank { "default_rms" }
            .take(60)
        return "$cleaned.rms.json"
    }

    private fun writeTextAtomic(targetFile: File, content: String): Boolean {
        return runCatching {
            val parent = targetFile.parentFile ?: return@runCatching false
            ensureDir(parent)
            val tmpFile = File(parent, "${targetFile.name}.${System.nanoTime()}.tmp")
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
        val safeName = jarName.ifBlank { "midlet.jar" }
        val id = buildJarId(safeName, jarPath)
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
            val rmsMap = mutableMapOf<String, List<String>>()
            val keys = rmsObj.keys()
            while (keys.hasNext()) {
                val storeName = keys.next()
                val arr = rmsObj.optJSONArray(storeName) ?: JSONArray()
                rmsMap[storeName] = List(arr.length()) { idx -> arr.optString(idx, "") }
            }
            J2meSavedSession(
                jarId = obj.optString("jarId", id).ifBlank { id },
                jarName = obj.optString("jarName", safeName).ifBlank { safeName },
                jarPath = obj.optString("jarPath", jarPath),
                lastLaunchedEpochMs = obj.optLong("lastLaunchedEpochMs", 0L),
                launchCount = obj.optInt("launchCount", 0).coerceAtLeast(0),
                screenWidth = obj.optInt("screenWidth", 320).coerceAtLeast(96),
                screenHeight = obj.optInt("screenHeight", 240).coerceAtLeast(96),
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

    fun saveSession(session: J2meSavedSession, incrementLaunch: Boolean = false): J2meSavedSession {
        val safeName = session.jarName.ifBlank { "midlet.jar" }
        val cleanId = session.jarId.ifBlank { buildJarId(safeName, session.jarPath) }
        val toSave = session.copy(
            jarId = cleanId,
            jarName = safeName,
            lastLaunchedEpochMs = System.currentTimeMillis(),
            launchCount = if (incrementLaunch) session.launchCount + 1 else session.launchCount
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

    fun upsertRmsRecord(
        session: J2meSavedSession,
        storeName: String,
        recordValue: String
    ): J2meSavedSession {
        val cleanStore = storeName.trim().ifBlank { "default_rms" }
        val current = session.rmsStores[cleanStore].orEmpty().toMutableList()
        current.add(recordValue)
        val updated = session.copy(rmsStores = session.rmsStores + (cleanStore to current))
        val saved = saveSession(updated, incrementLaunch = false)
        syncRmsStoreFile(saved.jarId, cleanStore, current)
        return saved
    }

    fun clearSavedData(jarId: String, jarName: String, jarPath: String): J2meSavedSession {
        val safeName = jarName.ifBlank { "midlet.jar" }
        val cleanId = jarId.ifBlank { buildJarId(safeName, jarPath) }
        runCatching {
            val dir = File(rootDir, cleanId)
            if (dir.exists()) {
                dir.deleteRecursively()
            }
            ensureDir(dir)
            ensureDir(File(dir, "rms"))
        }
        return saveSession(
            J2meSavedSession(
                jarId = cleanId,
                jarName = safeName,
                jarPath = jarPath,
                lastLaunchedEpochMs = System.currentTimeMillis(),
                launchCount = 1
            ),
            incrementLaunch = false
        )
    }
}
