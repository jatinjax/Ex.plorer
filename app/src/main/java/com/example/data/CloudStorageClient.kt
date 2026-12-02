package com.example.data

import android.content.Context
import android.util.Base64
import com.example.model.CloudAccount
import com.example.model.CloudAuthType
import com.example.model.CloudEntry
import com.example.model.CloudProvider
import com.example.model.NodeRef
import com.example.util.Formatters
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

class CloudStorageClient(
    private val context: Context,
    private val repo: CloudAccountsRepository,
    private val safHelper: SafHelper
) {
    private data class CachedFolder(
        val entries: List<CloudEntry>,
        val fetchedAtMs: Long
    )

    private val folderCache = ConcurrentHashMap<String, CachedFolder>()
    private val lastErrors = ConcurrentHashMap<String, String>()

    fun getLastError(accountId: String): String? = lastErrors[accountId]

    fun invalidateFolder(accountId: String, folderId: String) {
        folderCache.remove("$accountId::$folderId")
    }

    fun invalidateAccount(accountId: String) {
        val prefix = "$accountId::"
        folderCache.keys.filter { it.startsWith(prefix) }.forEach { folderCache.remove(it) }
        lastErrors.remove(accountId)
    }

    fun invalidateAll() {
        folderCache.clear()
        lastErrors.clear()
    }

    fun testWebDavConnection(
        endpointUrl: String,
        username: String,
        password: String,
        allowLocalHttp: Boolean = false
    ): Result<Int> = runCatching {
        val validUrl = CloudOAuthHelper.validateWebDavUrl(endpointUrl, allowLocalHttp).getOrThrow()
        val tempAccount = CloudAccount(
            id = "test_webdav",
            provider = CloudProvider.NEXTCLOUD_WEBDAV,
            authType = CloudAuthType.WEBDAV,
            displayName = "WebDAV",
            endpointUrl = validUrl,
            username = username.trim(),
            password = password
        )
        val items = webDavList(tempAccount, "/")
        items.size
    }

    fun listFolder(
        accountId: String,
        folderIdOrPath: String,
        forceRefresh: Boolean = false
    ): Result<List<CloudEntry>> {
        val rawAccount = repo.getAccountById(accountId)
            ?: return Result.failure(IllegalStateException("Cloud account not found"))
        val effectiveFolder = folderIdOrPath.ifBlank {
            if (rawAccount.authType == CloudAuthType.SAF_PROVIDER) rawAccount.safRootDocId else rawAccount.rootRemoteId
        }
        val cacheKey = "$accountId::$effectiveFolder"
        if (!forceRefresh) {
            folderCache[cacheKey]?.let { cached ->
                if (System.currentTimeMillis() - cached.fetchedAtMs < CACHE_TTL_MS) {
                    return Result.success(cached.entries)
                }
            }
        }

        val account = CloudOAuthHelper.refreshAccessTokenIfNeeded(rawAccount, repo)
        val result = runCatching {
            when (account.authType) {
                CloudAuthType.SAF_PROVIDER -> listSafCloudFolder(account, effectiveFolder)
                CloudAuthType.WEBDAV -> webDavList(account, effectiveFolder)
                CloudAuthType.OAUTH2 -> when (account.provider) {
                    CloudProvider.GOOGLE_DRIVE -> googleDriveList(account, effectiveFolder)
                    CloudProvider.ONEDRIVE -> oneDriveList(account, effectiveFolder)
                    CloudProvider.DROPBOX -> dropboxList(account, effectiveFolder)
                    CloudProvider.BOX -> boxList(account, effectiveFolder)
                    CloudProvider.PCLOUD -> pCloudList(account, effectiveFolder)
                    CloudProvider.YANDEX_DISK -> yandexDiskList(account, effectiveFolder)
                    else -> webDavList(account, effectiveFolder)
                }
            }
        }
        result.onSuccess { entries ->
            folderCache[cacheKey] = CachedFolder(entries, System.currentTimeMillis())
            lastErrors.remove(accountId)
        }.onFailure { err ->
            lastErrors[accountId] = err.message ?: "Unable to connect to ${account.provider.displayName}"
        }
        return result
    }

    fun openDownloadStream(item: NodeRef.CloudItem): InputStream? {
        if (item.isDirectory) return null
        val account = repo.getAccountById(item.accountId) ?: return null
        if (account.authType == CloudAuthType.SAF_PROVIDER && item.safTreeUri.isNotBlank() && item.safDocId.isNotBlank()) {
            return safHelper.openInputStream(item.safTreeUri, item.safDocId)
        }
        val previewDir = File(context.cacheDir, "cloud_preview").apply { mkdirs() }
        val safeName = CloudOAuthHelper.sanitizeCloudName(item.displayName, "cloud_preview_file")
        val cacheFile = File(previewDir, "${item.accountId.take(10)}_${item.remoteId.hashCode()}_$safeName")
        val canonicalDir = runCatching { previewDir.canonicalFile }.getOrDefault(previewDir)
        val canonicalFile = runCatching { cacheFile.canonicalFile }.getOrDefault(cacheFile)
        if (!canonicalFile.path.startsWith(canonicalDir.path + File.separator)) return null

        val ok = downloadToFile(item, cacheFile)
        return if (ok && cacheFile.exists()) runCatching { FileInputStream(cacheFile) }.getOrNull() else null
    }

    fun downloadToFile(item: NodeRef.CloudItem, destFile: File): Boolean {
        if (item.isDirectory) return false
        val rawAccount = repo.getAccountById(item.accountId) ?: return false
        val account = CloudOAuthHelper.refreshAccessTokenIfNeeded(rawAccount, repo)
        return runCatching {
            when (account.authType) {
                CloudAuthType.SAF_PROVIDER -> {
                    safHelper.openInputStream(item.safTreeUri, item.safDocId)?.use { inp ->
                        FileOutputStream(destFile).use { out -> inp.copyTo(out) }
                        true
                    } ?: false
                }
                CloudAuthType.WEBDAV -> webDavDownload(account, item.remotePath, destFile)
                CloudAuthType.OAUTH2 -> when (account.provider) {
                    CloudProvider.GOOGLE_DRIVE -> googleDriveDownload(account, item, destFile)
                    CloudProvider.ONEDRIVE -> oneDriveDownload(account, item, destFile)
                    CloudProvider.DROPBOX -> dropboxDownload(account, item, destFile)
                    CloudProvider.BOX -> boxDownload(account, item, destFile)
                    CloudProvider.PCLOUD -> pCloudDownload(account, item, destFile)
                    CloudProvider.YANDEX_DISK -> yandexDiskDownload(account, item, destFile)
                    else -> webDavDownload(account, item.remotePath, destFile)
                }
            }
        }.getOrDefault(false)
    }

    fun uploadFile(
        accountId: String,
        parentFolderIdOrPath: String,
        fileName: String,
        mimeType: String,
        input: InputStream,
        sizeBytes: Long
    ): Boolean {
        val rawAccount = repo.getAccountById(accountId) ?: return false
        val account = CloudOAuthHelper.refreshAccessTokenIfNeeded(rawAccount, repo)
        val safeName = CloudOAuthHelper.sanitizeCloudName(fileName)
        val parent = parentFolderIdOrPath.ifBlank {
            if (account.authType == CloudAuthType.SAF_PROVIDER) account.safRootDocId else account.rootRemoteId
        }
        val ok = runCatching {
            when (account.authType) {
                CloudAuthType.SAF_PROVIDER -> {
                    val created = safHelper.createFile(account.safTreeUri, parent, safeName, mimeType.ifBlank { Formatters.guessMimeType(safeName) })
                        ?: return@runCatching false
                    safHelper.openOutputStream(created.treeUri, created.documentId)?.use { out ->
                        input.copyTo(out)
                    } != null
                }
                CloudAuthType.WEBDAV -> webDavUpload(account, parent, safeName, input)
                CloudAuthType.OAUTH2 -> when (account.provider) {
                    CloudProvider.GOOGLE_DRIVE -> googleDriveUpload(account, parent, safeName, mimeType, input)
                    CloudProvider.ONEDRIVE -> oneDriveUpload(account, parent, safeName, input)
                    CloudProvider.DROPBOX -> dropboxUpload(account, parent, safeName, input)
                    CloudProvider.BOX -> boxUpload(account, parent, safeName, input)
                    CloudProvider.YANDEX_DISK -> yandexDiskUpload(account, parent, safeName, input)
                    CloudProvider.PCLOUD -> pCloudUpload(account, parent, safeName, input)
                    else -> webDavUpload(account, parent, safeName, input)
                }
            }
        }.getOrDefault(false)
        if (ok) invalidateFolder(accountId, parent)
        return ok
    }

    fun createFolder(accountId: String, parentFolderIdOrPath: String, folderName: String): Boolean {
        val rawAccount = repo.getAccountById(accountId) ?: return false
        val account = CloudOAuthHelper.refreshAccessTokenIfNeeded(rawAccount, repo)
        val safeName = CloudOAuthHelper.sanitizeCloudName(folderName, "")
        if (safeName.isBlank()) return false
        val parent = parentFolderIdOrPath.ifBlank {
            if (account.authType == CloudAuthType.SAF_PROVIDER) account.safRootDocId else account.rootRemoteId
        }
        val ok = runCatching {
            when (account.authType) {
                CloudAuthType.SAF_PROVIDER -> safHelper.createDirectory(account.safTreeUri, parent, safeName) != null
                CloudAuthType.WEBDAV -> webDavMkcol(account, joinUnixPath(parent, safeName))
                CloudAuthType.OAUTH2 -> when (account.provider) {
                    CloudProvider.GOOGLE_DRIVE -> googleDriveCreateFolder(account, parent, safeName)
                    CloudProvider.ONEDRIVE -> oneDriveCreateFolder(account, parent, safeName)
                    CloudProvider.DROPBOX -> dropboxCreateFolder(account, joinUnixPath(parent, safeName))
                    CloudProvider.BOX -> boxCreateFolder(account, parent, safeName)
                    CloudProvider.PCLOUD -> pCloudCreateFolder(account, parent, safeName)
                    CloudProvider.YANDEX_DISK -> yandexDiskCreateFolder(account, joinYandexPath(parent, safeName))
                    else -> webDavMkcol(account, joinUnixPath(parent, safeName))
                }
            }
        }.getOrDefault(false)
        if (ok) invalidateFolder(accountId, parent)
        return ok
    }

    fun renameItem(item: NodeRef.CloudItem, newName: String): Boolean {
        val rawAccount = repo.getAccountById(item.accountId) ?: return false
        val account = CloudOAuthHelper.refreshAccessTokenIfNeeded(rawAccount, repo)
        val safeName = CloudOAuthHelper.sanitizeCloudName(newName, "")
        if (safeName.isBlank()) return false
        val ok = runCatching {
            when (account.authType) {
                CloudAuthType.SAF_PROVIDER -> safHelper.renameDocument(item.safTreeUri, item.safDocId, safeName)
                CloudAuthType.WEBDAV -> webDavMove(account, item.remotePath, safeName)
                CloudAuthType.OAUTH2 -> when (account.provider) {
                    CloudProvider.GOOGLE_DRIVE -> googleDriveRename(account, item.remoteId, safeName)
                    CloudProvider.ONEDRIVE -> oneDriveRename(account, item.remoteId, safeName)
                    CloudProvider.DROPBOX -> dropboxRename(account, item.remotePath, safeName)
                    CloudProvider.BOX -> boxRename(account, item.remoteId, item.isDirectory, safeName)
                    CloudProvider.PCLOUD -> pCloudRename(account, item.remoteId, item.isDirectory, safeName)
                    CloudProvider.YANDEX_DISK -> yandexDiskRename(account, item.remotePath, safeName)
                    else -> webDavMove(account, item.remotePath, safeName)
                }
            }
        }.getOrDefault(false)
        if (ok) invalidateAccount(item.accountId)
        return ok
    }

    fun deleteItem(item: NodeRef.CloudItem): Boolean {
        val rawAccount = repo.getAccountById(item.accountId) ?: return false
        val account = CloudOAuthHelper.refreshAccessTokenIfNeeded(rawAccount, repo)
        val ok = runCatching {
            when (account.authType) {
                CloudAuthType.SAF_PROVIDER -> safHelper.deleteDocument(item.safTreeUri, item.safDocId)
                CloudAuthType.WEBDAV -> webDavDelete(account, item.remotePath)
                CloudAuthType.OAUTH2 -> when (account.provider) {
                    CloudProvider.GOOGLE_DRIVE -> googleDriveDelete(account, item.remoteId)
                    CloudProvider.ONEDRIVE -> oneDriveDelete(account, item.remoteId)
                    CloudProvider.DROPBOX -> dropboxDelete(account, item.remotePath)
                    CloudProvider.BOX -> boxDelete(account, item.remoteId, item.isDirectory)
                    CloudProvider.PCLOUD -> pCloudDelete(account, item.remoteId, item.isDirectory)
                    CloudProvider.YANDEX_DISK -> yandexDiskDelete(account, item.remotePath)
                    else -> webDavDelete(account, item.remotePath)
                }
            }
        }.getOrDefault(false)
        if (ok) invalidateAccount(item.accountId)
        return ok
    }

    // ==================== SAF CLOUD PROVIDER ====================

    private fun listSafCloudFolder(account: CloudAccount, docId: String): List<CloudEntry> {
        val targetDocId = docId.ifBlank { account.safRootDocId }
        return safHelper.listChildren(account.safTreeUri, targetDocId).map { doc ->
            CloudEntry(
                accountId = account.id,
                provider = account.provider,
                remoteId = doc.documentId,
                remotePath = doc.documentId,
                parentRemoteId = targetDocId,
                name = doc.name,
                isDirectory = doc.isDirectory,
                sizeBytes = doc.sizeBytes,
                lastModified = doc.lastModified,
                mimeType = doc.mimeType,
                safTreeUri = doc.treeUri,
                safDocId = doc.documentId
            )
        }
    }

    // ==================== GOOGLE DRIVE API v3 ====================

    private fun googleDriveList(account: CloudAccount, folderId: String): List<CloudEntry> {
        val q = "'${folderId.replace("'", "\\'")}' in parents and trashed = false"
        val fields = "files(id,name,mimeType,size,modifiedTime)"
        val url = "https://www.googleapis.com/drive/v3/files?q=${enc(q)}&fields=${enc(fields)}&pageSize=200&orderBy=folder,name_natural"
        val body = httpGetString(url, "Bearer ${account.accessToken}")
        return CloudResponseParsers.parseGoogleDriveFiles(body, account.id, folderId)
    }

    private fun googleDriveDownload(account: CloudAccount, item: NodeRef.CloudItem, destFile: File): Boolean {
        val exportMime = when (item.mimeType) {
            CloudResponseParsers.GOOGLE_DOC_MIME -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            CloudResponseParsers.GOOGLE_SHEET_MIME -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            CloudResponseParsers.GOOGLE_SLIDE_MIME -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            else -> null
        }
        val url = if (exportMime != null) {
            "https://www.googleapis.com/drive/v3/files/${enc(item.remoteId)}/export?mimeType=${enc(exportMime)}"
        } else {
            "https://www.googleapis.com/drive/v3/files/${enc(item.remoteId)}?alt=media"
        }
        return httpDownload(url, mapOf("Authorization" to "Bearer ${account.accessToken}"), destFile)
    }

    private fun googleDriveUpload(
        account: CloudAccount,
        parentId: String,
        name: String,
        mimeType: String,
        input: InputStream
    ): Boolean {
        val boundary = "xplorer_boundary_${System.nanoTime()}"
        val metaJson = JSONObject().apply {
            put("name", name)
            put("parents", JSONArray().put(parentId))
        }.toString()
        val conn = openConn("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart", "POST").apply {
            doOutput = true
            setRequestProperty("Authorization", "Bearer ${account.accessToken}")
            setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
        }
        return try {
            conn.outputStream.use { out ->
                out.write("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$metaJson\r\n".toByteArray(Charsets.UTF_8))
                out.write("--$boundary\r\nContent-Type: ${mimeType.ifBlank { "application/octet-stream" }}\r\n\r\n".toByteArray(Charsets.UTF_8))
                input.copyTo(out)
                out.write("\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8))
            }
            conn.responseCode in 200..299
        } finally {
            conn.disconnect()
        }
    }

    private fun googleDriveCreateFolder(account: CloudAccount, parentId: String, name: String): Boolean {
        val body = JSONObject().apply {
            put("name", name)
            put("mimeType", CloudResponseParsers.GOOGLE_FOLDER_MIME)
            put("parents", JSONArray().put(parentId))
        }.toString()
        return httpSendJson("https://www.googleapis.com/drive/v3/files", "POST", "Bearer ${account.accessToken}", body)
    }

    private fun googleDriveRename(account: CloudAccount, fileId: String, newName: String): Boolean {
        val body = JSONObject().put("name", newName).toString()
        return httpSendJson("https://www.googleapis.com/drive/v3/files/${enc(fileId)}", "PATCH", "Bearer ${account.accessToken}", body)
    }

    private fun googleDriveDelete(account: CloudAccount, fileId: String): Boolean {
        return httpDelete("https://www.googleapis.com/drive/v3/files/${enc(fileId)}", "Bearer ${account.accessToken}")
    }

    // ==================== ONEDRIVE (MICROSOFT GRAPH v1.0) ====================

    private fun oneDriveList(account: CloudAccount, folderId: String): List<CloudEntry> {
        val url = if (folderId == "root" || folderId.isBlank()) {
            "https://graph.microsoft.com/v1.0/me/drive/root/children?\$top=200"
        } else {
            "https://graph.microsoft.com/v1.0/me/drive/items/${enc(folderId)}/children?\$top=200"
        }
        val body = httpGetString(url, "Bearer ${account.accessToken}")
        return CloudResponseParsers.parseOneDriveItems(body, account.id, folderId)
    }

    private fun oneDriveDownload(account: CloudAccount, item: NodeRef.CloudItem, destFile: File): Boolean {
        val url = item.downloadUrl.ifBlank {
            "https://graph.microsoft.com/v1.0/me/drive/items/${enc(item.remoteId)}/content"
        }
        val headers = if (item.downloadUrl.isNotBlank()) emptyMap() else mapOf("Authorization" to "Bearer ${account.accessToken}")
        return httpDownload(url, headers, destFile)
    }

    private fun oneDriveUpload(account: CloudAccount, parentId: String, name: String, input: InputStream): Boolean {
        val encName = encPathSegment(name)
        val url = if (parentId == "root" || parentId.isBlank()) {
            "https://graph.microsoft.com/v1.0/me/drive/root:/$encName:/content"
        } else {
            "https://graph.microsoft.com/v1.0/me/drive/items/${enc(parentId)}:/$encName:/content"
        }
        return httpPutStream(url, mapOf("Authorization" to "Bearer ${account.accessToken}"), input)
    }

    private fun oneDriveCreateFolder(account: CloudAccount, parentId: String, name: String): Boolean {
        val url = if (parentId == "root" || parentId.isBlank()) {
            "https://graph.microsoft.com/v1.0/me/drive/root/children"
        } else {
            "https://graph.microsoft.com/v1.0/me/drive/items/${enc(parentId)}/children"
        }
        val body = JSONObject().apply {
            put("name", name)
            put("folder", JSONObject())
            put("@microsoft.graph.conflictBehavior", "rename")
        }.toString()
        return httpSendJson(url, "POST", "Bearer ${account.accessToken}", body)
    }

    private fun oneDriveRename(account: CloudAccount, itemId: String, newName: String): Boolean {
        val body = JSONObject().put("name", newName).toString()
        return httpSendJson("https://graph.microsoft.com/v1.0/me/drive/items/${enc(itemId)}", "PATCH", "Bearer ${account.accessToken}", body)
    }

    private fun oneDriveDelete(account: CloudAccount, itemId: String): Boolean {
        return httpDelete("https://graph.microsoft.com/v1.0/me/drive/items/${enc(itemId)}", "Bearer ${account.accessToken}")
    }

    // ==================== DROPBOX API v2 ====================

    private fun dropboxList(account: CloudAccount, folderPath: String): List<CloudEntry> {
        val normalized = if (folderPath == "/") "" else folderPath
        val body = JSONObject().apply {
            put("path", normalized)
            put("limit", 200)
        }.toString()
        val resp = httpPostJsonForString("https://api.dropboxapi.com/2/files/list_folder", "Bearer ${account.accessToken}", body)
        return CloudResponseParsers.parseDropboxEntries(resp, account.id, normalized)
    }

    private fun dropboxDownload(account: CloudAccount, item: NodeRef.CloudItem, destFile: File): Boolean {
        val arg = JSONObject().put("path", item.remotePath).toString()
        return httpDownload(
            url = "https://content.dropboxapi.com/2/files/download",
            headers = mapOf(
                "Authorization" to "Bearer ${account.accessToken}",
                "Dropbox-API-Arg" to arg
            ),
            destFile = destFile,
            method = "POST"
        )
    }

    private fun dropboxUpload(account: CloudAccount, parentPath: String, name: String, input: InputStream): Boolean {
        val targetPath = joinUnixPath(parentPath, name)
        val arg = JSONObject().apply {
            put("path", targetPath)
            put("mode", "add")
            put("autorename", true)
        }.toString()
        val conn = openConn("https://content.dropboxapi.com/2/files/upload", "POST").apply {
            doOutput = true
            setRequestProperty("Authorization", "Bearer ${account.accessToken}")
            setRequestProperty("Dropbox-API-Arg", arg)
            setRequestProperty("Content-Type", "application/octet-stream")
        }
        return try {
            conn.outputStream.use { input.copyTo(it) }
            conn.responseCode in 200..299
        } finally {
            conn.disconnect()
        }
    }

    private fun dropboxCreateFolder(account: CloudAccount, fullPath: String): Boolean {
        val body = JSONObject().put("path", fullPath).put("autorename", false).toString()
        return httpSendJson("https://api.dropboxapi.com/2/files/create_folder_v2", "POST", "Bearer ${account.accessToken}", body)
    }

    private fun dropboxRename(account: CloudAccount, oldPath: String, newName: String): Boolean {
        val parent = oldPath.substringBeforeLast('/', "")
        val newPath = joinUnixPath(parent, newName)
        val body = JSONObject().put("from_path", oldPath).put("to_path", newPath).toString()
        return httpSendJson("https://api.dropboxapi.com/2/files/move_v2", "POST", "Bearer ${account.accessToken}", body)
    }

    private fun dropboxDelete(account: CloudAccount, path: String): Boolean {
        val body = JSONObject().put("path", path).toString()
        return httpSendJson("https://api.dropboxapi.com/2/files/delete_v2", "POST", "Bearer ${account.accessToken}", body)
    }

    // ==================== BOX API v2.0 ====================

    private fun boxList(account: CloudAccount, folderId: String): List<CloudEntry> {
        val id = folderId.ifBlank { "0" }
        val url = "https://api.box.com/2.0/folders/${enc(id)}/items?fields=id,type,name,size,modified_at&limit=200"
        val body = httpGetString(url, "Bearer ${account.accessToken}")
        return CloudResponseParsers.parseBoxItems(body, account.id, id)
    }

    private fun boxDownload(account: CloudAccount, item: NodeRef.CloudItem, destFile: File): Boolean {
        val url = "https://api.box.com/2.0/files/${enc(item.remoteId)}/content"
        return httpDownload(url, mapOf("Authorization" to "Bearer ${account.accessToken}"), destFile)
    }

    private fun boxUpload(account: CloudAccount, parentId: String, name: String, input: InputStream): Boolean {
        val boundary = "xplorer_box_${System.nanoTime()}"
        val attrs = JSONObject().apply {
            put("name", name)
            put("parent", JSONObject().put("id", parentId.ifBlank { "0" }))
        }.toString()
        val conn = openConn("https://upload.box.com/api/2.0/files/content", "POST").apply {
            doOutput = true
            setRequestProperty("Authorization", "Bearer ${account.accessToken}")
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        }
        return try {
            conn.outputStream.use { out ->
                out.write("--$boundary\r\nContent-Disposition: form-data; name=\"attributes\"\r\n\r\n$attrs\r\n".toByteArray(Charsets.UTF_8))
                out.write("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$name\"\r\nContent-Type: application/octet-stream\r\n\r\n".toByteArray(Charsets.UTF_8))
                input.copyTo(out)
                out.write("\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8))
            }
            conn.responseCode in 200..299
        } finally {
            conn.disconnect()
        }
    }

    private fun boxCreateFolder(account: CloudAccount, parentId: String, name: String): Boolean {
        val body = JSONObject().apply {
            put("name", name)
            put("parent", JSONObject().put("id", parentId.ifBlank { "0" }))
        }.toString()
        return httpSendJson("https://api.box.com/2.0/folders", "POST", "Bearer ${account.accessToken}", body)
    }

    private fun boxRename(account: CloudAccount, id: String, isDir: Boolean, newName: String): Boolean {
        val segment = if (isDir) "folders" else "files"
        val body = JSONObject().put("name", newName).toString()
        return httpSendJson("https://api.box.com/2.0/$segment/${enc(id)}", "PUT", "Bearer ${account.accessToken}", body)
    }

    private fun boxDelete(account: CloudAccount, id: String, isDir: Boolean): Boolean {
        val url = if (isDir) "https://api.box.com/2.0/folders/${enc(id)}?recursive=true" else "https://api.box.com/2.0/files/${enc(id)}"
        return httpDelete(url, "Bearer ${account.accessToken}")
    }

    // ==================== PCLOUD REST API (US & EU) ====================

    private fun pCloudBase(account: CloudAccount): String = account.endpointUrl.ifBlank { "https://api.pcloud.com" }

    private fun pCloudList(account: CloudAccount, folderId: String): List<CloudEntry> {
        val id = folderId.ifBlank { "0" }
        val url = "${pCloudBase(account)}/listfolder?folderid=${enc(id)}"
        val body = httpGetString(url, "Bearer ${account.accessToken}")
        return CloudResponseParsers.parsePCloudEntries(body, account.id, id)
    }

    private fun pCloudDownload(account: CloudAccount, item: NodeRef.CloudItem, destFile: File): Boolean {
        val linkJson = JSONObject(httpGetString("${pCloudBase(account)}/getfilelink?fileid=${enc(item.remoteId)}", "Bearer ${account.accessToken}"))
        val hosts = linkJson.optJSONArray("hosts") ?: return false
        val path = linkJson.optString("path", "")
        if (hosts.length() == 0 || path.isBlank()) return false
        val dlUrl = "https://${hosts.getString(0)}$path"
        return httpDownload(dlUrl, emptyMap(), destFile)
    }

    private fun pCloudUpload(account: CloudAccount, parentId: String, name: String, input: InputStream): Boolean {
        val boundary = "xplorer_pcloud_${System.nanoTime()}"
        val url = "${pCloudBase(account)}/uploadfile?folderid=${enc(parentId.ifBlank { "0" })}&filename=${enc(name)}"
        val conn = openConn(url, "POST").apply {
            doOutput = true
            setRequestProperty("Authorization", "Bearer ${account.accessToken}")
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        }
        return try {
            conn.outputStream.use { out ->
                out.write("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$name\"\r\nContent-Type: application/octet-stream\r\n\r\n".toByteArray(Charsets.UTF_8))
                input.copyTo(out)
                out.write("\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8))
            }
            conn.responseCode in 200..299
        } finally {
            conn.disconnect()
        }
    }

    private fun pCloudCreateFolder(account: CloudAccount, parentId: String, name: String): Boolean {
        val url = "${pCloudBase(account)}/createfolder?folderid=${enc(parentId.ifBlank { "0" })}&name=${enc(name)}"
        val json = JSONObject(httpGetString(url, "Bearer ${account.accessToken}"))
        return json.optInt("result", -1) == 0
    }

    private fun pCloudRename(account: CloudAccount, id: String, isDir: Boolean, newName: String): Boolean {
        val url = if (isDir) {
            "${pCloudBase(account)}/renamefolder?folderid=${enc(id)}&toname=${enc(newName)}"
        } else {
            "${pCloudBase(account)}/renamefile?fileid=${enc(id)}&toname=${enc(newName)}"
        }
        val json = JSONObject(httpGetString(url, "Bearer ${account.accessToken}"))
        return json.optInt("result", -1) == 0
    }

    private fun pCloudDelete(account: CloudAccount, id: String, isDir: Boolean): Boolean {
        val url = if (isDir) {
            "${pCloudBase(account)}/deletefolderrecursive?folderid=${enc(id)}"
        } else {
            "${pCloudBase(account)}/deletefile?fileid=${enc(id)}"
        }
        val json = JSONObject(httpGetString(url, "Bearer ${account.accessToken}"))
        return json.optInt("result", -1) == 0
    }

    // ==================== YANDEX DISK REST API v1 ====================

    private fun yandexDiskList(account: CloudAccount, path: String): List<CloudEntry> {
        val norm = path.ifBlank { "disk:/" }
        val url = "https://cloud-api.yandex.net/v1/disk/resources?path=${enc(norm)}&limit=200"
        val body = httpGetString(url, "OAuth ${account.accessToken}")
        return CloudResponseParsers.parseYandexDiskItems(body, account.id, norm)
    }

    private fun yandexDiskDownload(account: CloudAccount, item: NodeRef.CloudItem, destFile: File): Boolean {
        val href = item.downloadUrl.ifBlank {
            val json = JSONObject(
                httpGetString(
                    "https://cloud-api.yandex.net/v1/disk/resources/download?path=${enc(item.remotePath)}",
                    "OAuth ${account.accessToken}"
                )
            )
            json.optString("href", "")
        }
        if (href.isBlank()) return false
        return httpDownload(href, emptyMap(), destFile)
    }

    private fun yandexDiskUpload(account: CloudAccount, parentPath: String, name: String, input: InputStream): Boolean {
        val target = joinYandexPath(parentPath, name)
        val json = JSONObject(
            httpGetString(
                "https://cloud-api.yandex.net/v1/disk/resources/upload?path=${enc(target)}&overwrite=true",
                "OAuth ${account.accessToken}"
            )
        )
        val href = json.optString("href", "")
        if (href.isBlank()) return false
        return httpPutStream(href, emptyMap(), input)
    }

    private fun yandexDiskCreateFolder(account: CloudAccount, fullPath: String): Boolean {
        val conn = openConn("https://cloud-api.yandex.net/v1/disk/resources?path=${enc(fullPath)}", "PUT").apply {
            setRequestProperty("Authorization", "OAuth ${account.accessToken}")
        }
        return try {
            conn.responseCode in 200..299
        } finally {
            conn.disconnect()
        }
    }

    private fun yandexDiskRename(account: CloudAccount, oldPath: String, newName: String): Boolean {
        val parent = oldPath.substringBeforeLast('/', "disk:")
        val newPath = joinYandexPath(parent, newName)
        val conn = openConn(
            "https://cloud-api.yandex.net/v1/disk/resources/move?from=${enc(oldPath)}&path=${enc(newPath)}",
            "POST"
        ).apply {
            setRequestProperty("Authorization", "OAuth ${account.accessToken}")
        }
        return try {
            conn.responseCode in 200..299
        } finally {
            conn.disconnect()
        }
    }

    private fun yandexDiskDelete(account: CloudAccount, path: String): Boolean {
        return httpDelete("https://cloud-api.yandex.net/v1/disk/resources?path=${enc(path)}", "OAuth ${account.accessToken}")
    }

    // ==================== WEBDAV (NEXTCLOUD, OWNCLOUD, KOOFR, JIOCLOUD GATEWAY, ETC.) ====================

    private fun webDavAuthHeader(account: CloudAccount): String? {
        if (account.username.isBlank() && account.password.isBlank()) return null
        val creds = "${account.username}:${account.password}".toByteArray(Charsets.UTF_8)
        return "Basic " + Base64.encodeToString(creds, Base64.NO_WRAP)
    }

    private fun buildWebDavUrl(account: CloudAccount, relPath: String): String {
        val base = account.endpointUrl.trimEnd('/')
        val norm = CloudResponseParsers.normalizeRelativeWebDavPath(relPath)
        if (norm == "/") return "$base/"
        val encoded = norm.split('/').filter { it.isNotEmpty() }.joinToString("/") { encPathSegment(it) }
        return "$base/$encoded"
    }

    private fun webDavList(account: CloudAccount, relPath: String): List<CloudEntry> {
        val urlStr = buildWebDavUrl(account, relPath)
        val propBody = """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getcontentlength/><d:getlastmodified/><d:getcontenttype/></d:prop></d:propfind>"""
            .toByteArray(Charsets.UTF_8)
        val headers = linkedMapOf(
            "Depth" to "1",
            "Content-Type" to "application/xml; charset=utf-8"
        )
        webDavAuthHeader(account)?.let { headers["Authorization"] = it }
        val (code, xml) = sendRawHttpRequest(urlStr, "PROPFIND", headers, propBody)
        if (code !in 200..299 && code != 207) {
            error("WebDAV server returned HTTP $code")
        }
        return CloudResponseParsers.parseWebDavPropfindXml(xml, account.endpointUrl, relPath, account.id, account.provider)
    }

    private fun webDavDownload(account: CloudAccount, relPath: String, destFile: File): Boolean {
        val headers = webDavAuthHeader(account)?.let { mapOf("Authorization" to it) } ?: emptyMap()
        return httpDownload(buildWebDavUrl(account, relPath), headers, destFile)
    }

    private fun webDavUpload(account: CloudAccount, parentRelPath: String, name: String, input: InputStream): Boolean {
        val headers = webDavAuthHeader(account)?.let { mapOf("Authorization" to it) } ?: emptyMap()
        return httpPutStream(buildWebDavUrl(account, joinUnixPath(parentRelPath, name)), headers, input)
    }

    private fun webDavMkcol(account: CloudAccount, relPath: String): Boolean {
        val headers = linkedMapOf<String, String>()
        webDavAuthHeader(account)?.let { headers["Authorization"] = it }
        val (code, _) = sendRawHttpRequest(buildWebDavUrl(account, relPath), "MKCOL", headers, null)
        return code in 200..299
    }

    private fun webDavMove(account: CloudAccount, oldRelPath: String, newName: String): Boolean {
        val parent = oldRelPath.trimEnd('/').substringBeforeLast('/', "")
        val destUrl = buildWebDavUrl(account, joinUnixPath(parent, newName))
        val headers = linkedMapOf(
            "Destination" to destUrl,
            "Overwrite" to "F"
        )
        webDavAuthHeader(account)?.let { headers["Authorization"] = it }
        val (code, _) = sendRawHttpRequest(buildWebDavUrl(account, oldRelPath), "MOVE", headers, null)
        return code in 200..299
    }

    private fun webDavDelete(account: CloudAccount, relPath: String): Boolean {
        val conn = openConn(buildWebDavUrl(account, relPath), "DELETE").apply {
            webDavAuthHeader(account)?.let { setRequestProperty("Authorization", it) }
        }
        return try {
            conn.responseCode in 200..299
        } finally {
            conn.disconnect()
        }
    }

    // ==================== HTTP UTILITIES ====================

    private fun sendRawHttpRequest(
        urlStr: String,
        method: String,
        headers: Map<String, String>,
        body: ByteArray?
    ): Pair<Int, String> {
        val url = URL(urlStr)
        val isHttps = url.protocol.equals("https", ignoreCase = true)
        val port = if (url.port > 0) url.port else if (isHttps) 443 else 80
        val path = buildString {
            append(url.path.ifEmpty { "/" })
            if (!url.query.isNullOrEmpty()) append('?').append(url.query)
        }
        val hostHeader = if ((isHttps && port == 443) || (!isHttps && port == 80)) url.host else "${url.host}:$port"
        val socket: Socket = if (isHttps) SSLSocketFactory.getDefault().createSocket() else Socket()
        return socket.use { sock ->
            sock.connect(InetSocketAddress(url.host, port), 15_000)
            sock.soTimeout = 25_000
            if (sock is SSLSocket) {
                sock.startHandshake()
                val verified = HttpsURLConnection.getDefaultHostnameVerifier().verify(url.host, sock.session)
                if (!verified) error("TLS hostname verification failed for ${url.host}")
            }
            val out = BufferedOutputStream(sock.getOutputStream())
            val req = StringBuilder()
                .append("$method $path HTTP/1.1\r\n")
                .append("Host: $hostHeader\r\n")
                .append("User-Agent: Ex.plorer/1.0\r\n")
                .append("Connection: close\r\n")
            headers.forEach { (k, v) -> req.append("$k: $v\r\n") }
            if (body != null) {
                req.append("Content-Length: ${body.size}\r\n")
            }
            req.append("\r\n")
            out.write(req.toString().toByteArray(Charsets.US_ASCII))
            if (body != null && body.isNotEmpty()) {
                out.write(body)
            }
            out.flush()

            val inp = BufferedInputStream(sock.getInputStream())
            val headerBytes = ByteArrayOutputStream()
            var p3 = 0
            var p2 = 0
            var p1 = 0
            while (true) {
                val b = inp.read()
                if (b == -1) break
                headerBytes.write(b)
                if (p3 == '\r'.code && p2 == '\n'.code && p1 == '\r'.code && b == '\n'.code) break
                p3 = p2
                p2 = p1
                p1 = b
            }
            val headerLines = headerBytes.toString("ISO-8859-1").split("\r\n")
            val statusCode = headerLines.firstOrNull().orEmpty().split(' ').getOrNull(1)?.toIntOrNull() ?: 500
            val respHeaders = mutableMapOf<String, String>()
            for (i in 1 until headerLines.size) {
                val idx = headerLines[i].indexOf(':')
                if (idx > 0) {
                    respHeaders[headerLines[i].substring(0, idx).trim().lowercase(Locale.US)] =
                        headerLines[i].substring(idx + 1).trim()
                }
            }
            val rawBody = inp.readBytes()
            val isChunked = respHeaders["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true
            val decoded = if (isChunked) decodeChunked(rawBody) else rawBody
            statusCode to String(decoded, Charsets.UTF_8)
        }
    }

    private fun decodeChunked(raw: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var pos = 0
        while (pos < raw.size) {
            var crlf = pos
            while (crlf + 1 < raw.size && !(raw[crlf] == '\r'.code.toByte() && raw[crlf + 1] == '\n'.code.toByte())) {
                crlf++
            }
            if (crlf + 1 >= raw.size) break
            val sizeStr = String(raw, pos, crlf - pos, Charsets.US_ASCII).substringBefore(';').trim()
            val chunkSize = sizeStr.toIntOrNull(16) ?: break
            pos = crlf + 2
            if (chunkSize == 0) break
            val len = minOf(chunkSize, raw.size - pos)
            out.write(raw, pos, len)
            pos += len + 2
        }
        return out.toByteArray()
    }

    private fun openConn(urlStr: String, method: String): HttpURLConnection {
        return (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 25_000
            instanceFollowRedirects = true
            requestMethod = method
        }
    }

    private fun httpGetString(url: String, authHeader: String): String {
        val conn = openConn(url, "GET").apply {
            setRequestProperty("Authorization", authHeader)
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val text = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            if (code !in 200..299) error("HTTP $code")
            text
        } finally {
            conn.disconnect()
        }
    }

    private fun httpPostJsonForString(url: String, authHeader: String, jsonBody: String): String {
        val conn = openConn(url, "POST").apply {
            doOutput = true
            setRequestProperty("Authorization", authHeader)
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val text = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            if (code !in 200..299) error("HTTP $code")
            text
        } finally {
            conn.disconnect()
        }
    }

    private fun httpSendJson(url: String, method: String, authHeader: String, jsonBody: String): Boolean {
        if (method.equals("PATCH", ignoreCase = true)) {
            val headers = linkedMapOf(
                "Authorization" to authHeader,
                "Content-Type" to "application/json; charset=UTF-8",
                "Accept" to "application/json"
            )
            val (code, _) = sendRawHttpRequest(url, "PATCH", headers, jsonBody.toByteArray(Charsets.UTF_8))
            return code in 200..299
        }
        val conn = openConn(url, method).apply {
            doOutput = true
            setRequestProperty("Authorization", authHeader)
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }
        return try {
            conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
            conn.responseCode in 200..299
        } finally {
            conn.disconnect()
        }
    }

    private fun httpPutStream(url: String, headers: Map<String, String>, input: InputStream): Boolean {
        val conn = openConn(url, "PUT").apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/octet-stream")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            conn.outputStream.use { input.copyTo(it) }
            conn.responseCode in 200..299
        } finally {
            conn.disconnect()
        }
    }

    private fun httpDelete(url: String, authHeader: String): Boolean {
        val conn = openConn(url, "DELETE").apply {
            setRequestProperty("Authorization", authHeader)
        }
        return try {
            conn.responseCode in 200..299
        } finally {
            conn.disconnect()
        }
    }

    private fun httpDownload(
        url: String,
        headers: Map<String, String>,
        destFile: File,
        method: String = "GET"
    ): Boolean {
        val conn = openConn(url, method).apply {
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            if (conn.responseCode !in 200..299) return false
            BufferedInputStream(conn.inputStream).use { inp ->
                FileOutputStream(destFile).use { out -> inp.copyTo(out) }
            }
            true
        } finally {
            conn.disconnect()
        }
    }

    private fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")
    private fun encPathSegment(v: String): String = URLEncoder.encode(v, "UTF-8").replace("+", "%20")

    private fun joinUnixPath(parent: String, child: String): String {
        val p = parent.trimEnd('/')
        return if (p.isEmpty()) "/$child" else "$p/$child"
    }

    private fun joinYandexPath(parent: String, child: String): String {
        val clean = parent.trimEnd('/')
        return if (clean.isEmpty() || clean == "disk:") "disk:/$child" else "$clean/$child"
    }

    companion object {
        private const val CACHE_TTL_MS = 90_000L
    }
}
