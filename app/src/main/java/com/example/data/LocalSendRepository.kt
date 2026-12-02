package com.example.data

import android.content.Context
import com.example.model.FavoritePeer
import com.example.model.LocalSendSettings
import com.example.model.QuickSaveMode
import com.example.model.TransferHistoryEntry
import com.example.model.TransferStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.random.Random

class LocalSendRepository(private val context: Context) {
    private val settingsFile = File(context.filesDir, ".localsend_settings.json")
    private val historyFile = File(context.filesDir, ".localsend_history.json")

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<LocalSendSettings> = _settings.asStateFlow()

    private val _history = MutableStateFlow(loadHistory())
    val history: StateFlow<List<TransferHistoryEntry>> = _history.asStateFlow()

    fun updateSettings(transform: (LocalSendSettings) -> LocalSendSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        saveSettings(next)
    }

    fun generateRandomAlias(): String {
        val adjectives = listOf(
            "Swift", "Gentle", "Brave", "Calm", "Bright", "Crisp", "Nimble",
            "Noble", "Quiet", "Warm", "Solar", "Azure", "Amber", "Silver"
        )
        val nouns = listOf(
            "Fox", "Otter", "Falcon", "Lynx", "Panda", "Heron", "Badger",
            "Finch", "Wolf", "Koala", "Crane", "Robin", "Bison", "Seal"
        )
        return "${adjectives[Random.nextInt(adjectives.size)]} ${nouns[Random.nextInt(nouns.size)]}"
    }

    fun toggleFavorite(fingerprint: String, alias: String, ip: String) {
        updateSettings { st ->
            val exists = st.favorites.any { it.fingerprint == fingerprint }
            val nextFavs = if (exists) {
                st.favorites.filterNot { it.fingerprint == fingerprint }
            } else {
                st.favorites + FavoritePeer(fingerprint, alias, ip)
            }
            st.copy(favorites = nextFavs)
        }
    }

    fun removeFavorite(fingerprint: String) {
        updateSettings { st ->
            st.copy(favorites = st.favorites.filterNot { it.fingerprint == fingerprint })
        }
    }

    fun addHistoryEntry(entry: TransferHistoryEntry) {
        if (!_settings.value.saveHistory) return
        val updated = (listOf(entry) + _history.value).take(200)
        _history.value = updated
        saveHistory(updated)
    }

    fun clearHistory() {
        _history.value = emptyList()
        runCatching { historyFile.delete() }
    }

    private fun loadSettings(): LocalSendSettings {
        if (!settingsFile.exists()) {
            val initial = LocalSendSettings(
                alias = generateRandomAlias(),
                fingerprint = UUID.randomUUID().toString().replace("-", "")
            )
            saveSettings(initial)
            return initial
        }
        return runCatching {
            val obj = JSONObject(settingsFile.readText())
            val fp = obj.optString("fingerprint").ifBlank { UUID.randomUUID().toString().replace("-", "") }
            val favArr = obj.optJSONArray("favorites") ?: JSONArray()
            val favs = buildList {
                for (i in 0 until favArr.length()) {
                    val f = favArr.getJSONObject(i)
                    add(
                        FavoritePeer(
                            fingerprint = f.getString("fingerprint"),
                            alias = f.getString("alias"),
                            lastIp = f.optString("lastIp", "")
                        )
                    )
                }
            }
            LocalSendSettings(
                alias = obj.optString("alias").ifBlank { generateRandomAlias() },
                fingerprint = fp,
                port = obj.optInt("port", 53317).coerceIn(1024, 65535),
                multicastAddress = obj.optString("multicastAddress").ifBlank { "224.0.0.167" },
                useHttps = obj.optBoolean("useHttps", true),
                quickSave = runCatching { QuickSaveMode.valueOf(obj.optString("quickSave")) }.getOrDefault(QuickSaveMode.OFF),
                pin = obj.optString("pin", ""),
                autoStartServer = obj.optBoolean("autoStartServer", true),
                saveHistory = obj.optBoolean("saveHistory", true),
                destinationTreeUri = obj.optString("destinationTreeUri", ""),
                destinationLabel = obj.optString("destinationLabel").ifBlank { "App Storage/LocalSend" },
                favorites = favs
            )
        }.getOrElse {
            LocalSendSettings(
                alias = generateRandomAlias(),
                fingerprint = UUID.randomUUID().toString().replace("-", "")
            )
        }
    }

    private fun saveSettings(st: LocalSendSettings) {
        runCatching {
            val favArr = JSONArray()
            st.favorites.forEach { f ->
                favArr.put(JSONObject().apply {
                    put("fingerprint", f.fingerprint)
                    put("alias", f.alias)
                    put("lastIp", f.lastIp)
                })
            }
            val obj = JSONObject().apply {
                put("alias", st.alias)
                put("fingerprint", st.fingerprint)
                put("port", st.port)
                put("multicastAddress", st.multicastAddress)
                put("useHttps", st.useHttps)
                put("quickSave", st.quickSave.name)
                put("pin", st.pin)
                put("autoStartServer", st.autoStartServer)
                put("saveHistory", st.saveHistory)
                put("destinationTreeUri", st.destinationTreeUri)
                put("destinationLabel", st.destinationLabel)
                put("favorites", favArr)
            }
            settingsFile.writeText(obj.toString())
        }
    }

    private fun loadHistory(): List<TransferHistoryEntry> {
        if (!historyFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(historyFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        TransferHistoryEntry(
                            id = o.getString("id"),
                            timestamp = o.getLong("timestamp"),
                            isSent = o.getBoolean("isSent"),
                            peerAlias = o.getString("peerAlias"),
                            fileSummary = o.getString("fileSummary"),
                            fileCount = o.getInt("fileCount"),
                            totalBytes = o.getLong("totalBytes"),
                            status = runCatching { TransferStatus.valueOf(o.getString("status")) }.getOrDefault(TransferStatus.COMPLETED),
                            savedFolderPath = o.optString("savedFolderPath", "")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveHistory(entries: List<TransferHistoryEntry>) {
        runCatching {
            val arr = JSONArray()
            entries.forEach { e ->
                arr.put(JSONObject().apply {
                    put("id", e.id)
                    put("timestamp", e.timestamp)
                    put("isSent", e.isSent)
                    put("peerAlias", e.peerAlias)
                    put("fileSummary", e.fileSummary)
                    put("fileCount", e.fileCount)
                    put("totalBytes", e.totalBytes)
                    put("status", e.status.name)
                    put("savedFolderPath", e.savedFolderPath)
                })
            }
            historyFile.writeText(arr.toString())
        }
    }
}
