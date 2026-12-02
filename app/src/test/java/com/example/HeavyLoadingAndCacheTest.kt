package com.example

import com.example.data.DiskMapAnalyzer
import com.example.data.FileSystemEngine
import com.example.data.LargeStorageCache
import com.example.data.ZipTreeHelper
import com.example.model.AppPreferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class HeavyLoadingAndCacheTest {

    private lateinit var tempRoot: File
    private lateinit var cacheRoot: File

    @Before
    fun setUp() {
        tempRoot = Files.createTempDirectory("xplorer_heavy_test_").toFile()
        cacheRoot = File(tempRoot, "_cache").apply { mkdirs() }
        LargeStorageCache.init(cacheRoot)
        LargeStorageCache.clearAll()
    }

    @After
    fun tearDown() {
        LargeStorageCache.clearAll()
        tempRoot.deleteRecursively()
    }

    @Test
    fun massiveDirectory_10000Files_usesRamAndDiskSpilloverCache_andInvalidatesOnMutation() {
        val bigDir = File(tempRoot, "massive_10k").apply { mkdirs() }
        val totalFiles = 10_000
        for (i in 0 until totalFiles) {
            File(bigDir, "file_%05d.txt".format(i)).createNewFile()
        }

        val prefs = AppPreferences(
            showHiddenFiles = false,
            showFolderDetails = true,
            showMediaDetails = true
        )

        // 1. Cold scan populates Tier 1 (RAM) + Tier 2 (Disk snapshot since >= 1,200 items)
        val cold = FileSystemEngine.listLocalDirFast(bigDir, prefs, useCache = true)
        assertEquals(totalFiles, cold.size)

        val statsAfterCold = LargeStorageCache.getStats()
        assertTrue("Expected RAM cache to hold >= 10,000 entries", statsAfterCold.cachedDirEntries >= totalFiles)
        assertTrue("Expected Tier 2 disk snapshot to be written for 10,000-file folder", statsAfterCold.diskSnapshotsCount >= 1)

        // 2. Warm RAM hit
        val hitsBeforeRam = LargeStorageCache.getStats().hits
        val warmRam = FileSystemEngine.listLocalDirFast(bigDir, prefs, useCache = true)
        assertEquals(totalFiles, warmRam.size)
        assertTrue("Expected RAM cache hit", LargeStorageCache.getStats().hits > hitsBeforeRam)

        // 3. Simulate low-memory RAM eviction -> Tier 2 disk snapshot should serve and re-promote
        LargeStorageCache.clearAllMemory()
        assertEquals(0, LargeStorageCache.getStats().cachedDirEntries)
        val hitsBeforeDisk = LargeStorageCache.getStats().hits
        val fromDiskSnapshot = FileSystemEngine.listLocalDirFast(bigDir, prefs, useCache = true)
        assertEquals(totalFiles, fromDiskSnapshot.size)
        assertTrue("Expected Tier 2 disk spillover hit", LargeStorageCache.getStats().hits > hitsBeforeDisk)
        assertTrue("Expected disk snapshot to re-promote into RAM", LargeStorageCache.getStats().cachedDirEntries >= totalFiles)

        // 4. Mutate directory + invalidate -> must reflect 10,001st file immediately
        File(bigDir, "brand_new_file.txt").writeText("hello")
        LargeStorageCache.invalidateDirectory(bigDir.absolutePath)
        val refreshed = FileSystemEngine.listLocalDirFast(bigDir, prefs, useCache = true)
        assertEquals(totalFiles + 1, refreshed.size)
        assertTrue(refreshed.any { it.name == "brand_new_file.txt" })
    }

    @Test
    fun largeZipArchive_3000Entries_usesRandomAccessAndCachesToc() {
        val zipFile = File(tempRoot, "large_3k.zip")
        val folderCount = 15
        val filesPerFolder = 200 // 3,000 entries total
        ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile), 64 * 1024)).use { zos ->
            val payload = "sample".toByteArray()
            for (d in 0 until folderCount) {
                for (f in 0 until filesPerFolder) {
                    zos.putNextEntry(ZipEntry("dir_%02d/item_%04d.dat".format(d, f)))
                    zos.write(payload)
                    zos.closeEntry()
                }
            }
        }

        // First call parses via random-access ZipFile and caches full 3,000-entry TOC
        val rootEntries = ZipTreeHelper.listEntriesAt(
            openArchiveStream = { FileInputStream(zipFile) },
            parentDirPath = "",
            localFileHint = zipFile
        )
        assertEquals(folderCount, rootEntries.size)
        assertTrue(rootEntries.all { it.isDirectory })
        assertTrue("Archive TOC should be cached", LargeStorageCache.getStats().cachedArchiveEntries >= folderCount * filesPerFolder)

        // Subsequent subfolder navigations hit TOC cache without re-opening archive stream
        val hitsBefore = LargeStorageCache.getStats().hits
        val subEntries = ZipTreeHelper.listEntriesAt(
            openArchiveStream = { error("Should not stream when cached TOC is available") },
            parentDirPath = "dir_07/",
            localFileHint = zipFile
        )
        assertEquals(filesPerFolder, subEntries.size)
        assertTrue("Expected archive TOC cache hit", LargeStorageCache.getStats().hits > hitsBefore)
    }

    @Test
    fun diskMapAnalyzer_handlesCircularSymlinkAndAggregatesLargeLeafFolderWithoutOom() {
        val rootDir = File(tempRoot, "diskmap_heavy").apply { mkdirs() }
        val payload = ByteArray(128) { 42 }
        val fileCount = 600
        for (i in 0 until fileCount) {
            File(rootDir, "doc_%04d.bin".format(i)).writeBytes(payload)
        }
        val subDir = File(rootDir, "nested").apply { mkdirs() }
        File(subDir, "inside.bin").writeBytes(payload)
        // Create circular symlink nested/loop -> rootDir
        runCatching {
            Files.createSymbolicLink(File(subDir, "loop").toPath(), rootDir.toPath())
        }

        val node = DiskMapAnalyzer.analyzeLocalSafe(rootDir, useCache = true)
        val expectedBytes = (fileCount + 1).toLong() * payload.size.toLong()
        assertEquals(fileCount + 1, node.itemCount)
        assertEquals(expectedBytes, node.sizeBytes)
        // Leaf aggregation bounds UI child nodes to 200 + 1 summary bucket
        assertTrue("Children must be bounded to prevent OOM/UI freeze", node.children.size <= 201)
        assertTrue(
            "Expected long-tail summary bucket",
            node.children.any { it.name.startsWith("Other items (") }
        )

        // Second call hits DiskMap cache
        val hitsBefore = LargeStorageCache.getStats().hits
        val cachedNode = DiskMapAnalyzer.analyzeLocalSafe(rootDir, useCache = true)
        assertEquals(node.sizeBytes, cachedNode.sizeBytes)
        assertTrue("Expected DiskMap cache hit", LargeStorageCache.getStats().hits > hitsBefore)
    }

    @Test
    fun trimMemory_evictsRamGracefullyWithoutCrashing() {
        val dir1 = File(tempRoot, "trim_a").apply { mkdirs() }
        val dir2 = File(tempRoot, "trim_b").apply { mkdirs() }
        for (i in 0 until 200) {
            File(dir1, "a_$i.txt").createNewFile()
            File(dir2, "b_$i.txt").createNewFile()
        }
        val prefs = AppPreferences()
        FileSystemEngine.listLocalDirFast(dir1, prefs, useCache = true)
        FileSystemEngine.listLocalDirFast(dir2, prefs, useCache = true)
        assertEquals(400, LargeStorageCache.getStats().cachedDirEntries)

        // Moderate memory pressure trims to half
        LargeStorageCache.onTrimMemory(10)
        assertTrue(LargeStorageCache.getStats().cachedDirEntries <= 200)

        // Complete memory pressure evicts all RAM cleanly
        LargeStorageCache.onTrimMemory(80)
        assertEquals(0, LargeStorageCache.getStats().cachedDirEntries)
    }

    @Test
    fun persistentDiskCache_survivesAppRestart_andDetectsNewlyAddedFile() {
        val docsDir = File(tempRoot, "Documents").apply { mkdirs() }
        val initialCount = 60 // Regular browsed folder (>= 40 items)
        for (i in 0 until initialCount) {
            File(docsDir, "report_%03d.pdf".format(i)).createNewFile()
        }

        val prefs = AppPreferences(
            showHiddenFiles = false,
            showFolderDetails = true,
            showMediaDetails = true
        )

        // 1. Initial browse populates RAM + persistent disk snapshot
        val firstLoad = FileSystemEngine.listLocalDirFast(docsDir, prefs, useCache = true)
        assertEquals(initialCount, firstLoad.size)
        assertTrue(
            "Expected persistent disk snapshot for 60-file folder",
            LargeStorageCache.getStats().diskSnapshotsCount >= 1
        )

        // 2. Simulate app close & reopen: wipe RAM completely and re-init against same persistent dir
        LargeStorageCache.clearAllMemory()
        LargeStorageCache.init(cacheRoot)
        assertEquals(0, LargeStorageCache.getStats().cachedDirEntries)

        val hitsBeforeRestartLoad = LargeStorageCache.getStats().hits
        val afterRestart = FileSystemEngine.listLocalDirFast(docsDir, prefs, useCache = true)
        assertEquals(initialCount, afterRestart.size)
        assertTrue(
            "Expected instant disk cache hit after simulated app restart",
            LargeStorageCache.getStats().hits > hitsBeforeRestartLoad
        )

        // 3. Simulate a newly added file created while app was closed (updates directory mtime)
        val newFile = File(docsDir, "newly_added_photo.jpg").apply { writeText("new") }
        // Advance directory mtime explicitly to guarantee mtime change on coarse filesystems
        docsDir.setLastModified(docsDir.lastModified() + 5_000L)

        LargeStorageCache.clearAllMemory()
        LargeStorageCache.init(cacheRoot)
        val afterNewFile = FileSystemEngine.listLocalDirFast(docsDir, prefs, useCache = true)
        assertEquals(initialCount + 1, afterNewFile.size)
        assertTrue(
            "Expected newly added file to be picked up automatically",
            afterNewFile.any { it.name == newFile.name }
        )
    }
}
