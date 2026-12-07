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
        File(context.filesDir, "j2me_profiles").apply { if (!exists()) mkdirs() }
    }

    fun buildJarId(jarName: String, jarPath: String): String {
        val raw = "${jarName.lowercase(Locale.ROOT)}|${jarPath.trim()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    fun profileDir(jarId: String): File =
        File(rootDir, jarId).apply { if (!exists()) mkdirs() }

    fun rmsDir(jarId: String): File =
        File(profileDir(jarId), "rms").apply { if (!exists()) mkdirs() }

    private fun sessionFile(jarId: String): File =
        File(profileDir(jarId), "session_state.json")

    fun loadOrCreateSession(jarName: String, jarPath: String): J2meSavedSession {
        val id = buildJarId(jarName, jarPath)
        val file = sessionFile(id)
        if (!file.exists()) {
            return J2meSavedSession(
                jarId = id,
                jarName = jarName,
                jarPath = jarPath,
                lastLaunchedEpochMs = System.currentTimeMillis(),
                launchCount = 0
            )
        }
        return runCatching {
            val obj = JSONObject(file.readText())
            val rmsObj = obj.optJSONObject("rmsStores") ?: JSONObject()
            val rmsMap = mutableMapOf<String, List<String>>()
            rmsObj.keys().forEach { storeName ->
                val arr = rmsObj.optJSONArray(storeName) ?: JSONArray()
                rmsMap[storeName] = List(arr.length()) { idx -> arr.optString(idx, "") }
            }
            J2meSavedSession(
                jarId = obj.optString("jarId", id),
                jarName = obj.optString("jarName", jarName),
                jarPath = obj.optString("jarPath", jarPath),
                lastLaunchedEpochMs = obj.optLong("lastLaunchedEpochMs", 0L),
                launchCount = obj.optInt("launchCount", 0),
                screenWidth = obj.optInt("screenWidth", 320),
                screenHeight = obj.optInt("screenHeight", 240),
                e72KeypadEnabled = obj.optBoolean("e72KeypadEnabled", true),
                e72CompactLayout = obj.optBoolean("e72CompactLayout", false),
                rmsStores = rmsMap,
                appStateNotes = obj.optString("appStateNotes", "")
            )
        }.getOrElse {
            J2meSavedSession(
                jarId = id,
                jarName = jarName,
                jarPath = jarPath,
                lastLaunchedEpochMs = System.currentTimeMillis(),
                launchCount = 0
            )
        }
    }

    fun saveSession(session: J2meSavedSession, incrementLaunch: Boolean = false): J2meSavedSession {
        val toSave = session.copy(
            lastLaunchedEpochMs = System.currentTimeMillis(),
            launchCount = if (incrementLaunch) session.launchCount + 1 else session.launchCount
        )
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
        sessionFile(toSave.jarId).writeText(json.toString(2))
        return toSave
    }

    fun upsertRmsRecord(
        session: J2meSavedSession,
        storeName: String,
        recordValue: String
    ): J2meSavedSession {
        val current = session.rmsStores[storeName].orEmpty().toMutableList()
        current.add(recordValue)
        val updated = session.copy(rmsStores = session.rmsStores + (storeName to current))
        return saveSession(updated, incrementLaunch = false)
    }

    fun clearSavedData(jarId: String, jarName: String, jarPath: String): J2meSavedSession {
        val dir = profileDir(jarId)
        if (dir.exists()) {
            dir.deleteRecursively()
        }
        return saveSession(
            J2meSavedSession(
                jarId = jarId,
                jarName = jarName,
                jarPath = jarPath,
                lastLaunchedEpochMs = System.currentTimeMillis(),
                launchCount = 1
            ),
            incrementLaunch = false
        )
    }
}
