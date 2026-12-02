package com.example.data

import android.content.Context
import android.graphics.BitmapFactory
import com.example.model.IndexedFileEntry
import com.example.model.NodeIconType
import com.example.model.NodeRef
import com.example.model.ParsedOfficeDocument
import com.example.model.SearchHit
import com.example.model.UltraDatePreset
import com.example.model.UltraFileCategory
import com.example.model.UltraQuickPreview
import com.example.model.UltraSearchQuery
import com.example.model.UltraSearchResult
import com.example.model.UltraSizePreset
import com.example.model.UltraSortField
import com.example.model.UltraTargetType
import com.example.model.WordBlock
import com.example.util.Formatters
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.util.Locale
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException
import kotlin.math.max

/**
 * Query compiler, matcher, content scanner, quick previewer, and CSV/TXT exporter
 * for [UltraSearchEngine].
 */
internal class UltraSearchQueryMatcher(
    private val context: Context,
    private val engine: FileSystemEngine
) {
    companion object {
        private const val MAX_DISPLAY_HITS = 500
        private const val MAX_CONTENT_SCAN_BYTES = 1024 * 1024 // 1 MB for plain text content scan
        private const val MAX_OFFICE_SCAN_BYTES = 8 * 1024 * 1024 // 8 MB for Office doc content scan
        private const val DAY_MS = 24L * 60L * 60L * 1000L

        private val CODE_EXTENSIONS = setOf(
            "kt", "kts", "java", "py", "js", "ts", "tsx", "jsx", "c", "cpp", "h", "hpp",
            "rs", "go", "sh", "bash", "json", "xml", "yaml", "yml", "toml", "sql",
            "html", "htm", "css", "gradle", "properties", "pro", "bat"
        )
    }

    suspend fun executeQuery(
        entries: List<IndexedFileEntry>,
        query: UltraSearchQuery,
        nowMs: Long = System.currentTimeMillis()
    ): UltraSearchResult {
        val startMs = System.currentTimeMillis()
        val compiled = compileQueryMatcher(query)
        if (compiled.regexError != null) {
            return UltraSearchResult(
                hits = emptyList(),
                totalMatchedCount = 0,
                totalSizeBytes = 0L,
                searchDurationMs = System.currentTimeMillis() - startMs,
                regexError = compiled.regexError
            )
        }

        val excludeMatchers = compileExcludeMatchers(query.excludePattern, query.matchCase)
        val hasContentFilter = query.contentQuery.isNotBlank()
        val contentNeedle = query.contentQuery.trim()

        val matched = ArrayList<Pair<IndexedFileEntry, String?>>()
        var totalMatched = 0
        var totalSize = 0L

        for (entry in entries) {
            if (!query.includeHidden && entry.isHidden) continue
            if (!matchesTargetType(entry, query.targetType)) continue
            if (!matchesCategory(entry, query.category)) continue
            if (!matchesSizePreset(entry, query.sizePreset)) continue
            if (!matchesDatePreset(entry, query.datePreset, nowMs)) continue

            val targetText = if (query.matchFullPath) {
                if (query.matchCase) entry.fullPathDisplay else entry.fullPathLower
            } else {
                if (query.matchCase) entry.name else entry.nameLower
            }

            if (!compiled.matches(entry, targetText)) continue
            if (excludeMatchers.isNotEmpty() && excludeMatchers.any { it.invoke(entry) }) continue

            var snippet: String? = null
            if (hasContentFilter) {
                if (entry.isDirectory) continue
                currentCoroutineContext().ensureActive()
                snippet = searchInsideFileContent(entry, contentNeedle, query.matchCase) ?: continue
            }

            totalMatched++
            if (!entry.isDirectory) totalSize += entry.sizeBytes
            matched.add(entry to snippet)
            if (hasContentFilter && matched.size >= MAX_DISPLAY_HITS) break
        }

        val sorted = sortMatches(matched, query.sortField, query.sortAscending)
        val hits = sorted.take(MAX_DISPLAY_HITS).map { (e, snippet) ->
            SearchHit(
                name = e.name,
                pathDisplay = e.fullPathDisplay,
                sizeBytes = e.sizeBytes,
                lastModified = e.lastModified,
                isDirectory = e.isDirectory,
                mimeType = e.mimeType,
                matchedLinePreview = snippet,
                nodeRef = e.nodeRef
            )
        }

        return UltraSearchResult(
            hits = hits,
            totalMatchedCount = totalMatched,
            totalSizeBytes = totalSize,
            searchDurationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
            regexError = null
        )
    }

    /**
     * Extracts a simple lowercase token suitable for SQL LIKE fallback queries (e.g. MediaStore).
     */
    fun extractPrimaryLikeToken(query: UltraSearchQuery): String? {
        if (query.useRegex) return null
        val raw = query.nameQuery.trim()
        if (raw.isEmpty()) return null
        val tokens = tokenizeQuery(raw)
        for (tok in tokens) {
            if (tok.equals("OR", true) || tok.equals("AND", true) || tok.equals("NOT", true) || tok == "|") continue
            if (tok.startsWith("-") || tok.startsWith("!")) continue
            if (tok.startsWith("ext:", true)) {
                val ext = tok.substring(4).trim().trimStart('.')
                if (ext.isNotEmpty()) return ".$ext"
                continue
            }
            val cleaned = tok.replace("*", "").replace("?", "").trim()
            if (cleaned.length >= 2) return cleaned
        }
        return null
    }

    fun exportResultsToFile(hits: List<SearchHit>, asCsv: Boolean): Result<File> = runCatching {
        val baseDir = engine.appExternalDir ?: engine.appFilesDir
        val outDir = File(baseDir, "UltraSearch_Exports").apply { mkdirs() }
        val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(java.util.Date())
        val ext = if (asCsv) "csv" else "txt"
        val file = File(outDir, "search_results_$stamp.$ext")
        val content = if (asCsv) buildCsvExport(hits) else buildTxtExport(hits)
        file.writeText(content, Charsets.UTF_8)
        file
    }

    fun buildCsvExport(hits: List<SearchHit>): String = buildString {
        appendLine("Name,Path,Type,SizeBytes,SizeFormatted,Modified")
        hits.forEach { hit ->
            val type = if (hit.isDirectory) "Folder" else hit.name.substringAfterLast('.', "file").uppercase(Locale.US)
            val sizeFmt = if (hit.isDirectory) "" else Formatters.formatBytes(hit.sizeBytes)
            val mod = Formatters.formatFullDate(hit.lastModified)
            append(csvEscape(hit.name)).append(',')
            append(csvEscape(hit.pathDisplay)).append(',')
            append(csvEscape(type)).append(',')
            append(if (hit.isDirectory) 0 else hit.sizeBytes).append(',')
            append(csvEscape(sizeFmt)).append(',')
            appendLine(csvEscape(mod))
        }
    }

    fun buildTxtExport(hits: List<SearchHit>): String = buildString {
        hits.forEach { hit -> appendLine(hit.pathDisplay) }
    }

    fun loadQuickPreview(hit: SearchHit): UltraQuickPreview {
        if (hit.isDirectory) {
            val childCount = (hit.nodeRef as? NodeRef.LocalFile)?.let {
                File(it.path).listFiles()?.size ?: 0
            } ?: 0
            return UltraQuickPreview(summary = "Folder • $childCount direct item(s)")
        }

        return when {
            Formatters.isImageName(hit.name, hit.mimeType) -> {
                val bmp = runCatching {
                    engine.openInputStream(hit.nodeRef)?.use { inp ->
                        val bytes = inp.readBytes()
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                        var sample = 1
                        while (max(bounds.outWidth / sample, bounds.outHeight / sample) > 720) sample *= 2
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                    }
                }.getOrNull()
                UltraQuickPreview(
                    summary = "Image • ${Formatters.formatBytes(hit.sizeBytes)}",
                    imageBitmap = bmp
                )
            }
            Formatters.isOfficeDocumentName(hit.name, hit.mimeType) -> {
                val parsed = OfficeDocumentParser.parseFromNode(context, engine, hit.name, hit.nodeRef, hit.mimeType).getOrNull()
                val snippet = when (parsed) {
                    is ParsedOfficeDocument.WordDocument -> parsed.blocks
                        .filterIsInstance<WordBlock.Paragraph>()
                        .take(4)
                        .joinToString("\n") { it.plainText }
                        .take(500)
                    is ParsedOfficeDocument.PresentationDocument -> parsed.slides
                        .take(3)
                        .joinToString("\n") { "Slide ${it.number}: ${it.title.ifBlank { it.bodyParagraphs.firstOrNull()?.plainText.orEmpty() }}" }
                        .take(500)
                    is ParsedOfficeDocument.SpreadsheetDocument -> parsed.sheets.firstOrNull()?.let { sheet ->
                        sheet.rows.take(5).joinToString("\n") { row ->
                            row.take(5).joinToString(" | ") { it.value }
                        }.take(500)
                    }
                    null -> null
                }
                UltraQuickPreview(
                    summary = "${parsed?.kind?.label ?: "Office"} Document • ${Formatters.formatBytes(hit.sizeBytes)}",
                    textSnippet = snippet
                )
            }
            Formatters.isTextName(hit.name, hit.mimeType) -> {
                val text = runCatching {
                    engine.openInputStream(hit.nodeRef)?.use { inp ->
                        val buf = ByteArray(4096)
                        val r = inp.read(buf)
                        if (r > 0) String(buf, 0, r, Charsets.UTF_8).trim() else ""
                    }
                }.getOrNull()?.take(700)
                UltraQuickPreview(
                    summary = "Text / Code • ${Formatters.formatBytes(hit.sizeBytes)}",
                    textSnippet = text
                )
            }
            else -> UltraQuickPreview(
                summary = "${hit.mimeType.ifBlank { "File" }} • ${Formatters.formatBytes(hit.sizeBytes)}"
            )
        }
    }

    private class CompiledQuery(
        val regexError: String? = null,
        val rawRegex: Pattern? = null,
        val orGroups: List<List<QueryTerm>> = emptyList()
    ) {
        fun matches(entry: IndexedFileEntry, targetText: String): Boolean {
            if (rawRegex != null) return rawRegex.matcher(targetText).find()
            if (orGroups.isEmpty()) return true
            return orGroups.any { andTerms ->
                andTerms.all { term -> term.matches(entry, targetText) }
            }
        }
    }

    private sealed interface QueryTerm {
        val negated: Boolean
        fun matches(entry: IndexedFileEntry, targetText: String): Boolean

        data class ExtTerm(val extLower: String, override val negated: Boolean) : QueryTerm {
            override fun matches(entry: IndexedFileEntry, targetText: String): Boolean {
                val hit = !entry.isDirectory && entry.extension == extLower
                return if (negated) !hit else hit
            }
        }

        data class WildcardTerm(val pattern: Pattern, override val negated: Boolean) : QueryTerm {
            override fun matches(entry: IndexedFileEntry, targetText: String): Boolean {
                val hit = pattern.matcher(targetText).matches()
                return if (negated) !hit else hit
            }
        }

        data class SubstringTerm(val needle: String, override val negated: Boolean) : QueryTerm {
            override fun matches(entry: IndexedFileEntry, targetText: String): Boolean {
                val hit = targetText.contains(needle)
                return if (negated) !hit else hit
            }
        }
    }

    private fun compileQueryMatcher(query: UltraSearchQuery): CompiledQuery {
        val raw = query.nameQuery.trim()
        if (raw.isEmpty()) return CompiledQuery()

        if (query.useRegex) {
            return try {
                val flags = if (query.matchCase) 0 else Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
                CompiledQuery(rawRegex = Pattern.compile(raw, flags))
            } catch (e: PatternSyntaxException) {
                CompiledQuery(regexError = "Invalid regex: ${e.description}")
            }
        }

        val tokens = tokenizeQuery(raw)
        val orGroups = mutableListOf<MutableList<QueryTerm>>()
        var currentGroup = mutableListOf<QueryTerm>()
        var negateNext = false

        for (tok in tokens) {
            when {
                tok.equals("OR", ignoreCase = true) || tok == "|" -> {
                    if (currentGroup.isNotEmpty()) {
                        orGroups.add(currentGroup)
                        currentGroup = mutableListOf()
                    }
                    negateNext = false
                }
                tok.equals("AND", ignoreCase = true) -> {
                    // Implicit AND inside currentGroup
                }
                tok.equals("NOT", ignoreCase = true) -> {
                    negateNext = true
                }
                else -> {
                    var clean = tok
                    var isNeg = negateNext
                    negateNext = false
                    if (clean.startsWith("-") && clean.length > 1) {
                        isNeg = true
                        clean = clean.substring(1)
                    } else if (clean.startsWith("!") && clean.length > 1) {
                        isNeg = true
                        clean = clean.substring(1)
                    }
                    val term = buildTerm(clean, isNeg, query.matchCase, query.matchFullPath)
                    if (term != null) currentGroup.add(term)
                }
            }
        }
        if (currentGroup.isNotEmpty()) orGroups.add(currentGroup)
        return CompiledQuery(orGroups = orGroups)
    }

    private fun buildTerm(token: String, negated: Boolean, matchCase: Boolean, matchFullPath: Boolean): QueryTerm? {
        if (token.isBlank()) return null
        if (token.startsWith("ext:", ignoreCase = true)) {
            val ext = token.substring(4).trim().trimStart('.').lowercase(Locale.ROOT)
            if (ext.isNotEmpty()) return QueryTerm.ExtTerm(ext, negated)
        }
        if (token.contains('*') || token.contains('?')) {
            val pat = wildcardToPattern(token, matchCase, partialPath = matchFullPath)
            return QueryTerm.WildcardTerm(pat, negated)
        }
        val needle = if (matchCase) token else token.lowercase(Locale.ROOT)
        return QueryTerm.SubstringTerm(needle, negated)
    }

    private fun compileExcludeMatchers(excludeRaw: String, matchCase: Boolean): List<(IndexedFileEntry) -> Boolean> {
        if (excludeRaw.isBlank()) return emptyList()
        return excludeRaw.split(';', ',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { part ->
                if (part.contains('*') || part.contains('?')) {
                    val pat = wildcardToPattern(part, matchCase, partialPath = false)
                    val pathPat = wildcardToPattern(part, matchCase, partialPath = true)
                    val matcher: (IndexedFileEntry) -> Boolean = { e ->
                        val n = if (matchCase) e.name else e.nameLower
                        val p = if (matchCase) e.fullPathDisplay else e.fullPathLower
                        pat.matcher(n).matches() || pathPat.matcher(p).matches()
                    }
                    matcher
                } else {
                    val needle = if (matchCase) part else part.lowercase(Locale.ROOT)
                    val matcher: (IndexedFileEntry) -> Boolean = { e ->
                        val p = if (matchCase) e.fullPathDisplay else e.fullPathLower
                        p.contains(needle)
                    }
                    matcher
                }
            }
    }

    private fun tokenizeQuery(input: String): List<String> {
        val result = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        for (ch in input) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                ch.isWhitespace() && !inQuotes -> {
                    if (cur.isNotEmpty()) {
                        result.add(cur.toString())
                        cur.setLength(0)
                    }
                }
                else -> cur.append(ch)
            }
        }
        if (cur.isNotEmpty()) result.add(cur.toString())
        return result
    }

    private fun wildcardToPattern(wildcard: String, matchCase: Boolean, partialPath: Boolean): Pattern {
        val sb = StringBuilder()
        if (partialPath) sb.append(".*")
        for (ch in wildcard) {
            when (ch) {
                '*' -> sb.append(".*")
                '?' -> sb.append('.')
                '.', '(', ')', '+', '|', '^', '$', '[', ']', '{', '}', '\\' -> {
                    sb.append('\\').append(ch)
                }
                else -> sb.append(ch)
            }
        }
        if (partialPath) sb.append(".*")
        val flags = if (matchCase) Pattern.DOTALL else Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE or Pattern.DOTALL
        return Pattern.compile(sb.toString(), flags)
    }

    private fun matchesTargetType(entry: IndexedFileEntry, targetType: UltraTargetType): Boolean = when (targetType) {
        UltraTargetType.ALL -> true
        UltraTargetType.FILES_ONLY -> !entry.isDirectory
        UltraTargetType.FOLDERS_ONLY -> entry.isDirectory
    }

    private fun matchesCategory(entry: IndexedFileEntry, category: UltraFileCategory): Boolean = when (category) {
        UltraFileCategory.ALL -> true
        UltraFileCategory.FOLDERS -> entry.isDirectory
        UltraFileCategory.DOCUMENTS -> !entry.isDirectory && (
            entry.iconType == NodeIconType.PDF_DOC ||
                entry.iconType == NodeIconType.WORD_DOC ||
                entry.iconType == NodeIconType.PPT_DOC ||
                entry.iconType == NodeIconType.EXCEL_DOC ||
                entry.extension in setOf("txt", "md", "markdown", "rtf", "csv", "log")
            )
        UltraFileCategory.IMAGES -> !entry.isDirectory && entry.iconType == NodeIconType.IMAGE
        UltraFileCategory.VIDEOS -> !entry.isDirectory && entry.iconType == NodeIconType.VIDEO
        UltraFileCategory.AUDIO -> !entry.isDirectory && entry.iconType == NodeIconType.AUDIO
        UltraFileCategory.ARCHIVES -> !entry.isDirectory && entry.iconType == NodeIconType.ARCHIVE
        UltraFileCategory.APPS -> !entry.isDirectory && entry.iconType == NodeIconType.APK
        UltraFileCategory.CODE -> !entry.isDirectory && entry.extension in CODE_EXTENSIONS
    }

    private fun matchesSizePreset(entry: IndexedFileEntry, preset: UltraSizePreset): Boolean {
        if (preset == UltraSizePreset.ANY) return true
        if (entry.isDirectory) return false
        return entry.sizeBytes in preset.minBytes..preset.maxBytes
    }

    private fun matchesDatePreset(entry: IndexedFileEntry, preset: UltraDatePreset, nowMs: Long): Boolean {
        if (preset == UltraDatePreset.ANY) return true
        val mod = entry.lastModified
        if (mod <= 0L) return false
        val age = (nowMs - mod).coerceAtLeast(0L)
        return when (preset) {
            UltraDatePreset.ANY -> true
            UltraDatePreset.TODAY -> age <= DAY_MS
            UltraDatePreset.LAST_7_DAYS -> age <= 7L * DAY_MS
            UltraDatePreset.LAST_30_DAYS -> age <= 30L * DAY_MS
            UltraDatePreset.LAST_YEAR -> age <= 365L * DAY_MS
            UltraDatePreset.OLDER_1_YEAR -> age > 365L * DAY_MS
        }
    }

    private fun searchInsideFileContent(
        entry: IndexedFileEntry,
        needle: String,
        matchCase: Boolean
    ): String? {
        if (Formatters.isTextName(entry.name, entry.mimeType)) {
            if (entry.sizeBytes > MAX_CONTENT_SCAN_BYTES) return null
            return runCatching {
                engine.openInputStream(entry.nodeRef)?.bufferedReader()?.use { reader ->
                    var line = reader.readLine()
                    var count = 0
                    while (line != null && count < 4000) {
                        if (line.contains(needle, ignoreCase = !matchCase)) {
                            return@use extractSnippet(line, needle, matchCase)
                        }
                        line = reader.readLine()
                        count++
                    }
                    null
                }
            }.getOrNull()
        }

        if (Formatters.isOfficeDocumentName(entry.name, entry.mimeType)) {
            if (entry.sizeBytes > MAX_OFFICE_SCAN_BYTES) return null
            val parsed = OfficeDocumentParser.parseFromNode(context, engine, entry.name, entry.nodeRef, entry.mimeType).getOrNull()
                ?: return null
            return when (parsed) {
                is ParsedOfficeDocument.WordDocument -> {
                    for (block in parsed.blocks) {
                        when (block) {
                            is WordBlock.Paragraph -> {
                                val t = block.plainText
                                if (t.contains(needle, ignoreCase = !matchCase)) {
                                    return extractSnippet(t, needle, matchCase)
                                }
                            }
                            is WordBlock.Table -> {
                                for (row in block.rows) {
                                    val joined = row.joinToString(" | ")
                                    if (joined.contains(needle, ignoreCase = !matchCase)) {
                                        return extractSnippet(joined, needle, matchCase)
                                    }
                                }
                            }
                            else -> Unit
                        }
                    }
                    null
                }
                is ParsedOfficeDocument.PresentationDocument -> {
                    for (slide in parsed.slides) {
                        val text = slide.searchableText()
                        if (text.contains(needle, ignoreCase = !matchCase)) {
                            val line = text.lineSequence().firstOrNull { it.contains(needle, ignoreCase = !matchCase) } ?: text
                            return "Slide ${slide.number}: ${extractSnippet(line, needle, matchCase)}"
                        }
                    }
                    null
                }
                is ParsedOfficeDocument.SpreadsheetDocument -> {
                    for (sheet in parsed.sheets) {
                        sheet.rows.forEachIndexed { rIdx, row ->
                            row.forEachIndexed { cIdx, cell ->
                                if (cell.value.contains(needle, ignoreCase = !matchCase)) {
                                    val ref = "${OfficeDocumentParser.columnIndexToLetters(cIdx)}${rIdx + 1}"
                                    return "${sheet.name}!$ref: ${extractSnippet(cell.value, needle, matchCase)}"
                                }
                            }
                        }
                    }
                    null
                }
            }
        }
        return null
    }

    private fun extractSnippet(line: String, needle: String, matchCase: Boolean): String {
        val clean = line.trim().replace(Regex("\\s+"), " ")
        if (clean.length <= 120) return clean
        val idx = clean.indexOf(needle, ignoreCase = !matchCase)
        if (idx < 0) return clean.take(120)
        val start = (idx - 32).coerceAtLeast(0)
        val end = (idx + needle.length + 64).coerceAtMost(clean.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < clean.length) "…" else ""
        return prefix + clean.substring(start, end) + suffix
    }

    private fun sortMatches(
        list: List<Pair<IndexedFileEntry, String?>>,
        field: UltraSortField,
        ascending: Boolean
    ): List<Pair<IndexedFileEntry, String?>> {
        val cmp = when (field) {
            UltraSortField.NAME -> compareBy<Pair<IndexedFileEntry, String?>> { !it.first.isDirectory }
                .thenBy { it.first.nameLower }
            UltraSortField.SIZE -> compareBy<Pair<IndexedFileEntry, String?>> { it.first.sizeBytes }
                .thenBy { it.first.nameLower }
            UltraSortField.MODIFIED -> compareBy<Pair<IndexedFileEntry, String?>> { it.first.lastModified }
                .thenBy { it.first.nameLower }
            UltraSortField.TYPE -> compareBy<Pair<IndexedFileEntry, String?>> { it.first.extension }
                .thenBy { it.first.nameLower }
            UltraSortField.PATH -> compareBy<Pair<IndexedFileEntry, String?>> { it.first.fullPathLower }
        }
        return if (ascending) list.sortedWith(cmp) else list.sortedWith(cmp.reversed())
    }

    private fun csvEscape(raw: String): String {
        val escaped = raw.replace("\"", "\"\"")
        return "\"$escaped\""
    }
}
