package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.model.FilePropertiesInfo
import com.example.model.NodeRef
import com.example.model.SearchHit
import com.example.model.TrashEntry
import com.example.util.Formatters
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID

class FileOperationsHelper(
    private val context: Context,
    private val engine: FileSystemEngine,
    private val cloudClient: CloudStorageClient? = null
) {
    private val trashIndexFile: File get() = File(engine.trashDir, "trash_index.json")

    private fun isValidEntryName(name: String): Boolean {
        return name.isNotEmpty() &&
            name != "." &&
            name != ".." &&
            !name.contains('/') &&
            !name.contains('\\') &&
            !name.contains('\u0000')
    }

    fun createDirectory(parentRef: NodeRef, name: String): Boolean {
        val clean = name.trim()
        if (!isValidEntryName(clean)) return false
        return when (parentRef) {
            is NodeRef.LocalFile -> File(parentRef.path, clean).mkdirs()
            is NodeRef.SafDoc -> engine.safHelper.createDirectory(parentRef.treeUri, parentRef.documentId, clean) != null
            is NodeRef.CloudAccountRoot -> cloudClient?.createFolder(parentRef.accountId, "", clean) ?: false
            is NodeRef.CloudItem -> if (parentRef.isDirectory) {
                cloudClient?.createFolder(parentRef.accountId, parentRef.remoteId.ifBlank { parentRef.remotePath }, clean) ?: false
            } else false
            else -> false
        }
    }

    fun createTextFile(parentRef: NodeRef, name: String, initialContent: String = ""): NodeRef? {
        val clean = name.trim()
        if (!isValidEntryName(clean)) return null
        return when (parentRef) {
            is NodeRef.LocalFile -> {
                val f = File(parentRef.path, clean)
                if (f.exists()) return null
                val ok = runCatching { f.writeText(initialContent); true }.getOrDefault(false)
                if (ok) NodeRef.LocalFile(f.absolutePath) else {
                    runCatching { f.delete() }
                    null
                }
            }
            is NodeRef.SafDoc -> {
                val mime = Formatters.guessMimeType(clean)
                val created = engine.safHelper.createFile(parentRef.treeUri, parentRef.documentId, clean, mime) ?: return null
                if (initialContent.isNotEmpty()) {
                    val ok = runCatching {
                        engine.safHelper.openOutputStream(created.treeUri, created.documentId)?.use {
                            it.write(initialContent.toByteArray(Charsets.UTF_8))
                            true
                        } ?: false
                    }.getOrDefault(false)
                    if (!ok) return null
                }
                NodeRef.SafDoc(created.treeUri, created.documentId, created.name, false, mime)
            }
            else -> null
        }
    }

    fun createBinaryFile(
        parentRef: NodeRef,
        name: String,
        writer: (java.io.OutputStream) -> Unit
    ): NodeRef? {
        val clean = name.trim()
        if (!isValidEntryName(clean)) return null
        return when (parentRef) {
            is NodeRef.LocalFile -> {
                val f = File(parentRef.path, clean)
                if (f.exists()) return null
                val ok = runCatching {
                    FileOutputStream(f).use { out -> writer(out) }
                }.isSuccess
                if (ok) NodeRef.LocalFile(f.absolutePath) else {
                    f.delete()
                    null
                }
            }
            is NodeRef.SafDoc -> {
                val mime = Formatters.guessMimeType(clean)
                val created = engine.safHelper.createFile(parentRef.treeUri, parentRef.documentId, clean, mime) ?: return null
                val ok = runCatching {
                    engine.safHelper.openOutputStream(created.treeUri, created.documentId)?.use { out ->
                        writer(out)
                    } ?: error("Unable to open output stream")
                }.isSuccess
                if (ok) NodeRef.SafDoc(created.treeUri, created.documentId, created.name, false, mime) else null
            }
            else -> null
        }
    }

    fun renameNode(ref: NodeRef, newName: String): Boolean {
        val clean = newName.trim()
        if (!isValidEntryName(clean)) return false
        return when (ref) {
            is NodeRef.LocalFile -> {
                val src = File(ref.path)
                val dst = File(src.parentFile, clean)
                !dst.exists() && src.renameTo(dst)
            }
            is NodeRef.SafDoc -> engine.safHelper.renameDocument(ref.treeUri, ref.documentId, clean)
            is NodeRef.CloudItem -> cloudClient?.renameItem(ref, clean) ?: false
            else -> false
        }
    }

    /**
     * Hides a file or folder by prefixing its name with '.' (standard Unix/Android dotfile convention).
     * Returns (success, newName).
     */
    fun hideNode(ref: NodeRef): Pair<Boolean, String?> {
        return when (ref) {
            is NodeRef.LocalFile -> {
                val src = File(ref.path)
                val parent = src.parentFile ?: return false to null
                if (!src.exists()) return false to null
                if (src.name.startsWith(".")) return true to src.name
                val target = uniqueLocalTarget(parent, ".${src.name}")
                val ok = src.renameTo(target)
                ok to if (ok) target.name else null
            }
            is NodeRef.SafDoc -> {
                if (ref.displayName.startsWith(".")) return true to ref.displayName
                val newName = ".${ref.displayName}"
                val ok = engine.safHelper.renameDocument(ref.treeUri, ref.documentId, newName)
                ok to if (ok) newName else null
            }
            else -> false to null
        }
    }

    /**
     * Unhides a hidden file or folder by stripping leading '.' characters safely.
     * Returns (success, newName).
     */
    fun unhideNode(ref: NodeRef): Pair<Boolean, String?> {
        return when (ref) {
            is NodeRef.LocalFile -> {
                val src = File(ref.path)
                val parent = src.parentFile ?: return false to null
                if (!src.exists()) return false to null
                val stripped = src.name.trimStart('.')
                if (stripped.isEmpty()) return false to null
                if (stripped == src.name) return true to src.name
                val target = uniqueLocalTarget(parent, stripped)
                val ok = src.renameTo(target)
                ok to if (ok) target.name else null
            }
            is NodeRef.SafDoc -> {
                val stripped = ref.displayName.trimStart('.')
                if (stripped.isEmpty()) return false to null
                if (stripped == ref.displayName) return true to ref.displayName
                val ok = engine.safHelper.renameDocument(ref.treeUri, ref.documentId, stripped)
                ok to if (ok) stripped else null
            }
            else -> false to null
        }
    }

    fun duplicateNode(sourceRef: NodeRef, parentRef: NodeRef? = null): Boolean {
        return when (sourceRef) {
            is NodeRef.LocalFile -> {
                val src = File(sourceRef.path)
                val parent = src.parentFile ?: return false
                if (!src.exists() || !parent.canWrite()) return false
                val target = uniqueLocalTarget(parent, src.name)
                if (src.isDirectory) {
                    runCatching { src.copyRecursively(target, overwrite = true) }.getOrDefault(false)
                } else {
                    runCatching {
                        src.inputStream().use { inp ->
                            target.outputStream().use { out -> inp.copyTo(out) }
                        }
                    }.isSuccess
                }
            }
            is NodeRef.SafDoc -> {
                val destParent = parentRef as? NodeRef.SafDoc ?: return false
                val copyName = if (!sourceRef.isDirectory && sourceRef.displayName.contains('.')) {
                    val base = sourceRef.displayName.substringBeforeLast('.')
                    val ext = sourceRef.displayName.substringAfterLast('.')
                    "$base (copy).$ext"
                } else {
                    "${sourceRef.displayName} (copy)"
                }
                copyToSafDir(sourceRef, destParent, copyName)
            }
            else -> false
        }
    }

    fun copyNodeTo(
        sourceRef: NodeRef,
        destDirRef: NodeRef,
        sourceName: String = engine.resolveDisplayName(sourceRef)
    ): Boolean {
        return when (destDirRef) {
            is NodeRef.LocalFile -> copyToLocalDir(sourceRef, File(destDirRef.path), sourceName)
            is NodeRef.SafDoc -> copyToSafDir(sourceRef, destDirRef, sourceName)
            is NodeRef.CloudAccountRoot -> copyToCloudDir(sourceRef, destDirRef.accountId, "", sourceName)
            is NodeRef.CloudItem -> if (destDirRef.isDirectory) {
                copyToCloudDir(sourceRef, destDirRef.accountId, destDirRef.remoteId.ifBlank { destDirRef.remotePath }, sourceName)
            } else false
            else -> false
        }
    }

    private fun copyToLocalDir(sourceRef: NodeRef, destDir: File, sourceName: String): Boolean {
        if (!destDir.exists() && !destDir.mkdirs()) return false
        return when (sourceRef) {
            is NodeRef.LocalFile -> {
                val src = File(sourceRef.path)
                if (!src.exists()) return false
                val srcCanon = runCatching { src.canonicalFile }.getOrDefault(src)
                val destCanon = runCatching { destDir.canonicalFile }.getOrDefault(destDir)
                if (src.isDirectory && (destCanon == srcCanon || destCanon.path.startsWith(srcCanon.path + File.separator))) {
                    return false
                }
                val targetName = sourceName.ifBlank { src.name }
                val target = uniqueLocalTarget(destDir, targetName)
                if (src.isDirectory) {
                    runCatching { src.copyRecursively(target, overwrite = true) }.getOrDefault(false)
                } else {
                    runCatching {
                        src.inputStream().use { inp -> target.outputStream().use { out -> inp.copyTo(out) } }
                        true
                    }.getOrDefault(false)
                }
            }
            is NodeRef.SafDoc -> {
                val target = uniqueLocalTarget(destDir, sourceName)
                if (sourceRef.isDirectory) {
                    target.mkdirs()
                    engine.safHelper.listChildren(sourceRef.treeUri, sourceRef.documentId).forEach { child ->
                        copyToLocalDir(
                            NodeRef.SafDoc(child.treeUri, child.documentId, child.name, child.isDirectory, child.mimeType),
                            target,
                            child.name
                        )
                    }
                    true
                } else {
                    runCatching {
                        engine.openInputStream(sourceRef)?.use { inp ->
                            target.outputStream().use { out -> inp.copyTo(out) }
                        } != null
                    }.getOrDefault(false)
                }
            }
            is NodeRef.MediaItem -> {
                val target = uniqueLocalTarget(destDir, sourceName)
                runCatching {
                    engine.openInputStream(sourceRef)?.use { inp ->
                        target.outputStream().use { out -> inp.copyTo(out) }
                    } != null
                }.getOrDefault(false)
            }
            is NodeRef.ZipArchive -> {
                val target = uniqueLocalTarget(destDir, sourceName)
                val isRar = engine.isRarArchiveRef(sourceRef.archiveRef)
                val is7z = !isRar && engine.is7zArchiveRef(sourceRef.archiveRef)
                val fileHint = engine.localFileHint(sourceRef.archiveRef)
                if (sourceRef.isDirectory) {
                    target.mkdirs()
                    val children = when {
                        isRar -> RarTreeHelper.listEntriesAt(
                            { engine.openInputStream(sourceRef.archiveRef) },
                            sourceRef.entryPath,
                            fileHint
                        )
                        is7z -> SevenZipTreeHelper.listEntriesAt(
                            { engine.openInputStream(sourceRef.archiveRef) },
                            sourceRef.entryPath,
                            fileHint
                        )
                        else -> ZipTreeHelper.listEntriesAt(
                            { engine.openInputStream(sourceRef.archiveRef) },
                            sourceRef.entryPath,
                            fileHint
                        )
                    }
                    children.forEach { child ->
                        copyToLocalDir(
                            NodeRef.ZipArchive(sourceRef.archiveRef, child.fullPath, child.isDirectory),
                            target,
                            child.name
                        )
                    }
                    true
                } else {
                    when {
                        isRar -> RarTreeHelper.extractEntryToFile(
                            { engine.openInputStream(sourceRef.archiveRef) },
                            sourceRef.entryPath,
                            target,
                            fileHint
                        )
                        is7z -> SevenZipTreeHelper.extractEntryToFile(
                            { engine.openInputStream(sourceRef.archiveRef) },
                            sourceRef.entryPath,
                            target,
                            fileHint
                        )
                        else -> ZipTreeHelper.extractEntryToFile(
                            { engine.openInputStream(sourceRef.archiveRef) },
                            sourceRef.entryPath,
                            target
                        )
                    }
                }
            }
            is NodeRef.CloudItem -> {
                val safeName = CloudOAuthHelper.sanitizeCloudName(sourceName.ifBlank { sourceRef.displayName })
                val target = uniqueLocalTarget(destDir, safeName)
                if (sourceRef.isDirectory) {
                    target.mkdirs()
                    val children = cloudClient?.listFolder(sourceRef.accountId, sourceRef.remoteId.ifBlank { sourceRef.remotePath })?.getOrNull().orEmpty()
                    children.forEach { child ->
                        copyToLocalDir(
                            NodeRef.CloudItem(
                                accountId = child.accountId,
                                provider = child.provider,
                                remoteId = child.remoteId,
                                remotePath = child.remotePath,
                                displayName = child.name,
                                isDirectory = child.isDirectory,
                                sizeBytes = child.sizeBytes,
                                lastModified = child.lastModified,
                                mimeType = child.mimeType,
                                downloadUrl = child.downloadUrl,
                                safTreeUri = child.safTreeUri,
                                safDocId = child.safDocId
                            ),
                            target,
                            child.name
                        )
                    }
                    true
                } else {
                    cloudClient?.downloadToFile(sourceRef, target) ?: false
                }
            }
            else -> false
        }
    }

    private fun copyToSafDir(sourceRef: NodeRef, destDir: NodeRef.SafDoc, sourceName: String): Boolean {
        return when (sourceRef) {
            is NodeRef.LocalFile -> {
                val src = File(sourceRef.path)
                val targetName = sourceName.ifBlank { src.name }
                if (src.isDirectory) {
                    val createdDir = engine.safHelper.createDirectory(destDir.treeUri, destDir.documentId, targetName)
                        ?: return false
                    val nextDest = NodeRef.SafDoc(createdDir.treeUri, createdDir.documentId, createdDir.name, true)
                    src.listFiles()?.forEach { child ->
                        copyToSafDir(NodeRef.LocalFile(child.absolutePath), nextDest, child.name)
                    }
                    true
                } else {
                    val mime = Formatters.guessMimeType(targetName)
                    val created = engine.safHelper.createFile(destDir.treeUri, destDir.documentId, targetName, mime)
                        ?: return false
                    runCatching {
                        src.inputStream().use { inp ->
                            engine.safHelper.openOutputStream(created.treeUri, created.documentId)?.use { out ->
                                inp.copyTo(out)
                            } != null
                        }
                    }.getOrDefault(false)
                }
            }
            is NodeRef.SafDoc -> {
                if (sourceRef.isDirectory) {
                    if (sourceRef.treeUri == destDir.treeUri && sourceRef.documentId == destDir.documentId) {
                        return false
                    }
                    val createdDir = engine.safHelper.createDirectory(destDir.treeUri, destDir.documentId, sourceName)
                        ?: return false
                    val nextDest = NodeRef.SafDoc(createdDir.treeUri, createdDir.documentId, createdDir.name, true)
                    engine.safHelper.listChildren(sourceRef.treeUri, sourceRef.documentId).forEach { child ->
                        copyToSafDir(
                            NodeRef.SafDoc(child.treeUri, child.documentId, child.name, child.isDirectory, child.mimeType),
                            nextDest,
                            child.name
                        )
                    }
                    true
                } else {
                    val mime = sourceRef.mimeType.ifBlank { Formatters.guessMimeType(sourceName) }
                    val created = engine.safHelper.createFile(destDir.treeUri, destDir.documentId, sourceName, mime)
                        ?: return false
                    runCatching {
                        engine.openInputStream(sourceRef)?.use { inp ->
                            engine.safHelper.openOutputStream(created.treeUri, created.documentId)?.use { out ->
                                inp.copyTo(out)
                            } != null
                        } ?: false
                    }.getOrDefault(false)
                }
            }
            is NodeRef.MediaItem -> {
                val mime = Formatters.guessMimeType(sourceName)
                val created = engine.safHelper.createFile(destDir.treeUri, destDir.documentId, sourceName, mime)
                    ?: return false
                runCatching {
                    engine.openInputStream(sourceRef)?.use { inp ->
                        engine.safHelper.openOutputStream(created.treeUri, created.documentId)?.use { out ->
                            inp.copyTo(out)
                        } != null
                    } ?: false
                }.getOrDefault(false)
            }
            is NodeRef.ZipArchive -> {
                if (sourceRef.isDirectory) {
                    val createdDir = engine.safHelper.createDirectory(destDir.treeUri, destDir.documentId, sourceName)
                        ?: return false
                    val nextDest = NodeRef.SafDoc(createdDir.treeUri, createdDir.documentId, createdDir.name, true)
                    val isRar = engine.isRarArchiveRef(sourceRef.archiveRef)
                    val is7z = !isRar && engine.is7zArchiveRef(sourceRef.archiveRef)
                    val fileHint = engine.localFileHint(sourceRef.archiveRef)
                    val children = when {
                        isRar -> RarTreeHelper.listEntriesAt(
                            { engine.openInputStream(sourceRef.archiveRef) },
                            sourceRef.entryPath,
                            fileHint
                        )
                        is7z -> SevenZipTreeHelper.listEntriesAt(
                            { engine.openInputStream(sourceRef.archiveRef) },
                            sourceRef.entryPath,
                            fileHint
                        )
                        else -> ZipTreeHelper.listEntriesAt(
                            { engine.openInputStream(sourceRef.archiveRef) },
                            sourceRef.entryPath,
                            fileHint
                        )
                    }
                    children.forEach { child ->
                        copyToSafDir(
                            NodeRef.ZipArchive(sourceRef.archiveRef, child.fullPath, child.isDirectory),
                            nextDest,
                            child.name
                        )
                    }
                    true
                } else {
                    val mime = Formatters.guessMimeType(sourceName)
                    val created = engine.safHelper.createFile(destDir.treeUri, destDir.documentId, sourceName, mime)
                        ?: return false
                    runCatching {
                        engine.openInputStream(sourceRef)?.use { inp ->
                            engine.safHelper.openOutputStream(created.treeUri, created.documentId)?.use { out ->
                                inp.copyTo(out)
                            } != null
                        } ?: false
                    }.getOrDefault(false)
                }
            }
            is NodeRef.CloudItem -> {
                val safeName = CloudOAuthHelper.sanitizeCloudName(sourceName.ifBlank { sourceRef.displayName })
                if (sourceRef.isDirectory) {
                    val createdDir = engine.safHelper.createDirectory(destDir.treeUri, destDir.documentId, safeName)
                        ?: return false
                    val nextDest = NodeRef.SafDoc(createdDir.treeUri, createdDir.documentId, createdDir.name, true)
                    val children = cloudClient?.listFolder(sourceRef.accountId, sourceRef.remoteId.ifBlank { sourceRef.remotePath })?.getOrNull().orEmpty()
                    children.forEach { child ->
                        copyToSafDir(
                            NodeRef.CloudItem(
                                accountId = child.accountId,
                                provider = child.provider,
                                remoteId = child.remoteId,
                                remotePath = child.remotePath,
                                displayName = child.name,
                                isDirectory = child.isDirectory,
                                sizeBytes = child.sizeBytes,
                                lastModified = child.lastModified,
                                mimeType = child.mimeType,
                                downloadUrl = child.downloadUrl,
                                safTreeUri = child.safTreeUri,
                                safDocId = child.safDocId
                            ),
                            nextDest,
                            child.name
                        )
                    }
                    true
                } else {
                    val mime = sourceRef.mimeType.ifBlank { Formatters.guessMimeType(safeName) }
                    val created = engine.safHelper.createFile(destDir.treeUri, destDir.documentId, safeName, mime)
                        ?: return false
                    runCatching {
                        engine.openInputStream(sourceRef)?.use { inp ->
                            engine.safHelper.openOutputStream(created.treeUri, created.documentId)?.use { out ->
                                inp.copyTo(out)
                            } != null
                        } ?: false
                    }.getOrDefault(false)
                }
            }
            else -> false
        }
    }

    private fun copyToCloudDir(
        sourceRef: NodeRef,
        destAccountId: String,
        destFolderIdOrPath: String,
        sourceName: String
    ): Boolean {
        val client = cloudClient ?: return false
        return when (sourceRef) {
            is NodeRef.LocalFile -> {
                val src = File(sourceRef.path)
                val safeName = CloudOAuthHelper.sanitizeCloudName(sourceName.ifBlank { src.name })
                if (src.isDirectory) {
                    if (!client.createFolder(destAccountId, destFolderIdOrPath, safeName)) return false
                    val createdEntry = client.listFolder(destAccountId, destFolderIdOrPath, forceRefresh = true)
                        .getOrNull()?.firstOrNull { it.isDirectory && it.name == safeName } ?: return true
                    src.listFiles()?.forEach { child ->
                        copyToCloudDir(
                            NodeRef.LocalFile(child.absolutePath),
                            destAccountId,
                            createdEntry.remoteId.ifBlank { createdEntry.remotePath },
                            child.name
                        )
                    }
                    true
                } else {
                    val mime = Formatters.guessMimeType(safeName)
                    runCatching {
                        src.inputStream().use { inp ->
                            client.uploadFile(destAccountId, destFolderIdOrPath, safeName, mime, inp, src.length())
                        }
                    }.getOrDefault(false)
                }
            }
            is NodeRef.SafDoc -> {
                val safeName = CloudOAuthHelper.sanitizeCloudName(sourceName.ifBlank { sourceRef.displayName })
                if (sourceRef.isDirectory) {
                    if (!client.createFolder(destAccountId, destFolderIdOrPath, safeName)) return false
                    val createdEntry = client.listFolder(destAccountId, destFolderIdOrPath, forceRefresh = true)
                        .getOrNull()?.firstOrNull { it.isDirectory && it.name == safeName } ?: return true
                    engine.safHelper.listChildren(sourceRef.treeUri, sourceRef.documentId).forEach { child ->
                        copyToCloudDir(
                            NodeRef.SafDoc(child.treeUri, child.documentId, child.name, child.isDirectory, child.mimeType),
                            destAccountId,
                            createdEntry.remoteId.ifBlank { createdEntry.remotePath },
                            child.name
                        )
                    }
                    true
                } else {
                    val mime = sourceRef.mimeType.ifBlank { Formatters.guessMimeType(safeName) }
                    runCatching {
                        engine.openInputStream(sourceRef)?.use { inp ->
                            client.uploadFile(destAccountId, destFolderIdOrPath, safeName, mime, inp, -1L)
                        } ?: false
                    }.getOrDefault(false)
                }
            }
            is NodeRef.MediaItem,
            is NodeRef.CloudItem -> {
                val safeName = CloudOAuthHelper.sanitizeCloudName(sourceName)
                val mime = Formatters.guessMimeType(safeName)
                runCatching {
                    engine.openInputStream(sourceRef)?.use { inp ->
                        client.uploadFile(destAccountId, destFolderIdOrPath, safeName, mime, inp, -1L)
                    } ?: false
                }.getOrDefault(false)
            }
            else -> false
        }
    }

    private fun uniqueLocalTarget(dir: File, desiredName: String): File {
        var candidate = File(dir, desiredName)
        if (!candidate.exists()) return candidate
        val base = desiredName.substringBeforeLast('.', desiredName)
        val ext = desiredName.substringAfterLast('.', "")
        var idx = 1
        while (candidate.exists()) {
            val numbered = if (ext.isNotEmpty() && desiredName.contains('.')) {
                "$base ($idx).$ext"
            } else {
                "$base ($idx)"
            }
            candidate = File(dir, numbered)
            idx++
        }
        return candidate
    }

    fun deleteNode(ref: NodeRef, useRecycleBin: Boolean): Boolean {
        return when (ref) {
            is NodeRef.LocalFile -> {
                val f = File(ref.path)
                if (!f.exists()) return false
                val fCanon = runCatching { f.canonicalPath }.getOrDefault(f.absolutePath)
                val trashCanon = runCatching { engine.trashDir.canonicalPath }.getOrDefault(engine.trashDir.absolutePath)
                val overlapsTrash = fCanon == trashCanon ||
                    fCanon.startsWith(trashCanon + File.separator) ||
                    trashCanon.startsWith(fCanon + File.separator)
                if (useRecycleBin && !overlapsTrash) {
                    moveToTrash(f)
                } else {
                    f.deleteRecursively()
                }
            }
            is NodeRef.SafDoc -> engine.safHelper.deleteDocument(ref.treeUri, ref.documentId)
            is NodeRef.CloudItem -> cloudClient?.deleteItem(ref) ?: false
            else -> false
        }
    }

    private fun moveToTrash(file: File): Boolean {
        val id = UUID.randomUUID().toString()
        val trashedFile = File(engine.trashDir, "${id}_${file.name}")
        val size = computeLocalSize(file)
        val moved = file.renameTo(trashedFile) || runCatching {
            val copied = if (file.isDirectory) file.copyRecursively(trashedFile, true) else {
                file.inputStream().use { i -> trashedFile.outputStream().use { o -> i.copyTo(o) } }
                true
            }
            if (copied) {
                val deleted = file.deleteRecursively()
                if (!deleted) {
                    runCatching { trashedFile.deleteRecursively() }
                }
                deleted
            } else {
                runCatching { trashedFile.deleteRecursively() }
                false
            }
        }.getOrElse {
            runCatching { trashedFile.deleteRecursively() }
            false
        }
        if (moved) {
            val entries = loadTrashEntries().toMutableList()
            entries.add(
                TrashEntry(
                    id = id,
                    originalName = file.name,
                    originalParentPath = file.parentFile?.absolutePath ?: engine.appFilesDir.absolutePath,
                    trashedFilePath = trashedFile.absolutePath,
                    isDirectory = trashedFile.isDirectory,
                    sizeBytes = size,
                    deletedAt = System.currentTimeMillis()
                )
            )
            saveTrashEntries(entries)
        }
        return moved
    }

    fun loadTrashEntries(): List<TrashEntry> {
        if (!trashIndexFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(trashIndexFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val path = obj.getString("trashedFilePath")
                    if (File(path).exists()) {
                        add(
                            TrashEntry(
                                id = obj.getString("id"),
                                originalName = obj.getString("originalName"),
                                originalParentPath = obj.getString("originalParentPath"),
                                trashedFilePath = path,
                                isDirectory = obj.getBoolean("isDirectory"),
                                sizeBytes = obj.getLong("sizeBytes"),
                                deletedAt = obj.getLong("deletedAt")
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveTrashEntries(entries: List<TrashEntry>) {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(JSONObject().apply {
                put("id", e.id)
                put("originalName", e.originalName)
                put("originalParentPath", e.originalParentPath)
                put("trashedFilePath", e.trashedFilePath)
                put("isDirectory", e.isDirectory)
                put("sizeBytes", e.sizeBytes)
                put("deletedAt", e.deletedAt)
            })
        }
        trashIndexFile.writeText(arr.toString())
    }

    fun restoreFromTrash(entry: TrashEntry): Boolean {
        val src = File(entry.trashedFilePath)
        if (!src.exists()) return false
        val parent = File(entry.originalParentPath).apply { mkdirs() }
        val target = uniqueLocalTarget(parent, entry.originalName)
        val ok = src.renameTo(target) || runCatching {
            val copied = if (src.isDirectory) src.copyRecursively(target, true) else {
                src.inputStream().use { i -> target.outputStream().use { o -> i.copyTo(o) } }
                true
            }
            if (copied) src.deleteRecursively() else false
        }.getOrDefault(false)
        if (ok) {
            saveTrashEntries(loadTrashEntries().filterNot { it.id == entry.id })
        }
        return ok
    }

    fun deleteTrashEntryPermanently(entry: TrashEntry): Boolean {
        val f = File(entry.trashedFilePath)
        val ok = !f.exists() || f.deleteRecursively()
        saveTrashEntries(loadTrashEntries().filterNot { it.id == entry.id })
        return ok
    }

    fun emptyTrash() {
        loadTrashEntries().forEach { File(it.trashedFilePath).deleteRecursively() }
        saveTrashEntries(emptyList())
    }

    fun importUriToFolder(uri: Uri, destRef: NodeRef): Boolean {
        val name = resolveUriDisplayName(uri)
        return when (destRef) {
            is NodeRef.LocalFile -> {
                val target = uniqueLocalTarget(File(destRef.path), name)
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { inp ->
                        target.outputStream().use { out -> inp.copyTo(out) }
                    } != null
                }.getOrDefault(false)
            }
            is NodeRef.SafDoc -> {
                val mime = context.contentResolver.getType(uri) ?: Formatters.guessMimeType(name)
                val created = engine.safHelper.createFile(destRef.treeUri, destRef.documentId, name, mime)
                    ?: return false
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { inp ->
                        engine.safHelper.openOutputStream(created.treeUri, created.documentId)?.use { out ->
                            inp.copyTo(out)
                        } != null
                    } ?: false
                }.getOrDefault(false)
            }
            else -> false
        }
    }

    private fun resolveUriDisplayName(uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val n = c.getString(0)
                if (!n.isNullOrBlank()) return n
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "imported_file" } ?: "imported_file"
    }

    fun compressToZip(sources: List<NodeRef>, destDirRef: NodeRef, zipName: String): Boolean {
        return compressToArchive(sources, destDirRef, zipName, ArchiveCompressionFormat.ZIP)
    }

    fun compressTo7z(sources: List<NodeRef>, destDirRef: NodeRef, archiveName: String): Boolean {
        return compressToArchive(sources, destDirRef, archiveName, ArchiveCompressionFormat.SEVEN_ZIP)
    }

    fun compressToRar(sources: List<NodeRef>, destDirRef: NodeRef, archiveName: String): Boolean {
        return compressToArchive(sources, destDirRef, archiveName, ArchiveCompressionFormat.RAR)
    }

    fun compressToArchive(
        sources: List<NodeRef>,
        destDirRef: NodeRef,
        archiveName: String,
        format: ArchiveCompressionFormat
    ): Boolean {
        val ext = ".${format.extension}"
        val cleanBase = archiveName.trim()
            .removeSuffix(".zip")
            .removeSuffix(".7z")
            .removeSuffix(".rar")
            .ifBlank { "archive" }
        val finalName = if (archiveName.trim().endsWith(ext, ignoreCase = true)) archiveName.trim() else "$cleanBase$ext"
        val tempSourcesDir = File(context.cacheDir, "archive_stage_${System.currentTimeMillis()}").apply { mkdirs() }
        return try {
            val localFiles = sources.mapNotNull { ref ->
                if (ref is NodeRef.LocalFile) File(ref.path)
                else {
                    val name = engine.resolveDisplayName(ref)
                    if (copyToLocalDir(ref, tempSourcesDir, name)) File(tempSourcesDir, name) else null
                }
            }
            if (localFiles.isEmpty()) return false
            when (destDirRef) {
                is NodeRef.LocalFile -> {
                    val destArchive = uniqueLocalTarget(File(destDirRef.path), finalName)
                    val count = when (format) {
                        ArchiveCompressionFormat.ZIP -> ZipTreeHelper.compressLocalFilesToZip(localFiles, destArchive)
                        ArchiveCompressionFormat.SEVEN_ZIP -> SevenZipTreeHelper.compressLocalFilesTo7z(localFiles, destArchive)
                        ArchiveCompressionFormat.RAR -> RarTreeHelper.compressLocalFilesToRar(localFiles, destArchive)
                    }
                    count > 0
                }
                is NodeRef.SafDoc -> {
                    val tempArchive = File(context.cacheDir, "archive_out_${System.currentTimeMillis()}_$finalName")
                    try {
                        val count = when (format) {
                            ArchiveCompressionFormat.ZIP -> ZipTreeHelper.compressLocalFilesToZip(localFiles, tempArchive)
                            ArchiveCompressionFormat.SEVEN_ZIP -> SevenZipTreeHelper.compressLocalFilesTo7z(localFiles, tempArchive)
                            ArchiveCompressionFormat.RAR -> RarTreeHelper.compressLocalFilesToRar(localFiles, tempArchive)
                        }
                        if (count <= 0) return false
                        val created = engine.safHelper.createFile(destDirRef.treeUri, destDirRef.documentId, finalName, format.mimeType)
                            ?: return false
                        FileInputStream(tempArchive).use { inp ->
                            engine.safHelper.openOutputStream(created.treeUri, created.documentId)?.use { out ->
                                inp.copyTo(out)
                            }
                        }
                        true
                    } finally {
                        tempArchive.delete()
                    }
                }
                else -> false
            }
        } finally {
            tempSourcesDir.deleteRecursively()
        }
    }

    fun extractArchive(archiveRef: NodeRef, destDirRef: NodeRef): Int {
        return extractArchiveWithMessage(archiveRef, destDirRef).first
    }

    fun extractArchiveWithMessage(archiveRef: NodeRef, destDirRef: NodeRef): Pair<Int, String> {
        val isSupportedDest = destDirRef is NodeRef.LocalFile ||
            destDirRef is NodeRef.SafDoc ||
            destDirRef is NodeRef.CloudAccountRoot ||
            (destDirRef is NodeRef.CloudItem && destDirRef.isDirectory)
        if (!isSupportedDest) {
            return 0 to "Open a local, SD card, or cloud folder to extract archives"
        }

        val rawBase = engine.resolveDisplayName(archiveRef)
            .substringBeforeLast('.')
            .replace('/', '_')
            .replace('\\', '_')
            .trim()
            .trimStart('.')
        val archiveName = if (isValidEntryName(rawBase)) rawBase else "extracted_archive"
        val isRar = engine.isRarArchiveRef(archiveRef)
        val is7z = !isRar && engine.is7zArchiveRef(archiveRef)
        val fileHint = engine.localFileHint(archiveRef)
        val stageDir = File(context.cacheDir, "unzip_stage_${System.currentTimeMillis()}").apply { mkdirs() }
        return try {
            val destLocalParent = (destDirRef as? NodeRef.LocalFile)?.let { File(it.path) }
            val targetLocalDir = if (destLocalParent != null) {
                uniqueLocalTarget(destLocalParent, archiveName).apply { mkdirs() }
            } else {
                File(stageDir, archiveName).apply { mkdirs() }
            }
            val extracted = when {
                isRar -> RarTreeHelper.extractAllToLocalDir(
                    openArchiveStream = { engine.openInputStream(archiveRef) },
                    destDir = targetLocalDir,
                    localFileHint = fileHint
                )
                is7z -> SevenZipTreeHelper.extractAllToLocalDir(
                    openArchiveStream = { engine.openInputStream(archiveRef) },
                    destDir = targetLocalDir,
                    localFileHint = fileHint
                )
                else -> ZipTreeHelper.extractAllToLocalDir(
                    openArchiveStream = { engine.openInputStream(archiveRef) },
                    destDir = targetLocalDir
                )
            }
            if (extracted == 0 && destLocalParent != null) {
                val parentCanon = runCatching { destLocalParent.canonicalPath }.getOrNull()
                val targetCanon = runCatching { targetLocalDir.canonicalPath }.getOrNull()
                if (parentCanon != null && targetCanon != null && targetCanon != parentCanon) {
                    targetLocalDir.deleteRecursively()
                }
            }
            if (extracted > 0) {
                when (destDirRef) {
                    is NodeRef.SafDoc -> {
                        if (!copyToSafDir(NodeRef.LocalFile(targetLocalDir.absolutePath), destDirRef, archiveName)) {
                            return 0 to "Failed to write extracted files to SD card / linked folder"
                        }
                    }
                    is NodeRef.CloudAccountRoot -> {
                        if (!copyToCloudDir(NodeRef.LocalFile(targetLocalDir.absolutePath), destDirRef.accountId, "", archiveName)) {
                            return 0 to "Failed to upload extracted files to cloud folder"
                        }
                    }
                    is NodeRef.CloudItem -> {
                        val folderTarget = destDirRef.remoteId.ifBlank { destDirRef.remotePath }
                        if (!copyToCloudDir(NodeRef.LocalFile(targetLocalDir.absolutePath), destDirRef.accountId, folderTarget, archiveName)) {
                            return 0 to "Failed to upload extracted files to cloud folder"
                        }
                    }
                    else -> Unit
                }
            }
            val message = when {
                extracted > 0 -> "Extracted $extracted file(s)"
                isRar -> when (RarTreeHelper.inspectStatus({ engine.openInputStream(archiveRef) }, fileHint)) {
                    RarInspectStatus.ENCRYPTED -> "Password-protected RAR archive cannot be extracted"
                    RarInspectStatus.RAR5_COMPRESSED -> "RAR5 compressed entries cannot be extracted (browsing & RAR4 supported)"
                    else -> "RAR extraction failed or archive is empty"
                }
                is7z -> when (SevenZipTreeHelper.inspectStatus({ engine.openInputStream(archiveRef) }, fileHint)) {
                    SevenZipInspectStatus.ENCRYPTED -> "Password-protected 7z archive cannot be extracted"
                    SevenZipInspectStatus.EMPTY -> "7z archive is empty"
                    else -> "7z extraction failed or unsupported codec"
                }
                else -> "Extraction failed"
            }
            extracted to message
        } finally {
            stageDir.deleteRecursively()
        }
    }

    fun readTextContent(ref: NodeRef, maxBytes: Int = 512 * 1024, charsetName: String = "utf-8"): String {
        return readTextContentWithInfo(ref, maxBytes, charsetName).first
    }

    fun readTextContentWithInfo(
        ref: NodeRef,
        maxBytes: Int = 512 * 1024,
        charsetName: String = "utf-8"
    ): Pair<String, Boolean> {
        var truncated = false
        val bytes = engine.openInputStream(ref)?.use { inp ->
            val buf = ByteArray(8192)
            val out = java.io.ByteArrayOutputStream()
            var total = 0
            var read: Int
            while (inp.read(buf).also { read = it } != -1) {
                if (total >= maxBytes) {
                    truncated = true
                    break
                }
                val allowed = (maxBytes - total).coerceAtMost(read)
                if (allowed > 0) {
                    out.write(buf, 0, allowed)
                    total += allowed
                }
                if (read > allowed) {
                    truncated = true
                    break
                }
            }
            out.toByteArray()
        } ?: return "" to false
        val charset = runCatching { java.nio.charset.Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8)
        return String(bytes, charset) to truncated
    }

    fun writeTextContent(ref: NodeRef, content: String, charsetName: String = "utf-8"): Boolean {
        val charset = runCatching { java.nio.charset.Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8)
        return runCatching {
            engine.openOutputStream(ref)?.use { out ->
                out.write(content.toByteArray(charset))
                true
            } ?: false
        }.getOrDefault(false)
    }

    fun readHexSlice(ref: NodeRef, maxBytes: Int = 32 * 1024): ByteArray {
        return engine.openInputStream(ref)?.use { inp ->
            val buf = ByteArray(8192)
            val out = java.io.ByteArrayOutputStream()
            var total = 0
            var read: Int
            while (inp.read(buf).also { read = it } != -1) {
                val allowed = (maxBytes - total).coerceAtMost(read)
                if (allowed > 0) {
                    out.write(buf, 0, allowed)
                    total += allowed
                }
                if (total >= maxBytes) break
            }
            out.toByteArray()
        } ?: ByteArray(0)
    }

    fun computeProperties(ref: NodeRef): FilePropertiesInfo {
        return when (ref) {
            is NodeRef.LocalFile -> {
                val f = File(ref.path)
                val (files, folders, totalSize) = collectLocalStats(f)
                val perms = buildString {
                    append(if (f.canRead()) 'r' else '-')
                    append(if (f.canWrite()) 'w' else '-')
                    append(if (f.canExecute()) 'x' else '-')
                }
                val hashes = if (f.isFile && f.length() <= 64L * 1024 * 1024) {
                    computeStreamHashes { FileInputStream(f) }
                } else Triple(null, null, null)
                FilePropertiesInfo(
                    name = f.name.ifBlank { f.absolutePath },
                    pathDisplay = f.absolutePath,
                    isDirectory = f.isDirectory,
                    sizeBytes = totalSize,
                    fileCount = files,
                    folderCount = folders,
                    lastModified = f.lastModified(),
                    mimeType = if (f.isDirectory) "inode/directory" else Formatters.guessMimeType(f.name),
                    permissions = perms,
                    md5 = hashes.first,
                    sha1 = hashes.second,
                    sha256 = hashes.third,
                    nodeRef = ref
                )
            }
            is NodeRef.SafDoc -> {
                val hashes = if (!ref.isDirectory) {
                    computeStreamHashes { engine.openInputStream(ref) }
                } else Triple(null, null, null)
                val size = if (ref.isDirectory) computeSafSize(ref) else {
                    engine.safHelper.queryDocumentSize(ref.treeUri, ref.documentId)
                }
                FilePropertiesInfo(
                    name = ref.displayName,
                    pathDisplay = "SAF: ${ref.documentId}",
                    isDirectory = ref.isDirectory,
                    sizeBytes = size,
                    fileCount = if (ref.isDirectory) 0 else 1,
                    folderCount = if (ref.isDirectory) 1 else 0,
                    lastModified = 0L,
                    mimeType = if (ref.isDirectory) "inode/directory" else ref.mimeType.ifBlank { Formatters.guessMimeType(ref.displayName) },
                    permissions = "rw-",
                    md5 = hashes.first,
                    sha1 = hashes.second,
                    sha256 = hashes.third,
                    nodeRef = ref
                )
            }
            is NodeRef.CloudItem -> {
                FilePropertiesInfo(
                    name = ref.displayName,
                    pathDisplay = "${ref.provider.displayName}: ${ref.remotePath.ifBlank { ref.remoteId }}",
                    isDirectory = ref.isDirectory,
                    sizeBytes = ref.sizeBytes,
                    fileCount = if (ref.isDirectory) 0 else 1,
                    folderCount = if (ref.isDirectory) 1 else 0,
                    lastModified = ref.lastModified,
                    mimeType = if (ref.isDirectory) "inode/directory" else ref.mimeType.ifBlank { Formatters.guessMimeType(ref.displayName) },
                    permissions = "rw-",
                    md5 = null,
                    sha1 = null,
                    sha256 = null,
                    nodeRef = ref
                )
            }
            else -> {
                val name = engine.resolveDisplayName(ref)
                FilePropertiesInfo(
                    name = name,
                    pathDisplay = ref.stableId,
                    isDirectory = false,
                    sizeBytes = 0L,
                    fileCount = 1,
                    folderCount = 0,
                    lastModified = 0L,
                    mimeType = Formatters.guessMimeType(name),
                    permissions = "r--",
                    md5 = null,
                    sha1 = null,
                    sha256 = null,
                    nodeRef = ref
                )
            }
        }
    }

    private fun computeStreamHashes(opener: () -> java.io.InputStream?): Triple<String?, String?, String?> {
        return runCatching {
            val md5 = MessageDigest.getInstance("MD5")
            val sha1 = MessageDigest.getInstance("SHA-1")
            val sha256 = MessageDigest.getInstance("SHA-256")
            opener()?.use { inp ->
                val buf = ByteArray(16384)
                var read: Int
                while (inp.read(buf).also { read = it } != -1) {
                    md5.update(buf, 0, read)
                    sha1.update(buf, 0, read)
                    sha256.update(buf, 0, read)
                }
            } ?: return Triple(null, null, null)
            Triple(
                md5.digest().joinToString("") { "%02x".format(it) },
                sha1.digest().joinToString("") { "%02x".format(it) },
                sha256.digest().joinToString("") { "%02x".format(it) }
            )
        }.getOrDefault(Triple(null, null, null))
    }

    private fun computeLocalSize(file: File): Long {
        if (file.isFile) return file.length().coerceAtLeast(0L)
        return collectLocalStats(file).third
    }

    private fun collectLocalStats(file: File): Triple<Int, Int, Long> {
        if (file.isFile) return Triple(1, 0, file.length().coerceAtLeast(0L))
        var files = 0
        var folders = 0
        var size = 0L
        var visitedCount = 0
        val maxNodes = 250_000
        val visitedCanonicals = HashSet<String>(256)
        val queue = java.util.ArrayDeque<Pair<File, Int>>()
        val rootCanon = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
        visitedCanonicals.add(rootCanon)
        queue.add(file to 0)
        while (queue.isNotEmpty() && visitedCount < maxNodes) {
            val (dir, depth) = queue.removeFirst()
            val list = dir.listFiles() ?: continue
            for (item in list) {
                visitedCount++
                if (visitedCount > maxNodes) break
                if (item.isDirectory) {
                    folders++
                    if (depth < 64) {
                        val canon = runCatching { item.canonicalPath }.getOrDefault(item.absolutePath)
                        if (visitedCanonicals.add(canon)) {
                            queue.add(item to (depth + 1))
                        }
                    }
                } else {
                    files++
                    size += item.length().coerceAtLeast(0L)
                }
            }
        }
        return Triple(files, folders, size)
    }

    private fun computeSafSize(dir: NodeRef.SafDoc, depth: Int = 0): Long {
        if (depth > 4) return 0L
        return engine.safHelper.listChildren(dir.treeUri, dir.documentId).sumOf { child ->
            if (child.isDirectory) computeSafSize(
                NodeRef.SafDoc(child.treeUri, child.documentId, child.name, true),
                depth + 1
            ) else child.sizeBytes
        }
    }

    fun searchRecursive(
        rootRef: NodeRef,
        nameQuery: String,
        contentQuery: String,
        maxResults: Int = 150
    ): List<SearchHit> {
        val hits = mutableListOf<SearchHit>()
        val nq = nameQuery.trim()
        val cq = contentQuery.trim()
        if (nq.isEmpty() && cq.isEmpty()) return emptyList()

        when (rootRef) {
            is NodeRef.LocalFile -> searchLocal(File(rootRef.path), nq, cq, hits, maxResults)
            is NodeRef.SafDoc -> searchSaf(rootRef, nq, cq, hits, maxResults, 0)
            is NodeRef.VirtualRoot -> {
                searchLocal(engine.appFilesDir, nq, cq, hits, maxResults)
                engine.appExternalDir?.let {
                    if (hits.size < maxResults) searchLocal(it, nq, cq, hits, maxResults)
                }
            }
            else -> Unit
        }
        return hits
    }

    private fun searchLocal(
        dir: File,
        nq: String,
        cq: String,
        hits: MutableList<SearchHit>,
        maxResults: Int
    ) {
        if (!dir.exists() || !dir.canRead()) return
        val visitedCanonicals = HashSet<String>(256)
        val queue = java.util.ArrayDeque<Pair<File, Int>>()
        visitedCanonicals.add(runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath))
        queue.add(dir to 0)
        var scanned = 0
        val maxScanNodes = 150_000
        while (queue.isNotEmpty() && hits.size < maxResults && scanned < maxScanNodes) {
            val (currentDir, depth) = queue.removeFirst()
            val list = currentDir.listFiles() ?: continue
            for (item in list) {
                if (hits.size >= maxResults || scanned >= maxScanNodes) break
                scanned++
                val name = item.name
                if (name == ".xplorer_trash" || name == ".xplorer_vault") continue
                val isDir = item.isDirectory
                if (isDir && depth < 64) {
                    val canon = runCatching { item.canonicalPath }.getOrDefault(item.absolutePath)
                    if (visitedCanonicals.add(canon)) {
                        queue.add(item to (depth + 1))
                    }
                }
                val nameOk = nq.isEmpty() || name.contains(nq, ignoreCase = true)
                if (!nameOk) continue
                var matchedLine: String? = null
                if (cq.isNotEmpty()) {
                    if (isDir || item.length() > 2 * 1024 * 1024 || !Formatters.isTextName(name)) {
                        continue
                    }
                    matchedLine = runCatching {
                        item.bufferedReader().useLines { lines ->
                            lines.firstOrNull { it.contains(cq, ignoreCase = true) }?.trim()?.take(120)
                        }
                    }.getOrNull()
                    if (matchedLine == null) continue
                }
                hits.add(
                    SearchHit(
                        name = name,
                        pathDisplay = item.absolutePath,
                        sizeBytes = if (isDir) 0L else item.length(),
                        lastModified = item.lastModified(),
                        isDirectory = isDir,
                        mimeType = if (isDir) "" else Formatters.guessMimeType(name),
                        matchedLinePreview = matchedLine,
                        nodeRef = NodeRef.LocalFile(item.absolutePath)
                    )
                )
            }
        }
    }

    private fun searchSaf(
        dir: NodeRef.SafDoc,
        nq: String,
        cq: String,
        hits: MutableList<SearchHit>,
        maxResults: Int,
        depth: Int
    ) {
        if (depth > 5 || hits.size >= maxResults) return
        val children = engine.safHelper.listChildren(dir.treeUri, dir.documentId)
        for (child in children) {
            if (hits.size >= maxResults) break
            val ref = NodeRef.SafDoc(child.treeUri, child.documentId, child.name, child.isDirectory, child.mimeType)
            val nameOk = nq.isEmpty() || child.name.contains(nq, ignoreCase = true)
            if (nameOk && cq.isEmpty()) {
                hits.add(
                    SearchHit(
                        name = child.name,
                        pathDisplay = "${dir.displayName}/${child.name}",
                        sizeBytes = child.sizeBytes,
                        lastModified = child.lastModified,
                        isDirectory = child.isDirectory,
                        mimeType = child.mimeType,
                        matchedLinePreview = null,
                        nodeRef = ref
                    )
                )
            } else if (!child.isDirectory && nameOk && cq.isNotEmpty() && child.sizeBytes <= 1024 * 1024 && Formatters.isTextName(child.name, child.mimeType)) {
                val text = readTextContent(ref, 512 * 1024)
                val line = text.lineSequence().firstOrNull { it.contains(cq, ignoreCase = true) }?.trim()?.take(120)
                if (line != null) {
                    hits.add(
                        SearchHit(
                            name = child.name,
                            pathDisplay = "${dir.displayName}/${child.name}",
                            sizeBytes = child.sizeBytes,
                            lastModified = child.lastModified,
                            isDirectory = false,
                            mimeType = child.mimeType,
                            matchedLinePreview = line,
                            nodeRef = ref
                        )
                    )
                }
            }
            if (child.isDirectory) {
                searchSaf(ref, nq, cq, hits, maxResults, depth + 1)
            }
        }
    }
}
