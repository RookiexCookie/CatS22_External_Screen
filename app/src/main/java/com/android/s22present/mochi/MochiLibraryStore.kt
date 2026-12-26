package com.android.s22present.mochi

import android.content.Context
import android.net.Uri
import com.android.s22present.Globals
import com.android.s22present.data.PresetStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class RemoteMochiItem(
    val id: String,
    val name: String,
    val file: String,
    val url: String,
    val sizeBytes: Int,
    val frames: Int,
    val author: String
)

data class ImportedMochiItem(
    val fileName: String,
    val displayName: String,
    val author: String = "Imported"
)

object MochiLibraryStore {

    const val MANIFEST_URL = "https://raw.githubusercontent.com/RookiexCookie/flipface-mochi-pack/main/manifest.json"
    private const val PREFS_IMPORTED_KEY = "imported_mochi_json"
    private const val PREFS_MANIFEST_CACHE_KEY = "mochi_manifest_cache_json"
    private const val IMPORTED_DIR = "mochi_imported"

    private fun importedDir(context: Context): File {
        return File(context.filesDir, IMPORTED_DIR).apply {
            if (!exists()) mkdirs()
        }
    }

    fun listImported(context: Context): List<ImportedMochiItem> {
        val prefs = context.getSharedPreferences(PresetStore.PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(PREFS_IMPORTED_KEY, null) ?: return emptyList()
        val result = mutableListOf<ImportedMochiItem>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val file = obj.optString("file")
                val name = obj.optString("name", QgifDecoder.displayNameFor(file))
                val author = obj.optString("author", "Imported")
                if (file.isNotEmpty() && File(importedDir(context), file).exists()) {
                    result.add(ImportedMochiItem(fileName = file, displayName = name, author = author))
                }
            }
        } catch (_: Exception) {
            // Ignored
        }
        return result
    }

    fun isImported(context: Context, fileName: String): Boolean {
        return File(importedDir(context), fileName).exists()
    }

    private fun saveImportedList(context: Context, list: List<ImportedMochiItem>) {
        val arr = JSONArray()
        for (item in list) {
            arr.put(JSONObject().apply {
                put("file", item.fileName)
                put("name", item.displayName)
                put("author", item.author)
            })
        }
        context.getSharedPreferences(PresetStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(PREFS_IMPORTED_KEY, arr.toString())
            .apply()
    }

    fun fetchManifest(context: Context): List<RemoteMochiItem> {
        val prefs = context.getSharedPreferences(PresetStore.PREFS_NAME, Context.MODE_PRIVATE)
        val jsonText = try {
            val conn = (URL(MANIFEST_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                requestMethod = "GET"
            }
            if (conn.responseCode == 200) {
                conn.inputStream.bufferedReader().use { it.readText() }.also {
                    prefs.edit().putString(PREFS_MANIFEST_CACHE_KEY, it).apply()
                }
            } else {
                prefs.getString(PREFS_MANIFEST_CACHE_KEY, null)
            }
        } catch (_: Exception) {
            prefs.getString(PREFS_MANIFEST_CACHE_KEY, null)
        } ?: return emptyList()

        return parseManifest(jsonText)
    }

    private fun parseManifest(jsonText: String): List<RemoteMochiItem> {
        val result = mutableListOf<RemoteMochiItem>()
        try {
            val root = JSONObject(jsonText)
            val arr = root.optJSONArray("items") ?: return emptyList()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val file = obj.optString("file")
                val url = obj.optString("url")
                if (file.isNotEmpty() && url.isNotEmpty()) {
                    result.add(
                        RemoteMochiItem(
                            id = obj.optString("id", file.substringBeforeLast('.')),
                            name = obj.optString("name", QgifDecoder.displayNameFor(file)),
                            file = file,
                            url = url,
                            sizeBytes = obj.optInt("size", 0),
                            frames = obj.optInt("frames", 0),
                            author = obj.optString("author", "QBIT Community")
                        )
                    )
                }
            }
        } catch (_: Exception) {
            // Ignored
        }
        return result
    }

    /**
     * Downloads a .qgif from the GitHub pack and persists it under filesDir/mochi_imported/
     * until the user explicitly removes it.
     */
    fun downloadAndImport(context: Context, remote: RemoteMochiItem): Boolean {
        return try {
            val conn = (URL(remote.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 12000
                requestMethod = "GET"
            }
            if (conn.responseCode != 200) return false
            val bytes = conn.inputStream.use { it.readBytes() }
            // Validate binary header before saving
            if (QgifDecoder.decode(bytes) == null) return false

            val outFile = File(importedDir(context), remote.file)
            FileOutputStream(outFile).use { it.write(bytes) }
            QgifDecoder.removeFromCache(remote.file)

            val existing = listImported(context).toMutableList()
            existing.removeAll { it.fileName.equals(remote.file, ignoreCase = true) }
            existing.add(ImportedMochiItem(remote.file, remote.name, remote.author))
            saveImportedList(context, existing)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun importFromUri(context: Context, uri: Uri, suggestedName: String): ImportedMochiItem? {
        return try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            if (QgifDecoder.decode(bytes) == null) return null

            val cleanBase = suggestedName
                .substringBeforeLast('.')
                .lowercase()
                .replace(Regex("[^a-z0-9]+"), "_")
                .trim('_')
                .ifEmpty { "custom_${System.currentTimeMillis()}" }
            val fileName = "$cleanBase.qgif"
            val outFile = File(importedDir(context), fileName)
            FileOutputStream(outFile).use { it.write(bytes) }
            QgifDecoder.removeFromCache(fileName)

            val display = QgifDecoder.displayNameFor(fileName)
            val item = ImportedMochiItem(fileName, display, "Local Import")
            val existing = listImported(context).toMutableList()
            existing.removeAll { it.fileName.equals(fileName, ignoreCase = true) }
            existing.add(item)
            saveImportedList(context, existing)
            item
        } catch (_: Exception) {
            null
        }
    }

    fun removeImported(context: Context, fileName: String): Boolean {
        val file = File(importedDir(context), fileName)
        val deleted = if (file.exists()) file.delete() else false
        QgifDecoder.removeFromCache(fileName)

        val existing = listImported(context).toMutableList()
        val removedFromList = existing.removeAll { it.fileName.equals(fileName, ignoreCase = true) }
        saveImportedList(context, existing)

        if (Globals.activeQgifName.equals(fileName, ignoreCase = true)) {
            val fallback = QgifDecoder.listBundledQgifs(context).firstOrNull() ?: "cat.qgif"
            PresetStore.selectMochiQgif(context, fallback)
        }
        return deleted || removedFromList
    }
}
