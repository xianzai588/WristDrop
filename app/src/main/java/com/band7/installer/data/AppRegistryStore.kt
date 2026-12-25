package com.band7.installer.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class LocalAppRecord(
    val id: String,
    val name: String,
    val fileName: String,
    val description: String? = null,
    val author: String? = null,
    val kindLabel: String? = null,
    val appIdHex: String? = null,
    val version: String? = null,
    val sizeBytes: Int = 0,
    val modeByte: Int = 0x08,
    val iconPath: String? = null,
    val previewPath: String? = null,
    val installedAt: Long = System.currentTimeMillis()
)

/**
 * Stores local install history, custom app notes, and cached icon previews
 * so users always see recognizable app names & icons in the Manage tab.
 */
class AppRegistryStore(private val context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val iconDir = File(context.filesDir, "app_icons").apply { mkdirs() }

    fun saveIcon(key: String, bytes: ByteArray): String? {
        return try {
            val safe = key.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            val file = File(iconDir, "$safe.img")
            file.writeBytes(bytes)
            file.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    fun loadRecords(): List<LocalAppRecord> {
        val raw = prefs.getString(KEY_RECORDS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        LocalAppRecord(
                            id = o.getString("id"),
                            name = o.optNonBlank("name") ?: o.optNonBlank("fileName") ?: "未命名应用",
                            fileName = o.optNonBlank("fileName").orEmpty(),
                            description = o.optNonBlank("description"),
                            author = o.optNonBlank("author"),
                            kindLabel = o.optNonBlank("kindLabel"),
                            appIdHex = o.optNonBlank("appIdHex"),
                            version = o.optNonBlank("version"),
                            sizeBytes = o.optInt("sizeBytes", 0),
                            modeByte = o.optInt("modeByte", 0x08),
                            iconPath = o.optNonBlank("iconPath"),
                            previewPath = o.optNonBlank("previewPath"),
                            installedAt = o.optLong("installedAt", 0L)
                        )
                    )
                }
            }.sortedByDescending { it.installedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addRecord(record: LocalAppRecord): List<LocalAppRecord> {
        val current = loadRecords().toMutableList()
        if (!record.appIdHex.isNullOrBlank()) {
            current.removeAll { it.appIdHex.equals(record.appIdHex, ignoreCase = true) }
        }
        current.add(0, record)
        val trimmed = current.take(100)
        persist(trimmed)
        return trimmed
    }

    fun setAppNote(
        appIdHex: String,
        note: String,
        description: String? = null,
        kindLabel: String? = null
    ): List<LocalAppRecord> {
        val normalized = appIdHex.uppercase().padStart(8, '0')
        val cleanNote = note.trim()
        val cleanDesc = description?.trim()
        val cleanKind = kindLabel?.trim()?.takeIf { it == "小程序" || it == "表盘" }
        val current = loadRecords().toMutableList()
        val idx = current.indexOfFirst { it.appIdHex.equals(normalized, ignoreCase = true) }
        if (idx >= 0) {
            val existing = current[idx]
            current[idx] = existing.copy(
                name = cleanNote,
                description = if (description != null) cleanDesc?.takeIf { it.isNotBlank() } else existing.description,
                kindLabel = cleanKind ?: existing.kindLabel
            )
        } else if (cleanNote.isNotBlank() || !cleanDesc.isNullOrBlank() || cleanKind != null) {
            current.add(
                0,
                LocalAppRecord(
                    id = "note_$normalized",
                    name = cleanNote,
                    fileName = "",
                    description = cleanDesc?.takeIf { it.isNotBlank() },
                    kindLabel = cleanKind,
                    appIdHex = normalized,
                    installedAt = System.currentTimeMillis()
                )
            )
        }
        persist(current)
        return current.sortedByDescending { it.installedAt }
    }

    fun linkRecordToAppId(recordId: String, appIdHex: String): List<LocalAppRecord> {
        val normalized = appIdHex.uppercase().padStart(8, '0')
        val current = loadRecords().toMutableList()
        val idx = current.indexOfFirst { it.id == recordId }
        if (idx >= 0) {
            current[idx] = current[idx].copy(appIdHex = normalized)
            persist(current)
        }
        return current.sortedByDescending { it.installedAt }
    }

    fun removeRecordByAppId(appIdHex: String): List<LocalAppRecord> {
        val updated = loadRecords().filterNot { it.appIdHex.equals(appIdHex, ignoreCase = true) }
        persist(updated)
        return updated
    }

    fun removeRecordById(id: String): List<LocalAppRecord> {
        val updated = loadRecords().filterNot { it.id == id }
        persist(updated)
        return updated
    }

    private fun persist(records: List<LocalAppRecord>) {
        val arr = JSONArray()
        for (r in records) {
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("name", r.name)
                    put("fileName", r.fileName)
                    put("description", r.description ?: "")
                    put("author", r.author ?: "")
                    put("kindLabel", r.kindLabel ?: "")
                    put("appIdHex", r.appIdHex ?: "")
                    put("version", r.version ?: "")
                    put("sizeBytes", r.sizeBytes)
                    put("modeByte", r.modeByte)
                    put("iconPath", r.iconPath ?: "")
                    put("previewPath", r.previewPath ?: "")
                    put("installedAt", r.installedAt)
                }
            )
        }
        prefs.edit().putString(KEY_RECORDS, arr.toString()).apply()
        cleanupUnusedIcons(records)
    }

    private fun cleanupUnusedIcons(records: List<LocalAppRecord>) {
        runCatching {
            val activePaths = buildSet {
                for (r in records) {
                    r.iconPath?.let { add(File(it).absolutePath) }
                    r.previewPath?.let { add(File(it).absolutePath) }
                }
            }
            iconDir.listFiles()?.forEach { file ->
                if (file.isFile &&
                    file.absolutePath !in activePaths &&
                    System.currentTimeMillis() - file.lastModified() > 5_000L
                ) {
                    file.delete()
                }
            }
        }
    }

    private fun JSONObject.optNonBlank(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).takeIf { it.isNotBlank() }
    }

    companion object {
        private const val PREFS_NAME = "band7_app_registry"
        private const val KEY_RECORDS = "records"
    }
}
