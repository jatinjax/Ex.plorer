package com.example.data

import com.example.model.CloudEntry
import com.example.model.CloudProvider
import com.example.util.Formatters
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Stateless parsers for REST JSON and WebDAV XML responses across all supported cloud storage providers.
 */
object CloudResponseParsers {

    const val GOOGLE_FOLDER_MIME = "application/vnd.google-apps.folder"
    const val GOOGLE_DOC_MIME = "application/vnd.google-apps.document"
    const val GOOGLE_SHEET_MIME = "application/vnd.google-apps.spreadsheet"
    const val GOOGLE_SLIDE_MIME = "application/vnd.google-apps.presentation"

    fun parseGoogleDriveFiles(
        jsonBody: String,
        accountId: String,
        parentId: String
    ): List<CloudEntry> {
        val root = JSONObject(jsonBody)
        val arr = root.optJSONArray("files") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                val rawName = obj.optString("name", "").trim()
                if (id.isBlank() || rawName.isBlank()) continue
                val mime = obj.optString("mimeType", "")
                val isDir = mime == GOOGLE_FOLDER_MIME
                val name = when {
                    mime == GOOGLE_DOC_MIME && !rawName.endsWith(".docx", ignoreCase = true) -> "$rawName.docx"
                    mime == GOOGLE_SHEET_MIME && !rawName.endsWith(".xlsx", ignoreCase = true) -> "$rawName.xlsx"
                    mime == GOOGLE_SLIDE_MIME && !rawName.endsWith(".pptx", ignoreCase = true) -> "$rawName.pptx"
                    else -> rawName
                }
                val size = obj.optString("size", "").toLongOrNull() ?: obj.optLong("size", 0L)
                val modified = parseIso8601Millis(obj.optString("modifiedTime", ""))
                add(
                    CloudEntry(
                        accountId = accountId,
                        provider = CloudProvider.GOOGLE_DRIVE,
                        remoteId = id,
                        remotePath = id,
                        parentRemoteId = parentId,
                        name = name,
                        isDirectory = isDir,
                        sizeBytes = if (isDir) 0L else size,
                        lastModified = modified,
                        mimeType = if (isDir) "" else mime.ifBlank { Formatters.guessMimeType(name) }
                    )
                )
            }
        }
    }

    fun parseOneDriveItems(
        jsonBody: String,
        accountId: String,
        parentId: String
    ): List<CloudEntry> {
        val root = JSONObject(jsonBody)
        val arr = root.optJSONArray("value") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                val name = obj.optString("name", "").trim()
                if (id.isBlank() || name.isBlank()) continue
                val isDir = obj.has("folder") && !obj.isNull("folder")
                val size = obj.optLong("size", 0L)
                val modified = parseIso8601Millis(obj.optString("lastModifiedDateTime", ""))
                val mime = obj.optJSONObject("file")?.optString("mimeType", "").orEmpty()
                val downloadUrl = obj.optString("@microsoft.graph.downloadUrl", "")
                add(
                    CloudEntry(
                        accountId = accountId,
                        provider = CloudProvider.ONEDRIVE,
                        remoteId = id,
                        remotePath = id,
                        parentRemoteId = parentId,
                        name = name,
                        isDirectory = isDir,
                        sizeBytes = if (isDir) 0L else size,
                        lastModified = modified,
                        mimeType = if (isDir) "" else mime.ifBlank { Formatters.guessMimeType(name) },
                        downloadUrl = downloadUrl
                    )
                )
            }
        }
    }

    fun parseDropboxEntries(
        jsonBody: String,
        accountId: String,
        parentPath: String
    ): List<CloudEntry> {
        val root = JSONObject(jsonBody)
        val arr = root.optJSONArray("entries") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val tag = obj.optString(".tag", "")
                if (tag != "folder" && tag != "file") continue
                val name = obj.optString("name", "").trim()
                val pathDisplay = obj.optString("path_display", "").ifBlank { obj.optString("path_lower", "") }
                if (name.isBlank() || pathDisplay.isBlank()) continue
                val isDir = tag == "folder"
                val id = obj.optString("id", pathDisplay)
                val size = obj.optLong("size", 0L)
                val modified = parseIso8601Millis(obj.optString("server_modified", ""))
                add(
                    CloudEntry(
                        accountId = accountId,
                        provider = CloudProvider.DROPBOX,
                        remoteId = pathDisplay,
                        remotePath = pathDisplay,
                        parentRemoteId = parentPath,
                        name = name,
                        isDirectory = isDir,
                        sizeBytes = if (isDir) 0L else size,
                        lastModified = modified,
                        mimeType = if (isDir) "" else Formatters.guessMimeType(name),
                        downloadUrl = id
                    )
                )
            }
        }
    }

    fun parseBoxItems(
        jsonBody: String,
        accountId: String,
        parentId: String
    ): List<CloudEntry> {
        val root = JSONObject(jsonBody)
        val arr = root.optJSONArray("entries") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val type = obj.optString("type", "")
                if (type != "folder" && type != "file") continue
                val id = obj.optString("id", "").trim()
                val name = obj.optString("name", "").trim()
                if (id.isBlank() || name.isBlank()) continue
                val isDir = type == "folder"
                val size = obj.optLong("size", 0L)
                val modified = parseIso8601Millis(obj.optString("modified_at", ""))
                add(
                    CloudEntry(
                        accountId = accountId,
                        provider = CloudProvider.BOX,
                        remoteId = id,
                        remotePath = id,
                        parentRemoteId = parentId,
                        name = name,
                        isDirectory = isDir,
                        sizeBytes = if (isDir) 0L else size,
                        lastModified = modified,
                        mimeType = if (isDir) "" else Formatters.guessMimeType(name)
                    )
                )
            }
        }
    }

    fun parsePCloudEntries(
        jsonBody: String,
        accountId: String,
        parentFolderId: String
    ): List<CloudEntry> {
        val root = JSONObject(jsonBody)
        val meta = root.optJSONObject("metadata") ?: return emptyList()
        val arr = meta.optJSONArray("contents") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val isDir = obj.optBoolean("isfolder", false)
                val name = obj.optString("name", "").trim()
                if (name.isBlank()) continue
                val id = if (isDir) {
                    obj.optLong("folderid", 0L).toString()
                } else {
                    obj.optLong("fileid", 0L).toString()
                }
                val path = obj.optString("path", "/$name")
                val size = obj.optLong("size", 0L)
                val modified = parseHttpDateMillis(obj.optString("modified", ""))
                val mime = obj.optString("contenttype", "")
                add(
                    CloudEntry(
                        accountId = accountId,
                        provider = CloudProvider.PCLOUD,
                        remoteId = id,
                        remotePath = path,
                        parentRemoteId = parentFolderId,
                        name = name,
                        isDirectory = isDir,
                        sizeBytes = if (isDir) 0L else size,
                        lastModified = modified,
                        mimeType = if (isDir) "" else mime.ifBlank { Formatters.guessMimeType(name) }
                    )
                )
            }
        }
    }

    fun parseYandexDiskItems(
        jsonBody: String,
        accountId: String,
        parentPath: String
    ): List<CloudEntry> {
        val root = JSONObject(jsonBody)
        val embedded = root.optJSONObject("_embedded") ?: return emptyList()
        val arr = embedded.optJSONArray("items") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val type = obj.optString("type", "")
                if (type != "dir" && type != "file") continue
                val name = obj.optString("name", "").trim()
                val path = obj.optString("path", "").trim()
                if (name.isBlank() || path.isBlank()) continue
                val isDir = type == "dir"
                val size = obj.optLong("size", 0L)
                val modified = parseIso8601Millis(obj.optString("modified", ""))
                val mime = obj.optString("mime_type", "")
                val dlUrl = obj.optString("file", "")
                add(
                    CloudEntry(
                        accountId = accountId,
                        provider = CloudProvider.YANDEX_DISK,
                        remoteId = path,
                        remotePath = path,
                        parentRemoteId = parentPath,
                        name = name,
                        isDirectory = isDir,
                        sizeBytes = if (isDir) 0L else size,
                        lastModified = modified,
                        mimeType = if (isDir) "" else mime.ifBlank { Formatters.guessMimeType(name) },
                        downloadUrl = dlUrl
                    )
                )
            }
        }
    }

    fun parseWebDavPropfindXml(
        xml: String,
        endpointUrl: String,
        currentRelPath: String,
        accountId: String,
        provider: CloudProvider
    ): List<CloudEntry> {
        val basePath = runCatching { URI(endpointUrl).rawPath.orEmpty().trimEnd('/') }.getOrDefault("")
        val normCurrent = normalizeRelativeWebDavPath(currentRelPath)
        val expectedSelf = (basePath + normCurrent).trimEnd('/')

        val responseRegex = Regex(
            "<(?:[a-zA-Z0-9_-]+:)?response\\b[^>]*>([\\s\\S]*?)</(?:[a-zA-Z0-9_-]+:)?response>",
            RegexOption.IGNORE_CASE
        )
        val hrefRegex = Regex(
            "<(?:[a-zA-Z0-9_-]+:)?href\\b[^>]*>([\\s\\S]*?)</(?:[a-zA-Z0-9_-]+:)?href>",
            RegexOption.IGNORE_CASE
        )
        val lengthRegex = Regex(
            "<(?:[a-zA-Z0-9_-]+:)?getcontentlength\\b[^>]*>(\\d+)</(?:[a-zA-Z0-9_-]+:)?getcontentlength>",
            RegexOption.IGNORE_CASE
        )
        val lastModRegex = Regex(
            "<(?:[a-zA-Z0-9_-]+:)?getlastmodified\\b[^>]*>([^<]+)</(?:[a-zA-Z0-9_-]+:)?getlastmodified>",
            RegexOption.IGNORE_CASE
        )
        val contentTypeRegex = Regex(
            "<(?:[a-zA-Z0-9_-]+:)?getcontenttype\\b[^>]*>([^<]+)</(?:[a-zA-Z0-9_-]+:)?getcontenttype>",
            RegexOption.IGNORE_CASE
        )
        val collectionRegex = Regex(
            "<(?:[a-zA-Z0-9_-]+:)?collection\\b",
            RegexOption.IGNORE_CASE
        )

        val entries = mutableListOf<CloudEntry>()
        val seen = HashSet<String>()
        responseRegex.findAll(xml).forEach { match ->
            val block = match.groupValues[1]
            val rawHref = hrefRegex.find(block)?.groupValues?.get(1)?.trim() ?: return@forEach
            val hrefPath = runCatching {
                if (rawHref.startsWith("http://", ignoreCase = true) || rawHref.startsWith("https://", ignoreCase = true)) {
                    URI(rawHref).rawPath.orEmpty()
                } else {
                    rawHref
                }
            }.getOrDefault(rawHref)

            val decodedFull = decodePathSegments(hrefPath)
            val trimmedFull = decodedFull.trimEnd('/')
            if (trimmedFull.equals(expectedSelf, ignoreCase = true) ||
                (expectedSelf.isEmpty() && trimmedFull.isEmpty())
            ) {
                return@forEach
            }

            val relPath = if (basePath.isNotEmpty() && decodedFull.startsWith(basePath)) {
                normalizeRelativeWebDavPath(decodedFull.removePrefix(basePath))
            } else {
                normalizeRelativeWebDavPath(decodedFull)
            }
            if (relPath == normCurrent) return@forEach

            val name = relPath.trimEnd('/').substringAfterLast('/')
            if (name.isBlank() || name == "." || name == "..") return@forEach
            if (!seen.add(relPath)) return@forEach

            val isDir = collectionRegex.containsMatchIn(block) || rawHref.endsWith("/")
            val size = lengthRegex.find(block)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            val mod = lastModRegex.find(block)?.groupValues?.get(1)?.trim()?.let { parseHttpDateMillis(it) } ?: 0L
            val mime = contentTypeRegex.find(block)?.groupValues?.get(1)?.trim().orEmpty()
            entries.add(
                CloudEntry(
                    accountId = accountId,
                    provider = provider,
                    remoteId = relPath,
                    remotePath = relPath,
                    parentRemoteId = normCurrent,
                    name = name,
                    isDirectory = isDir,
                    sizeBytes = if (isDir) 0L else size,
                    lastModified = mod,
                    mimeType = if (isDir) "" else mime.ifBlank { Formatters.guessMimeType(name) }
                )
            )
        }
        return entries
    }

    fun normalizeRelativeWebDavPath(raw: String): String {
        val cleaned = raw.trim().replace('\\', '/')
        if (cleaned.isEmpty() || cleaned == "/") return "/"
        val withLead = if (cleaned.startsWith("/")) cleaned else "/$cleaned"
        return withLead.replace(Regex("/+"), "/").trimEnd('/').ifEmpty { "/" }
    }

    private fun decodePathSegments(rawPath: String): String = runCatching {
        URLDecoder.decode(rawPath.replace("+", "%2B"), "UTF-8")
    }.getOrDefault(rawPath)

    fun parseIso8601Millis(raw: String): Long {
        if (raw.isBlank()) return 0L
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX"
        )
        for (p in patterns) {
            runCatching {
                val sdf = SimpleDateFormat(p, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                sdf.parse(raw)?.time
            }.getOrNull()?.let { return it }
        }
        return 0L
    }

    fun parseHttpDateMillis(raw: String): Long {
        if (raw.isBlank()) return 0L
        val patterns = listOf(
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "EEE, dd-MMM-yy HH:mm:ss zzz"
        )
        for (p in patterns) {
            runCatching {
                SimpleDateFormat(p, Locale.US).parse(raw)?.time
            }.getOrNull()?.let { return it }
        }
        return parseIso8601Millis(raw)
    }
}
