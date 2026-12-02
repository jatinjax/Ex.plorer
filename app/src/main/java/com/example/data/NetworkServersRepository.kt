package com.example.data

import android.content.Context
import com.example.model.HistoryEntry
import com.example.model.HistoryRefType
import com.example.model.NetworkProtocol
import com.example.model.SavedNetworkServer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class NetworkServersRepository(context: Context) {
    private val prefs = context.getSharedPreferences("xplorer_network_servers", Context.MODE_PRIVATE)

    private val _servers = MutableStateFlow(loadServers())
    val servers: StateFlow<List<SavedNetworkServer>> = _servers.asStateFlow()

    private val _history = MutableStateFlow(loadHistory())
    val history: StateFlow<List<HistoryEntry>> = _history.asStateFlow()

    fun getServersByProtocol(protocol: NetworkProtocol): List<SavedNetworkServer> =
        _servers.value.filter { it.protocol == protocol }

    fun getServerById(id: String): SavedNetworkServer? =
        _servers.value.firstOrNull { it.id == id }

    fun upsertServer(server: SavedNetworkServer) {
        val current = _servers.value.toMutableList()
        val idx = current.indexOfFirst { it.id == server.id }
        if (idx >= 0) current[idx] = server else current.add(server)
        _servers.value = current
        saveServers(current)
    }

    fun deleteServer(id: String) {
        val next = _servers.value.filterNot { it.id == id }
        _servers.value = next
        saveServers(next)
    }

    fun recordHistory(entry: HistoryEntry) {
        val next = (listOf(entry) + _history.value.filterNot {
            it.refType == entry.refType && it.pathOrUri == entry.pathOrUri && it.documentId == entry.documentId
        }).take(60)
        _history.value = next
        saveHistory(next)
    }

    fun clearHistory() {
        _history.value = emptyList()
        saveHistory(emptyList())
    }

    private fun loadServers(): List<SavedNetworkServer> {
        val raw = prefs.getString(KEY_SERVERS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val proto = runCatching {
                        NetworkProtocol.valueOf(obj.getString("protocol"))
                    }.getOrNull() ?: continue
                    add(
                        SavedNetworkServer(
                            id = obj.getString("id"),
                            protocol = proto,
                            label = obj.optString("label", obj.optString("host", "")),
                            host = obj.getString("host"),
                            port = obj.optInt("port", proto.defaultPort),
                            username = obj.optString("username", ""),
                            password = obj.optString("password", ""),
                            basePath = obj.optString("basePath", "/"),
                            useTls = obj.optBoolean("useTls", false),
                            notes = obj.optString("notes", "")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveServers(list: List<SavedNetworkServer>) {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(JSONObject().apply {
                put("id", s.id)
                put("protocol", s.protocol.name)
                put("label", s.label)
                put("host", s.host)
                put("port", s.port)
                put("username", s.username)
                put("password", s.password)
                put("basePath", s.basePath)
                put("useTls", s.useTls)
                put("notes", s.notes)
            })
        }
        prefs.edit().putString(KEY_SERVERS, arr.toString()).apply()
    }

    private fun loadHistory(): List<HistoryEntry> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val refType = runCatching {
                        HistoryRefType.valueOf(obj.getString("refType"))
                    }.getOrNull() ?: continue
                    add(
                        HistoryEntry(
                            id = obj.getString("id"),
                            title = obj.getString("title"),
                            subtitle = obj.optString("subtitle", ""),
                            timestamp = obj.optLong("timestamp", 0L),
                            isDirectory = obj.optBoolean("isDirectory", false),
                            refType = refType,
                            pathOrUri = obj.getString("pathOrUri"),
                            treeUri = obj.optString("treeUri", ""),
                            documentId = obj.optString("documentId", ""),
                            mimeType = obj.optString("mimeType", "")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveHistory(list: List<HistoryEntry>) {
        val arr = JSONArray()
        list.forEach { h ->
            arr.put(JSONObject().apply {
                put("id", h.id)
                put("title", h.title)
                put("subtitle", h.subtitle)
                put("timestamp", h.timestamp)
                put("isDirectory", h.isDirectory)
                put("refType", h.refType.name)
                put("pathOrUri", h.pathOrUri)
                put("treeUri", h.treeUri)
                put("documentId", h.documentId)
                put("mimeType", h.mimeType)
            })
        }
        prefs.edit().putString(KEY_HISTORY, arr.toString()).apply()
    }

    companion object {
        private const val KEY_SERVERS = "saved_servers_v1"
        private const val KEY_HISTORY = "browsing_history_v1"
    }
}
