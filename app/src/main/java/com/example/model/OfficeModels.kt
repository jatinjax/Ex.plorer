package com.example.model

import android.graphics.Bitmap

enum class OfficeDocKind(val label: String) {
    WORD("Word"),
    POWERPOINT("PowerPoint"),
    EXCEL("Excel")
}

data class OfficeMetadata(
    val title: String = "",
    val author: String = "",
    val modified: String = ""
)

enum class TextAlignMode {
    START,
    CENTER,
    END
}

data class StyledTextRun(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strikethrough: Boolean = false,
    val fontSizeSp: Float? = null,
    val colorRgb: Int? = null
)

sealed interface WordBlock {
    data class Paragraph(
        val runs: List<StyledTextRun>,
        val headingLevel: Int = 0, // 0 = body, 1..4 = heading, -1 = subtitle
        val listLevel: Int = -1, // >= 0 means bullet/numbered list item
        val align: TextAlignMode = TextAlignMode.START,
        val isNumberedList: Boolean = false
    ) : WordBlock {
        val plainText: String get() = runs.joinToString("") { it.text }
    }

    data class Table(
        val rows: List<List<String>>
    ) : WordBlock

    data class EmbeddedImage(
        val bitmap: Bitmap,
        val description: String = "Document image"
    ) : WordBlock

    data object PageBreak : WordBlock
}

data class SlideTable(
    val rows: List<List<String>>
)

data class SlideContent(
    val number: Int,
    val title: String,
    val subtitle: String,
    val bodyParagraphs: List<WordBlock.Paragraph>,
    val tables: List<SlideTable>,
    val images: List<Bitmap>,
    val speakerNotes: String,
    val backgroundColorRgb: Int? = null
) {
    fun searchableText(): String = buildString {
        if (title.isNotBlank()) appendLine(title)
        if (subtitle.isNotBlank()) appendLine(subtitle)
        bodyParagraphs.forEach { appendLine(it.plainText) }
        tables.forEach { t -> t.rows.forEach { row -> appendLine(row.joinToString(" ")) } }
        if (speakerNotes.isNotBlank()) appendLine(speakerNotes)
    }
}

data class ExcelCell(
    val value: String,
    val isNumeric: Boolean = false,
    val formula: String? = null,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val bgColorRgb: Int? = null,
    val textColorRgb: Int? = null,
    val align: TextAlignMode? = null,
    val numberFormat: String? = null // "currency", "percent", "decimal"
)

data class SheetData(
    val name: String,
    val rows: List<List<ExcelCell>>,
    val columnCount: Int,
    val truncatedRows: Boolean = false,
    val truncatedCols: Boolean = false
)

sealed interface ParsedOfficeDocument {
    val kind: OfficeDocKind
    val title: String
    val metadata: OfficeMetadata
    val isLegacyBinary: Boolean

    data class WordDocument(
        override val title: String,
        override val metadata: OfficeMetadata,
        val blocks: List<WordBlock>,
        val wordCount: Int,
        override val isLegacyBinary: Boolean = false
    ) : ParsedOfficeDocument {
        override val kind: OfficeDocKind = OfficeDocKind.WORD
    }

    data class PresentationDocument(
        override val title: String,
        override val metadata: OfficeMetadata,
        val slides: List<SlideContent>,
        override val isLegacyBinary: Boolean = false
    ) : ParsedOfficeDocument {
        override val kind: OfficeDocKind = OfficeDocKind.POWERPOINT
    }

    data class SpreadsheetDocument(
        override val title: String,
        override val metadata: OfficeMetadata,
        val sheets: List<SheetData>,
        override val isLegacyBinary: Boolean = false
    ) : ParsedOfficeDocument {
        override val kind: OfficeDocKind = OfficeDocKind.EXCEL
    }
}
