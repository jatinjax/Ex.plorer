package com.example.data

import com.example.model.DiskMapNode
import com.example.model.NodeRef
import java.io.File
import java.util.ArrayDeque

/**
 * Symlink-safe, memory-bounded storage analyzer with LargeStorageCache integration.
 * Prevents StackOverflowError, symlink infinite loops, and OutOfMemoryError on directories
 * containing tens or hundreds of thousands of files by:
 * - Tracking visited canonical directory paths to break symlink cycles.
 * - Using iterative BFS for deep subtrees (> MAX_TREE_DEPTH).
 * - Aggregating long-tail leaf files beyond [MAX_CHILDREN_PER_NODE] into a single summary bucket
 *   while preserving 100% accurate total bytes and total file count.
 */
class DiskMapAnalyzer(private val engine: FileSystemEngine) {

    companion object {
        private const val MAX_TREE_DEPTH = 6
        private const val MAX_DEEP_WALK_DEPTH = 48
        private const val MAX_CHILDREN_PER_NODE = 200
        private const val MAX_TOTAL_SCANNED_NODES = 250_000

        /**
         * Pure-JVM testable local analyzer entry point.
         */
        fun analyzeLocalSafe(
            rootFile: File,
            useCache: Boolean = true
        ): DiskMapNode {
            if (!rootFile.exists()) {
                return DiskMapNode(
                    name = rootFile.name.ifBlank { rootFile.absolutePath },
                    path = rootFile.absolutePath,
                    sizeBytes = 0L,
                    isDirectory = rootFile.isDirectory,
                    itemCount = 0,
                    children = emptyList(),
                    nodeRef = NodeRef.LocalFile(rootFile.absolutePath)
                )
            }
            val mtime = rootFile.lastModified()
            if (useCache && rootFile.isDirectory && mtime > 0L) {
                LargeStorageCache.getDiskMap(rootFile.absolutePath, mtime)?.let { return it }
            }
            val visitedCanonicals = HashSet<String>(1024)
            val scannedCounter = IntArray(1)
            val result = analyzeLocalInternal(rootFile, 0, visitedCanonicals, scannedCounter)
            if (useCache && rootFile.isDirectory && mtime > 0L && !Thread.currentThread().isInterrupted) {
                LargeStorageCache.putDiskMap(rootFile.absolutePath, mtime, result)
            }
            return result
        }

        private fun analyzeLocalInternal(
            file: File,
            depth: Int,
            visitedCanonicals: HashSet<String>,
            scannedCounter: IntArray
        ): DiskMapNode {
            if (Thread.currentThread().isInterrupted || scannedCounter[0] >= MAX_TOTAL_SCANNED_NODES) {
                return DiskMapNode(
                    name = file.name.ifBlank { file.absolutePath },
                    path = file.absolutePath,
                    sizeBytes = 0L,
                    isDirectory = file.isDirectory,
                    itemCount = 0,
                    children = emptyList(),
                    nodeRef = NodeRef.LocalFile(file.absolutePath)
                )
            }
            if (!file.exists()) {
                return DiskMapNode(
                    name = file.name,
                    path = file.absolutePath,
                    sizeBytes = 0L,
                    isDirectory = false,
                    itemCount = 0,
                    children = emptyList(),
                    nodeRef = NodeRef.LocalFile(file.absolutePath)
                )
            }
            if (file.isFile) {
                scannedCounter[0]++
                return DiskMapNode(
                    name = file.name,
                    path = file.absolutePath,
                    sizeBytes = file.length().coerceAtLeast(0L),
                    isDirectory = false,
                    itemCount = 1,
                    children = emptyList(),
                    nodeRef = NodeRef.LocalFile(file.absolutePath)
                )
            }

            // Symlink cycle protection via canonical directory path
            val canonical = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
            if (!visitedCanonicals.add(canonical)) {
                return DiskMapNode(
                    name = file.name.ifBlank { file.absolutePath },
                    path = file.absolutePath,
                    sizeBytes = 0L,
                    isDirectory = true,
                    itemCount = 0,
                    children = emptyList(),
                    nodeRef = NodeRef.LocalFile(file.absolutePath)
                )
            }

            if (depth >= MAX_TREE_DEPTH) {
                val (totalSize, totalFiles) = sumSubtreeIterative(file, visitedCanonicals, scannedCounter)
                return DiskMapNode(
                    name = file.name.ifBlank { file.absolutePath },
                    path = file.absolutePath,
                    sizeBytes = totalSize,
                    isDirectory = true,
                    itemCount = totalFiles,
                    children = emptyList(),
                    nodeRef = NodeRef.LocalFile(file.absolutePath)
                )
            }

            val rawChildren = file.listFiles() ?: emptyArray()
            val dirs = ArrayList<DiskMapNode>()
            val files = ArrayList<DiskMapNode>()
            var totalBytes = 0L
            var totalItems = 0

            for (child in rawChildren) {
                if (Thread.currentThread().isInterrupted || scannedCounter[0] >= MAX_TOTAL_SCANNED_NODES) break
                val name = child.name
                if (name == ".xplorer_trash" || name == ".xplorer_vault") continue
                if (child.isDirectory) {
                    val dirNode = analyzeLocalInternal(child, depth + 1, visitedCanonicals, scannedCounter)
                    dirs.add(dirNode)
                    totalBytes += dirNode.sizeBytes
                    totalItems += dirNode.itemCount
                } else {
                    scannedCounter[0]++
                    val len = child.length().coerceAtLeast(0L)
                    totalBytes += len
                    totalItems += 1
                    files.add(
                        DiskMapNode(
                            name = name,
                            path = child.absolutePath,
                            sizeBytes = len,
                            isDirectory = false,
                            itemCount = 1,
                            children = emptyList(),
                            nodeRef = NodeRef.LocalFile(child.absolutePath)
                        )
                    )
                }
            }

            val allChildren = ArrayList<DiskMapNode>(dirs.size + files.size)
            allChildren.addAll(dirs)
            allChildren.addAll(files)
            allChildren.sortByDescending { it.sizeBytes }

            val boundedChildren = if (allChildren.size <= MAX_CHILDREN_PER_NODE) {
                allChildren
            } else {
                val kept = ArrayList<DiskMapNode>(MAX_CHILDREN_PER_NODE + 1)
                for (i in 0 until MAX_CHILDREN_PER_NODE) {
                    kept.add(allChildren[i])
                }
                var restBytes = 0L
                var restItems = 0
                var restNodes = 0
                for (i in MAX_CHILDREN_PER_NODE until allChildren.size) {
                    val tail = allChildren[i]
                    restBytes += tail.sizeBytes
                    restItems += if (tail.isDirectory) tail.itemCount else 1
                    restNodes++
                }
                kept.add(
                    DiskMapNode(
                        name = "Other items ($restNodes)",
                        path = file.absolutePath,
                        sizeBytes = restBytes,
                        isDirectory = false,
                        itemCount = restItems,
                        children = emptyList(),
                        nodeRef = NodeRef.LocalFile(file.absolutePath)
                    )
                )
                kept
            }

            return DiskMapNode(
                name = file.name.ifBlank { file.absolutePath },
                path = file.absolutePath,
                sizeBytes = totalBytes,
                isDirectory = true,
                itemCount = totalItems,
                children = boundedChildren,
                nodeRef = NodeRef.LocalFile(file.absolutePath)
            )
        }

        private fun sumSubtreeIterative(
            rootDir: File,
            visitedCanonicals: HashSet<String>,
            scannedCounter: IntArray
        ): Pair<Long, Int> {
            var bytes = 0L
            var filesCount = 0
            val queue = ArrayDeque<Pair<File, Int>>()
            queue.add(rootDir to 0)
            while (queue.isNotEmpty()) {
                if (Thread.currentThread().isInterrupted || scannedCounter[0] >= MAX_TOTAL_SCANNED_NODES) break
                val (dir, d) = queue.removeFirst()
                val children = dir.listFiles() ?: continue
                for (child in children) {
                    if (scannedCounter[0] >= MAX_TOTAL_SCANNED_NODES) break
                    val name = child.name
                    if (name == ".xplorer_trash" || name == ".xplorer_vault") continue
                    if (child.isDirectory) {
                        if (d < MAX_DEEP_WALK_DEPTH) {
                            val canon = runCatching { child.canonicalPath }.getOrDefault(child.absolutePath)
                            if (visitedCanonicals.add(canon)) {
                                queue.add(child to (d + 1))
                            }
                        }
                    } else {
                        scannedCounter[0]++
                        bytes += child.length().coerceAtLeast(0L)
                        filesCount++
                    }
                }
            }
            return bytes to filesCount
        }
    }

    fun analyze(rootRef: NodeRef): DiskMapNode {
        return when (rootRef) {
            is NodeRef.LocalFile -> analyzeLocalSafe(File(rootRef.path), useCache = true)
            is NodeRef.SafDoc -> analyzeSaf(rootRef, 0)
            else -> {
                val appNode = analyzeLocalSafe(engine.appFilesDir, useCache = true)
                val extNode = engine.appExternalDir?.let { analyzeLocalSafe(it, useCache = true) }
                val children = listOfNotNull(appNode, extNode).sortedByDescending { it.sizeBytes }
                DiskMapNode(
                    name = "Storage Overview",
                    path = "Root",
                    sizeBytes = children.sumOf { it.sizeBytes },
                    isDirectory = true,
                    itemCount = children.sumOf { it.itemCount },
                    children = children,
                    nodeRef = rootRef
                )
            }
        }
    }

    private fun analyzeSaf(dir: NodeRef.SafDoc, depth: Int): DiskMapNode {
        if (depth > 4) {
            return DiskMapNode(dir.displayName, dir.documentId, 0L, true, 0, emptyList(), dir)
        }
        val entries = engine.safHelper.listChildren(dir.treeUri, dir.documentId)
        val childNodes = entries.map { entry ->
            val ref = NodeRef.SafDoc(entry.treeUri, entry.documentId, entry.name, entry.isDirectory, entry.mimeType)
            if (entry.isDirectory) {
                analyzeSaf(ref, depth + 1)
            } else {
                DiskMapNode(
                    name = entry.name,
                    path = entry.documentId,
                    sizeBytes = entry.sizeBytes,
                    isDirectory = false,
                    itemCount = 1,
                    children = emptyList(),
                    nodeRef = ref
                )
            }
        }.sortedByDescending { it.sizeBytes }
        val totalBytes = childNodes.sumOf { it.sizeBytes }
        val totalItems = childNodes.sumOf { if (it.isDirectory) it.itemCount else 1 }
        val bounded = if (childNodes.size <= MAX_CHILDREN_PER_NODE) childNodes else {
            val head = childNodes.take(MAX_CHILDREN_PER_NODE)
            val tail = childNodes.drop(MAX_CHILDREN_PER_NODE)
            head + DiskMapNode(
                name = "Other items (${tail.size})",
                path = dir.documentId,
                sizeBytes = tail.sumOf { it.sizeBytes },
                isDirectory = false,
                itemCount = tail.sumOf { if (it.isDirectory) it.itemCount else 1 },
                children = emptyList(),
                nodeRef = dir
            )
        }
        return DiskMapNode(
            name = dir.displayName,
            path = dir.documentId,
            sizeBytes = totalBytes,
            isDirectory = true,
            itemCount = totalItems,
            children = bounded,
            nodeRef = dir
        )
    }
}
