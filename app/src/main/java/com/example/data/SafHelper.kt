package com.example.data

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import java.io.InputStream
import java.io.OutputStream

data class SafEntry(
    val treeUri: String,
    val documentId: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val isDirectory: Boolean
)

class SafHelper(private val context: Context) {
    private val resolver: ContentResolver get() = context.contentResolver

    fun getRootDocumentId(treeUri: Uri): String {
        return DocumentsContract.getTreeDocumentId(treeUri)
    }

    fun buildDocumentUri(treeUriString: String, documentId: String): Uri {
        return DocumentsContract.buildDocumentUriUsingTree(Uri.parse(treeUriString), documentId)
    }

    fun hasPersistedReadPermission(treeUriString: String): Boolean {
        val target = runCatching { Uri.parse(treeUriString) }.getOrNull() ?: return false
        return runCatching {
            resolver.persistedUriPermissions.any { perm ->
                perm.isReadPermission && perm.uri == target
            }
        }.getOrDefault(false)
    }

    fun getPersistedTreeUris(): List<Uri> {
        return runCatching {
            resolver.persistedUriPermissions
                .filter { it.isReadPermission }
                .map { it.uri }
                .filter { uri -> runCatching { DocumentsContract.getTreeDocumentId(uri) }.isSuccess }
        }.getOrDefault(emptyList())
    }

    /**
     * Extracts the external removable volume UUID (e.g. "ABCD-1234") from an externalstorage SAF tree URI.
     * Returns null for primary internal storage ("primary") or non-external-storage URIs.
     */
    fun extractRemovableVolumeUuid(treeUriString: String): String? {
        val uri = runCatching { Uri.parse(treeUriString) }.getOrNull() ?: return null
        if (uri.authority != "com.android.externalstorage.documents") return null
        val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return null
        val colonIdx = docId.indexOf(':')
        if (colonIdx <= 0) return null
        val volumeId = docId.substring(0, colonIdx)
        if (volumeId.equals("primary", ignoreCase = true) || volumeId.equals("home", ignoreCase = true)) {
            return null
        }
        return volumeId
    }

    /**
     * Returns true if the SAF tree URI points to the root of a removable volume (e.g. "ABCD-1234:").
     */
    fun isRemovableVolumeRootUri(treeUriString: String): Boolean {
        val uri = runCatching { Uri.parse(treeUriString) }.getOrNull() ?: return false
        if (uri.authority != "com.android.externalstorage.documents") return false
        val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return false
        val colonIdx = docId.indexOf(':')
        if (colonIdx <= 0) return false
        val volumeId = docId.substring(0, colonIdx)
        val subPath = docId.substring(colonIdx + 1)
        return !volumeId.equals("primary", ignoreCase = true) &&
            !volumeId.equals("home", ignoreCase = true) &&
            subPath.isEmpty()
    }

    /**
     * Builds an Intent that opens Android's folder picker directly on the specified removable SD card volume.
     */
    fun buildRemovableVolumeTreeIntent(volumeUuid: String): Intent {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && volumeUuid.isNotBlank()) {
            val sm = context.getSystemService(StorageManager::class.java)
            val matchedVolume = runCatching {
                sm?.storageVolumes?.firstOrNull { vol ->
                    vol.isRemovable && vol.uuid?.equals(volumeUuid, ignoreCase = true) == true
                }
            }.getOrNull()
            if (matchedVolume != null) {
                val volIntent = runCatching { matchedVolume.createOpenDocumentTreeIntent() }.getOrNull()
                if (volIntent != null) return volIntent
            }
        }
        return Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && volumeUuid.isNotBlank()) {
                val initialDocUri = DocumentsContract.buildDocumentUri(
                    "com.android.externalstorage.documents",
                    "$volumeUuid:"
                )
                putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialDocUri)
            }
        }
    }

    fun getTreeDisplayName(treeUri: Uri): String {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return "Device Folder"
        val docUri = runCatching { DocumentsContract.buildDocumentUriUsingTree(treeUri, docId) }.getOrNull()
        if (docUri != null) {
            val queried = runCatching {
                resolver.query(
                    docUri,
                    arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                    null, null, null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
            }.getOrNull()
            if (!queried.isNullOrBlank()) return queried
        }
        val volumeUuid = extractRemovableVolumeUuid(treeUri.toString())
        val afterColon = docId.substringAfterLast(':')
        if (afterColon.isBlank() && volumeUuid != null) {
            return "SD Card ($volumeUuid)"
        }
        return afterColon.ifBlank { "Device Folder" }
    }

    fun listChildren(treeUriString: String, parentDocId: String): List<SafEntry> {
        val treeUri = Uri.parse(treeUriString)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        val results = mutableListOf<SafEntry>()
        runCatching {
            resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                while (cursor.moveToNext()) {
                    val docId = cursor.getString(idIdx) ?: continue
                    val name = cursor.getString(nameIdx) ?: continue
                    val mime = cursor.getString(mimeIdx) ?: ""
                    val size = if (cursor.isNull(sizeIdx)) 0L else cursor.getLong(sizeIdx)
                    val mod = if (cursor.isNull(modIdx)) 0L else cursor.getLong(modIdx)
                    val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    results.add(
                        SafEntry(
                            treeUri = treeUriString,
                            documentId = docId,
                            name = name,
                            mimeType = mime,
                            sizeBytes = size,
                            lastModified = mod,
                            isDirectory = isDir
                        )
                    )
                }
            }
        }
        return results
    }

    fun createDirectory(treeUriString: String, parentDocId: String, name: String): SafEntry? {
        val treeUri = Uri.parse(treeUriString)
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
        val created = runCatching {
            DocumentsContract.createDocument(
                resolver,
                parentUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                name
            )
        }.getOrNull() ?: return null
        val newDocId = DocumentsContract.getDocumentId(created)
        return SafEntry(
            treeUri = treeUriString,
            documentId = newDocId,
            name = name,
            mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
            sizeBytes = 0L,
            lastModified = System.currentTimeMillis(),
            isDirectory = true
        )
    }

    fun createFile(
        treeUriString: String,
        parentDocId: String,
        name: String,
        mimeType: String
    ): SafEntry? {
        val treeUri = Uri.parse(treeUriString)
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
        val created = runCatching {
            DocumentsContract.createDocument(resolver, parentUri, mimeType, name)
        }.getOrNull() ?: return null
        val newDocId = DocumentsContract.getDocumentId(created)
        return SafEntry(
            treeUri = treeUriString,
            documentId = newDocId,
            name = name,
            mimeType = mimeType,
            sizeBytes = 0L,
            lastModified = System.currentTimeMillis(),
            isDirectory = false
        )
    }

    fun renameDocument(treeUriString: String, docId: String, newName: String): Boolean {
        val docUri = buildDocumentUri(treeUriString, docId)
        return runCatching {
            DocumentsContract.renameDocument(resolver, docUri, newName) != null
        }.getOrDefault(false)
    }

    fun deleteDocument(treeUriString: String, docId: String): Boolean {
        val docUri = buildDocumentUri(treeUriString, docId)
        return runCatching {
            DocumentsContract.deleteDocument(resolver, docUri)
        }.getOrDefault(false)
    }

    fun openInputStream(treeUriString: String, docId: String): InputStream? {
        val docUri = buildDocumentUri(treeUriString, docId)
        return runCatching { resolver.openInputStream(docUri) }.getOrNull()
    }

    fun openOutputStream(treeUriString: String, docId: String, mode: String = "wt"): OutputStream? {
        val docUri = buildDocumentUri(treeUriString, docId)
        return runCatching { resolver.openOutputStream(docUri, mode) }.getOrNull()
    }

    fun queryDocumentSize(treeUriString: String, docId: String): Long {
        val docUri = buildDocumentUri(treeUriString, docId)
        return runCatching {
            resolver.query(
                docUri,
                arrayOf(DocumentsContract.Document.COLUMN_SIZE),
                null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) {
                    cursor.getLong(0).coerceAtLeast(0L)
                } else 0L
            } ?: 0L
        }.getOrDefault(0L)
    }
}
