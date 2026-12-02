package com.example.util

import android.webkit.MimeTypeMap
import com.example.model.NodeIconType
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

object Formatters {

    fun formatBytes(bytes: Long): String {
        if (bytes < 0) return "—"
        if (bytes < 1024) return "$bytes B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceAtMost(units.lastIndex)
        val value = bytes / 1024.0.pow(digitGroups.toDouble())
        return if (value >= 100) {
            String.format(Locale.US, "%.0f %s", value, units[digitGroups])
        } else {
            String.format(Locale.US, "%.1f %s", value, units[digitGroups])
        }
    }

    fun formatDate(timestampMs: Long): String {
        if (timestampMs <= 0L) return ""
        return SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(timestampMs))
    }

    fun formatFullDate(timestampMs: Long): String {
        if (timestampMs <= 0L) return "Unknown"
        return SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(timestampMs))
    }

    fun guessMimeType(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext.isEmpty()) return "application/octet-stream"
        return when (ext) {
            "md", "markdown" -> "text/markdown"
            "txt", "kt", "kts", "java", "py", "js", "ts", "tsx", "jsx", "c", "cpp", "h", "hpp",
            "rs", "go", "sh", "bash", "yaml", "yml", "toml", "ini", "conf", "cfg", "log",
            "properties", "gradle", "sql", "csv" -> "text/plain"
            "json" -> "application/json"
            "xml", "svg" -> "text/xml"
            "html", "htm" -> "text/html"
            "apk" -> "application/vnd.android.package-archive"
            "zip", "jar" -> "application/zip"
            "rar" -> "application/vnd.rar"
            "7z" -> "application/x-7z-compressed"
            "pdf" -> "application/pdf"
            "doc" -> "application/msword"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "docm" -> "application/vnd.ms-word.document.macroEnabled.12"
            "dotx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.template"
            "rtf" -> "application/rtf"
            "ppt" -> "application/vnd.ms-powerpoint"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "pptm" -> "application/vnd.ms-powerpoint.presentation.macroEnabled.12"
            "ppsx" -> "application/vnd.openxmlformats-officedocument.presentationml.slideshow"
            "xls" -> "application/vnd.ms-excel"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "xlsm" -> "application/vnd.ms-excel.sheet.macroEnabled.12"
            else -> runCatching { MimeTypeMap.getSingleton()?.getMimeTypeFromExtension(ext) }.getOrNull()
                ?: "application/octet-stream"
        }
    }

    fun isRarName(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext == "rar"
    }

    fun is7zName(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext == "7z"
    }

    fun isPdfName(name: String, mimeType: String = ""): Boolean {
        if (mimeType.equals("application/pdf", ignoreCase = true)) return true
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext == "pdf"
    }

    fun isWordName(name: String, mimeType: String = ""): Boolean {
        val m = mimeType.lowercase(Locale.ROOT)
        if (m == "application/msword" ||
            m == "application/rtf" ||
            m == "text/rtf" ||
            m.startsWith("application/vnd.openxmlformats-officedocument.wordprocessingml") ||
            m.startsWith("application/vnd.ms-word")
        ) return true
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in setOf("doc", "docx", "docm", "dotx", "rtf")
    }

    fun isPowerPointName(name: String, mimeType: String = ""): Boolean {
        val m = mimeType.lowercase(Locale.ROOT)
        if (m == "application/vnd.ms-powerpoint" ||
            m.startsWith("application/vnd.openxmlformats-officedocument.presentationml") ||
            m.startsWith("application/vnd.ms-powerpoint")
        ) return true
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in setOf("ppt", "pptx", "pptm", "ppsx")
    }

    fun isExcelName(name: String, mimeType: String = ""): Boolean {
        val m = mimeType.lowercase(Locale.ROOT)
        if (m == "application/vnd.ms-excel" ||
            m.startsWith("application/vnd.openxmlformats-officedocument.spreadsheetml") ||
            m.startsWith("application/vnd.ms-excel")
        ) return true
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in setOf("xls", "xlsx", "xlsm")
    }

    fun isOfficeDocumentName(name: String, mimeType: String = ""): Boolean {
        return isWordName(name, mimeType) ||
            isPowerPointName(name, mimeType) ||
            isExcelName(name, mimeType)
    }

    fun isPrintableDocumentName(name: String, mimeType: String = ""): Boolean {
        return isPdfName(name, mimeType) ||
            isOfficeDocumentName(name, mimeType) ||
            isTextName(name, mimeType)
    }

    fun isArchiveName(name: String, openApkAsZip: Boolean = true): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext == "zip" || ext == "jar" || ext == "rar" || ext == "7z" || (openApkAsZip && ext == "apk")
    }

    fun isTextName(name: String, mimeType: String = ""): Boolean {
        if (mimeType.startsWith("text/") || mimeType == "application/json" || mimeType == "application/xml") {
            return true
        }
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in setOf(
            "txt", "md", "markdown", "json", "xml", "html", "htm", "css", "js", "ts", "tsx",
            "jsx", "kt", "kts", "java", "py", "c", "cpp", "h", "hpp", "rs", "go", "sh",
            "yaml", "yml", "toml", "ini", "conf", "cfg", "log", "properties", "gradle",
            "sql", "csv", "svg", "gitignore", "env", "pro", "bat"
        )
    }

    fun isImageName(name: String, mimeType: String = ""): Boolean {
        if (mimeType.startsWith("image/")) return true
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif")
    }

    fun isAudioName(name: String, mimeType: String = ""): Boolean {
        if (mimeType.startsWith("audio/")) return true
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in setOf("mp3", "wav", "ogg", "m4a", "flac", "aac", "opus")
    }

    fun isVideoName(name: String, mimeType: String = ""): Boolean {
        if (mimeType.startsWith("video/")) return true
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in setOf("mp4", "mkv", "webm", "avi", "mov", "3gp", "m4v")
    }

    fun classifyFileIcon(name: String, isDir: Boolean, mimeType: String = ""): NodeIconType {
        if (isDir) return NodeIconType.FOLDER
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when {
            ext == "apk" -> NodeIconType.APK
            isArchiveName(name) -> NodeIconType.ARCHIVE
            isImageName(name, mimeType) -> NodeIconType.IMAGE
            isAudioName(name, mimeType) -> NodeIconType.AUDIO
            isVideoName(name, mimeType) -> NodeIconType.VIDEO
            ext == "pdf" -> NodeIconType.PDF_DOC
            isWordName(name, mimeType) -> NodeIconType.WORD_DOC
            isPowerPointName(name, mimeType) -> NodeIconType.PPT_DOC
            isExcelName(name, mimeType) -> NodeIconType.EXCEL_DOC
            isTextName(name, mimeType) -> NodeIconType.TEXT_CODE
            else -> NodeIconType.BINARY
        }
    }

    fun sha256String(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
