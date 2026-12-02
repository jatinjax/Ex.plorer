package com.example

import com.example.data.ZipTreeHelper
import com.example.util.Formatters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileInputStream
import java.nio.file.Files

class ExampleUnitTest {
    @Test
    fun formatBytes_formatsReadableUnits() {
        assertEquals("512 B", Formatters.formatBytes(512))
        assertEquals("1.0 KB", Formatters.formatBytes(1024))
        assertEquals("2.0 MB", Formatters.formatBytes(2L * 1024 * 1024))
    }

    @Test
    fun zipTreeHelper_compressListAndExtract() {
        val tempRoot = Files.createTempDirectory("xplorer_zip_test").toFile()
        try {
            val folder = File(tempRoot, "docs").apply { mkdirs() }
            val fileA = File(folder, "readme.md").apply { writeText("# X-Plorer") }
            val zipFile = File(tempRoot, "bundle.zip")

            val count = ZipTreeHelper.compressLocalFilesToZip(listOf(folder), zipFile)
            assertEquals(1, count)
            assertTrue(zipFile.exists())

            val rootEntries = ZipTreeHelper.listEntriesAt({ FileInputStream(zipFile) }, "")
            assertEquals(1, rootEntries.size)
            assertEquals("docs", rootEntries[0].name)
            assertTrue(rootEntries[0].isDirectory)

            val innerEntries = ZipTreeHelper.listEntriesAt({ FileInputStream(zipFile) }, "docs/")
            assertEquals(1, innerEntries.size)
            assertEquals("readme.md", innerEntries[0].name)

            val readBytes = ZipTreeHelper.readEntryBytes({ FileInputStream(zipFile) }, "docs/readme.md")
            assertEquals("# X-Plorer", readBytes?.toString(Charsets.UTF_8))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun qrMatrixGenerator_producesValidFinderPatternsAndSizes() {
        val shortMatrix = com.example.data.QrMatrixGenerator.encode("http://10.0.0.2:53317")
        assertTrue(shortMatrix.size >= 21)
        assertEquals(shortMatrix.size, shortMatrix[0].size)

        val longerMatrix = com.example.data.QrMatrixGenerator.encode("http://192.168.100.200:53317/?pin=9999")
        assertTrue(longerMatrix.size >= 25)
        val n = longerMatrix.size
        // Top-left, top-right, bottom-left 7x7 finder center modules are dark
        assertTrue(longerMatrix[3][3])
        assertTrue(longerMatrix[3][n - 4])
        assertTrue(longerMatrix[n - 4][3])
        // Outer dark ring of top-left finder
        assertTrue(longerMatrix[0][0])
        assertTrue(longerMatrix[0][6])
        assertTrue(longerMatrix[6][0])
        assertTrue(!longerMatrix[1][1])
    }

    @Test
    fun zipTreeHelper_blocksZipSlipEntries() {
        val tempRoot = Files.createTempDirectory("xplorer_zipslip_test").toFile()
        try {
            val zipFile = File(tempRoot, "malicious.zip")
            java.util.zip.ZipOutputStream(zipFile.outputStream()).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("../escaped.txt"))
                zos.write("bad".toByteArray())
                zos.closeEntry()
                zos.putNextEntry(java.util.zip.ZipEntry("safe.txt"))
                zos.write("ok".toByteArray())
                zos.closeEntry()
            }
            val destDir = File(tempRoot, "out").apply { mkdirs() }
            val count = ZipTreeHelper.extractAllToLocalDir({ FileInputStream(zipFile) }, destDir)
            assertEquals(1, count)
            assertTrue(File(destDir, "safe.txt").exists())
            assertTrue(!File(tempRoot, "escaped.txt").exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
