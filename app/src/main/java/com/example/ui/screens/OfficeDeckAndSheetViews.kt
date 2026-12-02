package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import com.example.ui.theme.bottomAndImeSafeInsets
import com.example.ui.theme.bottomBarSafeInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.SpeakerNotes
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Functions
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.OfficeDocumentParser
import com.example.data.OfficeDocumentWriter
import com.example.model.ExcelCell
import com.example.model.ParsedOfficeDocument
import com.example.model.SheetData
import com.example.model.SlideContent
import com.example.model.SlideTable
import com.example.model.StyledTextRun
import com.example.model.TextAlignMode
import com.example.model.WordBlock
import kotlinx.coroutines.launch
import java.util.Locale

// ==================== POWERPOINT DECK READER & WYSIWYG EDITOR ====================

private enum class PptRibbonTab(val label: String) {
    HOME("Home"),
    INSERT("Insert"),
    DESIGN("Design")
}

private enum class ExcelRibbonTab(val label: String) {
    HOME("Home"),
    FORMULAS("Formulas"),
    DATA("Data")
}

@Composable
internal fun PowerPointReaderView(
    doc: ParsedOfficeDocument.PresentationDocument,
    accentColor: Color,
    overviewMode: Boolean,
    isEditing: Boolean,
    searchQuery: String,
    currentSlideIndex: Int,
    onSlideChanged: (Int) -> Unit,
    onExitOverviewToSlide: (Int) -> Unit,
    onUpdateDocument: (ParsedOfficeDocument.PresentationDocument) -> Unit,
    onRequestInsertPhoto: (slideIndex: Int) -> Unit = {}
) {
    val slides = doc.slides
    if (slides.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("No slides available in this presentation.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (isEditing) {
                    Button(
                        onClick = {
                            val newSlide = SlideContent(1, "Title Slide", "", emptyList(), emptyList(), emptyList(), "")
                            onUpdateDocument(doc.copy(slides = listOf(newSlide)))
                        },
                        modifier = Modifier.testTag("ppt_add_first_slide_btn")
                    ) {
                        Text("Add First Slide")
                    }
                }
            }
        }
        return
    }

    val highlightBg = MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)

    if (overviewMode && !isEditing) {
        LazyColumn(
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .bottomBarSafeInsets()
                .testTag("ppt_overview_list")
        ) {
            itemsIndexed(slides, key = { idx, _ -> "slide_ov_$idx" }) { idx, slide ->
                val matchesSearch = searchQuery.isNotBlank() &&
                    slide.searchableText().contains(searchQuery, ignoreCase = true)
                SlideCanvasCard(
                    slide = slide,
                    totalSlides = slides.size,
                    accentColor = accentColor,
                    searchQuery = searchQuery,
                    highlightBg = highlightBg,
                    isHighlightedCard = matchesSearch,
                    compactPreview = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 720.dp)
                        .clickable { onExitOverviewToSlide(idx) }
                )
            }
        }
        return
    }

    val pagerState = rememberPagerState(
        initialPage = currentSlideIndex.coerceIn(0, slides.lastIndex),
        pageCount = { slides.size }
    )
    val scope = rememberCoroutineScope()
    var showNotes by remember { mutableStateOf(true) }
    var activePptTab by remember { mutableStateOf(PptRibbonTab.HOME) }
    var focusedParaIdx by remember(pagerState.currentPage) { mutableIntStateOf(0) }

    LaunchedEffect(pagerState.currentPage) {
        val safePage = pagerState.currentPage.coerceIn(0, (slides.size - 1).coerceAtLeast(0))
        onSlideChanged(safePage)
    }

    LaunchedEffect(currentSlideIndex, slides.size) {
        if (slides.isNotEmpty()) {
            val target = currentSlideIndex.coerceIn(0, slides.lastIndex)
            if (pagerState.currentPage != target) {
                pagerState.scrollToPage(target)
            }
        }
    }

    fun updateSlides(newList: List<SlideContent>, nextIndex: Int = pagerState.currentPage) {
        val renumbered = newList.mapIndexed { idx, s -> s.copy(number = idx + 1) }
        onUpdateDocument(doc.copy(slides = renumbered))
        if (renumbered.isNotEmpty()) {
            val safeIdx = nextIndex.coerceIn(0, renumbered.lastIndex)
            onSlideChanged(safeIdx)
        }
    }

    fun updateSlideAt(index: Int, updatedSlide: SlideContent) {
        if (index !in slides.indices) return
        val next = slides.toMutableList().apply { set(index, updatedSlide.copy(number = index + 1)) }
        onUpdateDocument(doc.copy(slides = next))
    }

    val activeIdx = pagerState.currentPage.coerceIn(0, slides.lastIndex)
    val activeSlide = slides.getOrNull(activeIdx)
    val activePara = activeSlide?.bodyParagraphs?.getOrNull(focusedParaIdx)
    val activeFirstRun = activePara?.runs?.firstOrNull()

    fun updateActiveParagraph(
        bold: Boolean = activeFirstRun?.bold == true,
        italic: Boolean = activeFirstRun?.italic == true,
        underline: Boolean = activeFirstRun?.underline == true,
        colorRgb: Int? = activeFirstRun?.colorRgb,
        listLevel: Int = activePara?.listLevel ?: 0,
        align: TextAlignMode = activePara?.align ?: TextAlignMode.START
    ) {
        val slide = activeSlide ?: return
        val idx = focusedParaIdx
        if (idx !in slide.bodyParagraphs.indices) return
        val target = slide.bodyParagraphs[idx]
        val updatedPara = target.copy(
            runs = listOf(
                StyledTextRun(
                    text = target.plainText,
                    bold = bold,
                    italic = italic,
                    underline = underline,
                    colorRgb = colorRgb
                )
            ),
            listLevel = listLevel,
            align = align
        )
        val updatedParas = slide.bodyParagraphs.toMutableList().apply { set(idx, updatedPara) }
        updateSlideAt(activeIdx, slide.copy(bodyParagraphs = updatedParas))
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Microsoft PowerPoint Ribbon (Home | Insert | Design)
        if (isEditing && activeSlide != null) {
            var showLayoutMenu by remember { mutableStateOf(false) }
            val activeBg = activeSlide.backgroundColorRgb

            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(accentColor.copy(alpha = 0.08f))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PptRibbonTab.entries.forEach { tab ->
                            val selected = activePptTab == tab
                            Surface(
                                color = if (selected) accentColor else Color.Transparent,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .clickable { activePptTab = tab }
                                    .testTag("ppt_ribbon_tab_${tab.name.lowercase()}")
                            ) {
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "Slide ${activeIdx + 1}/${slides.size}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = accentColor
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        when (activePptTab) {
                            PptRibbonTab.HOME -> {
                                Box {
                                    OutlinedButton(
                                        onClick = { showLayoutMenu = true },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.testTag("ppt_add_slide_btn")
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("New Slide", fontSize = 12.sp)
                                    }
                                    DropdownMenu(expanded = showLayoutMenu, onDismissRequest = { showLayoutMenu = false }) {
                                        DropdownMenuItem(
                                            text = { Text("Bullet Points Slide") },
                                            onClick = {
                                                showLayoutMenu = false
                                                val s = SlideContent(
                                                    number = activeIdx + 2,
                                                    title = "New Slide",
                                                    subtitle = "",
                                                    bodyParagraphs = listOf(WordBlock.Paragraph(listOf(StyledTextRun("Key point")), listLevel = 0)),
                                                    tables = emptyList(),
                                                    images = emptyList(),
                                                    speakerNotes = "",
                                                    backgroundColorRgb = activeBg
                                                )
                                                updateSlides(slides.toMutableList().apply { add(activeIdx + 1, s) }, activeIdx + 1)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Title & Subtitle Slide") },
                                            onClick = {
                                                showLayoutMenu = false
                                                val s = SlideContent(
                                                    number = activeIdx + 2,
                                                    title = "Section Title",
                                                    subtitle = "Subtitle or presenter note",
                                                    bodyParagraphs = emptyList(),
                                                    tables = emptyList(),
                                                    images = emptyList(),
                                                    speakerNotes = "",
                                                    backgroundColorRgb = activeBg
                                                )
                                                updateSlides(slides.toMutableList().apply { add(activeIdx + 1, s) }, activeIdx + 1)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Data Table Slide") },
                                            onClick = {
                                                showLayoutMenu = false
                                                val s = SlideContent(
                                                    number = activeIdx + 2,
                                                    title = "Comparison Table",
                                                    subtitle = "",
                                                    bodyParagraphs = emptyList(),
                                                    tables = listOf(SlideTable(listOf(listOf("Metric", "Value"), listOf("Item 1", "100")))),
                                                    images = emptyList(),
                                                    speakerNotes = "",
                                                    backgroundColorRgb = activeBg
                                                )
                                                updateSlides(slides.toMutableList().apply { add(activeIdx + 1, s) }, activeIdx + 1)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Blank Slide") },
                                            onClick = {
                                                showLayoutMenu = false
                                                val s = SlideContent(
                                                    number = activeIdx + 2,
                                                    title = "",
                                                    subtitle = "",
                                                    bodyParagraphs = emptyList(),
                                                    tables = emptyList(),
                                                    images = emptyList(),
                                                    speakerNotes = "",
                                                    backgroundColorRgb = activeBg
                                                )
                                                updateSlides(slides.toMutableList().apply { add(activeIdx + 1, s) }, activeIdx + 1)
                                            }
                                        )
                                    }
                                }

                                val isBold = activeFirstRun?.bold == true
                                val isItalic = activeFirstRun?.italic == true
                                val isUnderline = activeFirstRun?.underline == true
                                val isBullet = (activePara?.listLevel ?: -1) >= 0
                                val paraEnabled = activePara != null

                                IconButton(
                                    onClick = { updateActiveParagraph(bold = !isBold) },
                                    enabled = paraEnabled,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (isBold && paraEnabled) accentColor.copy(alpha = 0.18f) else Color.Transparent)
                                        .testTag("ppt_fmt_bold")
                                ) {
                                    Icon(
                                        Icons.Default.FormatBold,
                                        contentDescription = "Bold",
                                        tint = if (isBold && paraEnabled) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { updateActiveParagraph(italic = !isItalic) },
                                    enabled = paraEnabled,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (isItalic && paraEnabled) accentColor.copy(alpha = 0.18f) else Color.Transparent)
                                        .testTag("ppt_fmt_italic")
                                ) {
                                    Icon(
                                        Icons.Default.FormatItalic,
                                        contentDescription = "Italic",
                                        tint = if (isItalic && paraEnabled) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { updateActiveParagraph(underline = !isUnderline) },
                                    enabled = paraEnabled,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (isUnderline && paraEnabled) accentColor.copy(alpha = 0.18f) else Color.Transparent)
                                        .testTag("ppt_fmt_underline")
                                ) {
                                    Icon(
                                        Icons.Default.FormatUnderlined,
                                        contentDescription = "Underline",
                                        tint = if (isUnderline && paraEnabled) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { updateActiveParagraph(listLevel = if (isBullet) -1 else 0) },
                                    enabled = paraEnabled,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (isBullet && paraEnabled) accentColor.copy(alpha = 0.18f) else Color.Transparent)
                                        .testTag("ppt_fmt_bullet")
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.FormatListBulleted,
                                        contentDescription = "Toggle bullet",
                                        tint = if (isBullet && paraEnabled) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val nextAlign = when (activePara?.align ?: TextAlignMode.START) {
                                            TextAlignMode.START -> TextAlignMode.CENTER
                                            TextAlignMode.CENTER -> TextAlignMode.END
                                            TextAlignMode.END -> TextAlignMode.START
                                        }
                                        updateActiveParagraph(align = nextAlign)
                                    },
                                    enabled = paraEnabled,
                                    modifier = Modifier.size(36.dp).testTag("ppt_fmt_align")
                                ) {
                                    Icon(
                                        imageVector = when (activePara?.align ?: TextAlignMode.START) {
                                            TextAlignMode.CENTER -> Icons.Default.FormatAlignCenter
                                            TextAlignMode.END -> Icons.AutoMirrored.Filled.FormatAlignRight
                                            TextAlignMode.START -> Icons.AutoMirrored.Filled.FormatAlignLeft
                                        },
                                        contentDescription = "Cycle alignment",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                if (paraEnabled) {
                                    OfficeColorSwatchRow(
                                        label = "",
                                        swatches = OFFICE_TEXT_COLORS.take(5),
                                        selectedRgb = activeFirstRun?.colorRgb,
                                        onSelect = { rgb -> updateActiveParagraph(colorRgb = rgb) }
                                    )
                                }

                                OutlinedButton(
                                    onClick = {
                                        val dup = activeSlide.copy(number = activeIdx + 2)
                                        updateSlides(slides.toMutableList().apply { add(activeIdx + 1, dup) }, activeIdx + 1)
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("ppt_duplicate_slide_btn")
                                ) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Duplicate", fontSize = 12.sp)
                                }
                                IconButton(
                                    onClick = {
                                        if (activeIdx > 0) {
                                            val updated = slides.toMutableList()
                                            val tmp = updated[activeIdx]
                                            updated[activeIdx] = updated[activeIdx - 1]
                                            updated[activeIdx - 1] = tmp
                                            updateSlides(updated, activeIdx - 1)
                                        }
                                    },
                                    enabled = activeIdx > 0,
                                    modifier = Modifier.size(36.dp).testTag("ppt_move_left_btn")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Move slide left")
                                }
                                IconButton(
                                    onClick = {
                                        if (activeIdx < slides.lastIndex) {
                                            val updated = slides.toMutableList()
                                            val tmp = updated[activeIdx]
                                            updated[activeIdx] = updated[activeIdx + 1]
                                            updated[activeIdx + 1] = tmp
                                            updateSlides(updated, activeIdx + 1)
                                        }
                                    },
                                    enabled = activeIdx < slides.lastIndex,
                                    modifier = Modifier.size(36.dp).testTag("ppt_move_right_btn")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Move slide right")
                                }
                                IconButton(
                                    onClick = {
                                        if (slides.size > 1) {
                                            val updated = slides.toMutableList().apply { removeAt(activeIdx) }
                                            updateSlides(updated, activeIdx.coerceAtMost(updated.lastIndex))
                                        }
                                    },
                                    enabled = slides.size > 1,
                                    modifier = Modifier.size(36.dp).testTag("ppt_delete_slide_btn")
                                ) {
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        contentDescription = "Delete slide",
                                        tint = if (slides.size > 1) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            PptRibbonTab.INSERT -> {
                                OutlinedButton(
                                    onClick = {
                                        val added = WordBlock.Paragraph(runs = listOf(StyledTextRun("")), listLevel = 0)
                                        val nextParas = activeSlide.bodyParagraphs + added
                                        updateSlideAt(activeIdx, activeSlide.copy(bodyParagraphs = nextParas))
                                        focusedParaIdx = nextParas.lastIndex
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("ppt_add_bullet_btn")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.FormatListBulleted, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Bullet", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val added = WordBlock.Paragraph(runs = listOf(StyledTextRun("")), listLevel = -1)
                                        val nextParas = activeSlide.bodyParagraphs + added
                                        updateSlideAt(activeIdx, activeSlide.copy(bodyParagraphs = nextParas))
                                        focusedParaIdx = nextParas.lastIndex
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("ppt_add_textbox_btn")
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Text Box", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val newTbl = SlideTable(listOf(listOf("Column 1", "Column 2"), listOf("", "")))
                                        updateSlideAt(activeIdx, activeSlide.copy(tables = activeSlide.tables + newTbl))
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("ppt_add_table_btn")
                                ) {
                                    Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Table", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = { onRequestInsertPhoto(activeIdx) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("ppt_insert_image_btn")
                                ) {
                                    Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Picture", fontSize = 12.sp)
                                }
                                FilterChip(
                                    selected = showNotes,
                                    onClick = { showNotes = !showNotes },
                                    label = { Text("Notes", fontSize = 12.sp) },
                                    leadingIcon = {
                                        Icon(Icons.AutoMirrored.Filled.SpeakerNotes, contentDescription = null, modifier = Modifier.size(15.dp))
                                    },
                                    modifier = Modifier.testTag("ppt_toggle_notes_chip")
                                )
                            }

                            PptRibbonTab.DESIGN -> {
                                Text(
                                    "Slide Theme:",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                SLIDE_THEME_PRESETS.forEach { preset ->
                                    val selected = activeSlide.backgroundColorRgb == preset.bgRgb
                                    val chipBg = preset.bgRgb?.let { Color(0xFF000000.toInt() or it) } ?: MaterialTheme.colorScheme.surfaceVariant
                                    val chipFg = if (isDarkRgb(preset.bgRgb)) Color.White else Color(0xFF1F2937)
                                    Surface(
                                        color = chipBg,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(
                                            if (selected) 2.dp else 1.dp,
                                            if (selected) accentColor else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier
                                            .clickable {
                                                updateSlideAt(activeIdx, activeSlide.copy(backgroundColorRgb = preset.bgRgb))
                                            }
                                            .testTag("ppt_theme_${preset.name.lowercase()}")
                                    ) {
                                        Text(
                                            preset.name,
                                            fontSize = 11.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = chipFg,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                                TextButton(
                                    onClick = {
                                        val allThemed = slides.map { it.copy(backgroundColorRgb = activeSlide.backgroundColorRgb) }
                                        updateSlides(allThemed, activeIdx)
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.testTag("ppt_apply_theme_all_btn")
                                ) {
                                    Text("Apply to All", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = accentColor)
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                }
            }
        }

        // Slide Canvas Stage
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            pageSpacing = 12.dp,
            userScrollEnabled = !isEditing,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                .testTag("ppt_slide_pager")
        ) { pageIdx ->
            val slide = slides.getOrNull(pageIdx) ?: return@HorizontalPager
            val slideScroll = rememberScrollState()
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 780.dp)
                        .verticalScroll(slideScroll),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (isEditing) {
                        SlideWysiwygEditorCanvas(
                            slide = slide,
                            totalSlides = slides.size,
                            accentColor = accentColor,
                            focusedParaIdx = if (pageIdx == activeIdx) focusedParaIdx else -1,
                            onFocusPara = { focusedParaIdx = it },
                            showNotes = showNotes,
                            onToggleNotes = { showNotes = !showNotes },
                            onSlideChange = { edited -> updateSlideAt(pageIdx, edited) }
                        )
                    } else {
                        SlideCanvasCard(
                            slide = slide,
                            totalSlides = slides.size,
                            accentColor = accentColor,
                            searchQuery = searchQuery,
                            highlightBg = highlightBg,
                            isHighlightedCard = searchQuery.isNotBlank() &&
                                slide.searchableText().contains(searchQuery, ignoreCase = true),
                            compactPreview = false,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (slide.speakerNotes.isNotBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { showNotes = !showNotes }
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.SpeakerNotes,
                                            contentDescription = null,
                                            tint = accentColor,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Speaker Notes",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            imageVector = if (showNotes) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                            contentDescription = "Toggle speaker notes"
                                        )
                                    }
                                    AnimatedVisibility(visible = showNotes) {
                                        SelectionContainer {
                                            Text(
                                                text = highlightPlainText(slide.speakerNotes, searchQuery, highlightBg),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom PowerPoint Visual Slide Thumbnail Filmstrip
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            shadowElevation = 6.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .bottomBarSafeInsets()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        val prev = (pagerState.currentPage - 1).coerceAtLeast(0)
                        scope.launch { pagerState.animateScrollToPage(prev) }
                    },
                    enabled = pagerState.currentPage > 0,
                    modifier = Modifier.size(44.dp).testTag("ppt_prev_slide")
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous slide")
                }

                LazyRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    itemsIndexed(slides, key = { idx, _ -> "slide_thumb_$idx" }) { idx, thumbSlide ->
                        val selected = idx == pagerState.currentPage
                        val matches = searchQuery.isNotBlank() &&
                            thumbSlide.searchableText().contains(searchQuery, ignoreCase = true)
                        val thumbBg = thumbSlide.backgroundColorRgb?.let { Color(0xFF000000.toInt() or it) }
                            ?: Color.White
                        val thumbDark = isDarkRgb(thumbSlide.backgroundColorRgb)
                        val thumbFg = if (thumbDark) Color.White else Color(0xFF1F2937)

                        Surface(
                            color = thumbBg,
                            shape = RoundedCornerShape(7.dp),
                            shadowElevation = if (selected) 3.dp else 1.dp,
                            border = BorderStroke(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = when {
                                    selected -> accentColor
                                    matches -> MaterialTheme.colorScheme.secondary
                                    else -> MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier
                                .size(width = 76.dp, height = 46.dp)
                                .clickable { scope.launch { pagerState.animateScrollToPage(idx) } }
                                .testTag("ppt_slide_pill_$idx")
                        ) {
                            Box(modifier = Modifier.fillMaxSize().padding(4.dp)) {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = thumbSlide.title.ifBlank { "Slide ${idx + 1}" },
                                        fontSize = 8.sp,
                                        lineHeight = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = thumbFg,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val firstLine = thumbSlide.bodyParagraphs.firstOrNull()?.plainText.orEmpty()
                                        .ifBlank { thumbSlide.subtitle }
                                    if (firstLine.isNotBlank()) {
                                        Text(
                                            text = firstLine,
                                            fontSize = 7.sp,
                                            lineHeight = 8.sp,
                                            color = thumbFg.copy(alpha = 0.7f),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Surface(
                                    color = if (selected) accentColor else Color.Black.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(4.dp),
                                    modifier = Modifier.align(Alignment.BottomEnd)
                                ) {
                                    Text(
                                        text = "${idx + 1}",
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (isEditing) {
                        item(key = "ppt_filmstrip_add") {
                            Surface(
                                color = accentColor.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(7.dp),
                                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .size(width = 52.dp, height = 46.dp)
                                    .clickable {
                                        val s = SlideContent(
                                            number = slides.size + 1,
                                            title = "New Slide",
                                            subtitle = "",
                                            bodyParagraphs = listOf(WordBlock.Paragraph(listOf(StyledTextRun("Key point")), listLevel = 0)),
                                            tables = emptyList(),
                                            images = emptyList(),
                                            speakerNotes = "",
                                            backgroundColorRgb = activeSlide?.backgroundColorRgb
                                        )
                                        updateSlides(slides + s, slides.size)
                                    }
                                    .testTag("ppt_filmstrip_add_btn")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Add, contentDescription = "Add slide", tint = accentColor, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }

                IconButton(
                    onClick = {
                        val next = (pagerState.currentPage + 1).coerceAtMost(slides.lastIndex)
                        scope.launch { pagerState.animateScrollToPage(next) }
                    },
                    enabled = pagerState.currentPage < slides.lastIndex,
                    modifier = Modifier.size(44.dp).testTag("ppt_next_slide")
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next slide")
                }
            }
        }
    }
}

@Composable
private fun SlideWysiwygEditorCanvas(
    slide: SlideContent,
    totalSlides: Int,
    accentColor: Color,
    focusedParaIdx: Int,
    onFocusPara: (Int) -> Unit,
    showNotes: Boolean,
    onToggleNotes: () -> Unit,
    onSlideChange: (SlideContent) -> Unit
) {
    val customBg = slide.backgroundColorRgb?.let { Color(0xFF000000.toInt() or it) }
    val darkSlide = isDarkRgb(slide.backgroundColorRgb)
    val slideBg = customBg ?: Color.White
    val primaryTextColor = if (darkSlide) Color.White else Color(0xFF111827)
    val secondaryTextColor = if (darkSlide) Color(0xFFCBD5E1) else Color(0xFF4B5563)
    val slideAccent = if (darkSlide) Color(0xFFFBBF24) else accentColor
    val placeholderBorder = if (darkSlide) Color.White.copy(alpha = 0.22f) else Color(0xFFD1D5DB)

    // Direct-manipulation WYSIWYG slide canvas
    Surface(
        color = slideBg,
        shape = RoundedCornerShape(10.dp),
        shadowElevation = 6.dp,
        border = BorderStroke(1.5.dp, slideAccent.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .background(slideAccent)
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 290.dp)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        color = slideAccent.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(5.dp)
                    ) {
                        Text(
                            text = "SLIDE ${slide.number} / $totalSlides",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp
                            ),
                            color = slideAccent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = "Tap any text on the slide to edit",
                        fontSize = 11.sp,
                        color = secondaryTextColor.copy(alpha = 0.75f)
                    )
                }

                // Inline Slide Title placeholder
                var titleFocused by remember { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .border(
                            width = if (titleFocused) 1.5.dp else 1.dp,
                            color = if (titleFocused) slideAccent else placeholderBorder.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(6.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    BasicTextField(
                        value = slide.title,
                        onValueChange = { onSlideChange(slide.copy(title = it)) },
                        textStyle = TextStyle(
                            color = primaryTextColor,
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 28.sp
                        ),
                        cursorBrush = SolidColor(slideAccent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { titleFocused = it.isFocused }
                            .testTag("ppt_slide_title_input"),
                        decorationBox = { inner ->
                            if (slide.title.isEmpty()) {
                                Text(
                                    "Click to add title",
                                    fontSize = 23.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = secondaryTextColor.copy(alpha = 0.45f)
                                )
                            }
                            inner()
                        }
                    )
                }

                // Inline Subtitle placeholder
                var subFocused by remember { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .border(
                            width = if (subFocused) 1.5.dp else 0.75.dp,
                            color = if (subFocused) slideAccent else placeholderBorder.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(6.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    BasicTextField(
                        value = slide.subtitle,
                        onValueChange = { onSlideChange(slide.copy(subtitle = it)) },
                        textStyle = TextStyle(
                            color = secondaryTextColor,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 20.sp
                        ),
                        cursorBrush = SolidColor(slideAccent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { subFocused = it.isFocused }
                            .testTag("ppt_slide_subtitle_input"),
                        decorationBox = { inner ->
                            if (slide.subtitle.isEmpty()) {
                                Text(
                                    "Click to add subtitle (optional)",
                                    fontSize = 14.sp,
                                    color = secondaryTextColor.copy(alpha = 0.42f)
                                )
                            }
                            inner()
                        }
                    )
                }

                HorizontalDivider(color = slideAccent.copy(alpha = 0.25f))

                // Inline Body Points / Text Boxes directly on the slide
                slide.bodyParagraphs.forEachIndexed { idx, para ->
                    val firstRun = para.runs.firstOrNull()
                    val isBold = firstRun?.bold == true
                    val isItalic = firstRun?.italic == true
                    val isUnderline = firstRun?.underline == true
                    val runColor = firstRun?.colorRgb?.let { Color(0xFF000000.toInt() or it) } ?: primaryTextColor
                    val isBullet = para.listLevel >= 0
                    val isFocusedLine = idx == focusedParaIdx
                    val textAlign = when (para.align) {
                        TextAlignMode.CENTER -> TextAlign.Center
                        TextAlignMode.END -> TextAlign.End
                        TextAlignMode.START -> TextAlign.Start
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .border(
                                width = if (isFocusedLine) 1.5.dp else 0.75.dp,
                                color = if (isFocusedLine) slideAccent else Color.Transparent,
                                shape = RoundedCornerShape(6.dp)
                            )
                            .background(if (isFocusedLine) slideAccent.copy(alpha = 0.06f) else Color.Transparent)
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        if (isBullet) {
                            Text(
                                text = "•",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = slideAccent,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                        }
                        BasicTextField(
                            value = para.plainText,
                            onValueChange = { newText ->
                                val updatedPara = para.copy(
                                    runs = listOf(
                                        StyledTextRun(
                                            text = newText,
                                            bold = isBold,
                                            italic = isItalic,
                                            underline = isUnderline,
                                            colorRgb = firstRun?.colorRgb
                                        )
                                    )
                                )
                                val nextList = slide.bodyParagraphs.toMutableList().apply { set(idx, updatedPara) }
                                onSlideChange(slide.copy(bodyParagraphs = nextList))
                            },
                            textStyle = TextStyle(
                                color = runColor,
                                fontSize = 15.sp,
                                lineHeight = 21.sp,
                                fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal,
                                fontStyle = if (isItalic) FontStyle.Italic else FontStyle.Normal,
                                textDecoration = if (isUnderline) TextDecoration.Underline else TextDecoration.None,
                                textAlign = textAlign
                            ),
                            cursorBrush = SolidColor(slideAccent),
                            modifier = Modifier
                                .weight(1f)
                                .onFocusChanged { if (it.isFocused) onFocusPara(idx) }
                                .testTag("ppt_bullet_input_$idx"),
                            decorationBox = { inner ->
                                if (para.plainText.isEmpty()) {
                                    Text(
                                        if (isBullet) "Type bullet point…" else "Type slide text…",
                                        fontSize = 15.sp,
                                        color = secondaryTextColor.copy(alpha = 0.45f)
                                    )
                                }
                                inner()
                            }
                        )
                        if (isFocusedLine) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        if (idx > 0) {
                                            val list = slide.bodyParagraphs.toMutableList()
                                            val tmp = list[idx]; list[idx] = list[idx - 1]; list[idx - 1] = tmp
                                            onSlideChange(slide.copy(bodyParagraphs = list))
                                            onFocusPara(idx - 1)
                                        }
                                    },
                                    enabled = idx > 0,
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(Icons.Default.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(14.dp), tint = secondaryTextColor)
                                }
                                IconButton(
                                    onClick = {
                                        if (idx < slide.bodyParagraphs.lastIndex) {
                                            val list = slide.bodyParagraphs.toMutableList()
                                            val tmp = list[idx]; list[idx] = list[idx + 1]; list[idx + 1] = tmp
                                            onSlideChange(slide.copy(bodyParagraphs = list))
                                            onFocusPara(idx + 1)
                                        }
                                    },
                                    enabled = idx < slide.bodyParagraphs.lastIndex,
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(Icons.Default.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(14.dp), tint = secondaryTextColor)
                                }
                                IconButton(
                                    onClick = {
                                        val nextList = slide.bodyParagraphs.toMutableList().apply { removeAt(idx) }
                                        onSlideChange(slide.copy(bodyParagraphs = nextList))
                                        onFocusPara((idx - 1).coerceAtLeast(0))
                                    },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        contentDescription = "Remove point",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Inline Quick "+ Add Point" subtle row right on canvas
                Surface(
                    color = slideAccent.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .clickable {
                            val added = WordBlock.Paragraph(runs = listOf(StyledTextRun("")), listLevel = 0)
                            val nextParas = slide.bodyParagraphs + added
                            onSlideChange(slide.copy(bodyParagraphs = nextParas))
                            onFocusPara(nextParas.lastIndex)
                        }
                        .testTag("ppt_canvas_add_point")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = slideAccent, modifier = Modifier.size(14.dp))
                        Text("Click to add bullet point", fontSize = 12.sp, color = slideAccent, fontWeight = FontWeight.Medium)
                    }
                }

                // Inline Slide Tables
                slide.tables.forEachIndexed { tIdx, tbl ->
                    val cols = tbl.rows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, placeholderBorder, RoundedCornerShape(8.dp))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Table ${tIdx + 1}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = slideAccent)
                            TextButton(
                                onClick = {
                                    val nextTbls = slide.tables.toMutableList().apply {
                                        set(tIdx, SlideTable(tbl.rows + listOf(List(cols) { "" })))
                                    }
                                    onSlideChange(slide.copy(tables = nextTbls))
                                },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) { Text("+Row", fontSize = 11.sp, color = slideAccent) }
                            TextButton(
                                onClick = {
                                    if (tbl.rows.size > 1) {
                                        val nextTbls = slide.tables.toMutableList().apply {
                                            set(tIdx, SlideTable(tbl.rows.dropLast(1)))
                                        }
                                        onSlideChange(slide.copy(tables = nextTbls))
                                    }
                                },
                                enabled = tbl.rows.size > 1,
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) { Text("-Row", fontSize = 11.sp, color = slideAccent) }
                            TextButton(
                                onClick = {
                                    val nextTbls = slide.tables.toMutableList().apply {
                                        set(tIdx, SlideTable(tbl.rows.map { it + "" }))
                                    }
                                    onSlideChange(slide.copy(tables = nextTbls))
                                },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) { Text("+Col", fontSize = 11.sp, color = slideAccent) }
                            TextButton(
                                onClick = {
                                    if (cols > 1) {
                                        val nextTbls = slide.tables.toMutableList().apply {
                                            set(tIdx, SlideTable(tbl.rows.map { if (it.size > 1) it.dropLast(1) else it }))
                                        }
                                        onSlideChange(slide.copy(tables = nextTbls))
                                    }
                                },
                                enabled = cols > 1,
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) { Text("-Col", fontSize = 11.sp, color = slideAccent) }
                            IconButton(
                                onClick = {
                                    val nextTbls = slide.tables.toMutableList().apply { removeAt(tIdx) }
                                    onSlideChange(slide.copy(tables = nextTbls))
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete table", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                            }
                        }

                        tbl.rows.forEachIndexed { rIdx, rowCells ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                for (cIdx in 0 until cols) {
                                    val cellVal = rowCells.getOrElse(cIdx) { "" }
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(if (rIdx == 0) slideAccent.copy(alpha = 0.14f) else Color.Transparent)
                                            .border(0.75.dp, placeholderBorder, RoundedCornerShape(4.dp))
                                            .padding(horizontal = 6.dp, vertical = 5.dp)
                                    ) {
                                        BasicTextField(
                                            value = cellVal,
                                            onValueChange = { nextVal ->
                                                val mut = tbl.rows.map { it.toMutableList() }.toMutableList()
                                                while (mut[rIdx].size <= cIdx) mut[rIdx].add("")
                                                mut[rIdx][cIdx] = nextVal
                                                val nextTbls = slide.tables.toMutableList().apply {
                                                    set(tIdx, SlideTable(mut.map { it.toList() }))
                                                }
                                                onSlideChange(slide.copy(tables = nextTbls))
                                            },
                                            textStyle = TextStyle(
                                                color = primaryTextColor,
                                                fontSize = 12.sp,
                                                fontWeight = if (rIdx == 0) FontWeight.Bold else FontWeight.Normal
                                            ),
                                            cursorBrush = SolidColor(slideAccent),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Slide Pictures rendered directly on canvas with corner remove button
                if (slide.images.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(slide.images) { imgIdx, bmp ->
                            if (!bmp.isRecycled) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 148.dp, height = 92.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .border(1.dp, placeholderBorder, RoundedCornerShape(8.dp))
                                ) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Slide image ${imgIdx + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Surface(
                                        color = Color.Black.copy(alpha = 0.68f),
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(4.dp)
                                            .size(24.dp)
                                            .clickable {
                                                val nextImgs = slide.images.toMutableList().apply { removeAt(imgIdx) }
                                                onSlideChange(slide.copy(images = nextImgs))
                                            }
                                    ) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Remove image",
                                            tint = Color.White,
                                            modifier = Modifier.padding(4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // PowerPoint-style Speaker Notes Pane below slide canvas
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleNotes() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.AutoMirrored.Filled.SpeakerNotes, contentDescription = null, tint = accentColor, modifier = Modifier.size(16.dp))
                    Text("Speaker Notes", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
                }
                Icon(
                    imageVector = if (showNotes) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (showNotes) "Hide notes" else "Show notes",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            AnimatedVisibility(visible = showNotes) {
                BasicTextField(
                    value = slide.speakerNotes,
                    onValueChange = { onSlideChange(slide.copy(speakerNotes = it)) },
                    textStyle = TextStyle(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    ),
                    cursorBrush = SolidColor(accentColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .padding(top = 8.dp)
                        .testTag("ppt_notes_input"),
                    decorationBox = { inner ->
                        if (slide.speakerNotes.isEmpty()) {
                            Text(
                                "Click to add presenter speaker notes…",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            )
                        }
                        inner()
                    }
                )
            }
        }
    }
}

@Composable
private fun SlideCanvasCard(
    slide: SlideContent,
    totalSlides: Int,
    accentColor: Color,
    searchQuery: String,
    highlightBg: Color,
    isHighlightedCard: Boolean,
    compactPreview: Boolean,
    modifier: Modifier = Modifier
) {
    val customBg = slide.backgroundColorRgb?.let { Color(0xFF000000.toInt() or it) }
    val darkSlide = isDarkRgb(slide.backgroundColorRgb)
    val slideSurfaceColor = customBg ?: MaterialTheme.colorScheme.surface
    val titleFg = if (customBg != null) (if (darkSlide) Color.White else Color(0xFF111827)) else MaterialTheme.colorScheme.onSurface
    val mutedFg = if (customBg != null) (if (darkSlide) Color(0xFFCBD5E1) else Color(0xFF4B5563)) else MaterialTheme.colorScheme.onSurfaceVariant
    val slideAccent = if (darkSlide) Color(0xFFFBBF24) else accentColor
    val borderColor = if (isHighlightedCard) slideAccent else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)

    Surface(
        color = slideSurfaceColor,
        shape = RoundedCornerShape(14.dp),
        shadowElevation = 4.dp,
        border = BorderStroke(if (isHighlightedCard) 2.dp else 1.dp, borderColor),
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .background(slideAccent)
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (compactPreview) Modifier.padding(16.dp)
                        else Modifier.defaultMinSize(minHeight = 240.dp).padding(20.dp)
                    ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        color = slideAccent.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "SLIDE ${slide.number} / $totalSlides",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp
                            ),
                            color = slideAccent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    if (slide.speakerNotes.isNotBlank() && compactPreview) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.SpeakerNotes,
                            contentDescription = "Has speaker notes",
                            tint = mutedFg,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (slide.title.isNotBlank()) {
                            Text(
                                text = highlightPlainText(slide.title, searchQuery, highlightBg),
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = if (compactPreview) 18.sp else 22.sp
                                ),
                                color = titleFg
                            )
                        }
                        if (slide.subtitle.isNotBlank()) {
                            Text(
                                text = highlightPlainText(slide.subtitle, searchQuery, highlightBg),
                                style = MaterialTheme.typography.titleSmall,
                                color = mutedFg
                            )
                        }
                        if (slide.title.isNotBlank() && (slide.bodyParagraphs.isNotEmpty() || slide.tables.isNotEmpty())) {
                            HorizontalDivider(color = slideAccent.copy(alpha = 0.3f))
                        }

                        val shownParas = if (compactPreview) slide.bodyParagraphs.take(5) else slide.bodyParagraphs
                        shownParas.forEach { para ->
                            WordParagraphRow(
                                paragraph = para,
                                defaultColor = titleFg,
                                mutedColor = mutedFg,
                                accentColor = slideAccent,
                                fontScale = if (compactPreview) 0.92f else 1.0f,
                                searchQuery = searchQuery,
                                highlightBg = highlightBg
                            )
                        }
                        if (compactPreview && slide.bodyParagraphs.size > 5) {
                            Text(
                                text = "+ ${slide.bodyParagraphs.size - 5} more points…",
                                style = MaterialTheme.typography.labelSmall,
                                color = slideAccent
                            )
                        }

                        if (!compactPreview) {
                            slide.tables.forEach { tbl ->
                                OfficeTableBlock(
                                    rows = tbl.rows,
                                    textColor = titleFg,
                                    headerBg = slideAccent.copy(alpha = 0.16f),
                                    borderColor = mutedFg.copy(alpha = 0.35f),
                                    fontScale = 0.95f,
                                    searchQuery = searchQuery,
                                    highlightBg = highlightBg
                                )
                            }
                        }
                    }
                }

                val shownImages = (if (compactPreview) slide.images.take(1) else slide.images).filterNot { it.isRecycled }
                shownImages.forEach { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Slide ${slide.number} image",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                    )
                }

                if (slide.title.isBlank() && slide.subtitle.isBlank() &&
                    slide.bodyParagraphs.isEmpty() && slide.tables.isEmpty() && slide.images.isEmpty()
                ) {
                    Text(
                        text = "(Blank slide)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = mutedFg,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp)
                    )
                }
            }
        }
    }
}

// ==================== EXCEL SPREADSHEET READER & EDITOR ====================

@Composable
internal fun ExcelReaderView(
    doc: ParsedOfficeDocument.SpreadsheetDocument,
    accentColor: Color,
    fontScale: Float,
    isEditing: Boolean,
    searchQuery: String,
    activeSheetIndex: Int,
    onSelectSheet: (Int) -> Unit,
    onCopiedCell: (String) -> Unit,
    onUpdateDocument: (ParsedOfficeDocument.SpreadsheetDocument) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val safeIndex = activeSheetIndex.coerceIn(0, (doc.sheets.size - 1).coerceAtLeast(0))
    val activeSheet = doc.sheets.getOrNull(safeIndex)

    var selectedRow by remember(safeIndex) { mutableIntStateOf(0) }
    var selectedCol by remember(safeIndex) { mutableIntStateOf(0) }
    var isInlineEditingCell by remember(safeIndex) { mutableStateOf(false) }
    var activeExcelTab by remember { mutableStateOf(ExcelRibbonTab.HOME) }
    var showRenameSheetDialog by remember { mutableStateOf(false) }
    var showActiveSheetMenu by remember { mutableStateOf(false) }
    var showFindReplace by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var sortAscending by remember { mutableStateOf(true) }

    val selectedCell: ExcelCell? = activeSheet?.rows?.getOrNull(selectedRow)?.getOrNull(selectedCol)
    val selectedColLetter = OfficeDocumentParser.columnIndexToLetters(selectedCol)
    val selectedRefLabel = "$selectedColLetter${selectedRow + 1}"

    // Smart range for 1-tap formula builder (e.g., B2:B4 when editing B5)
    val smartFormulaRange = remember(selectedRow, selectedCol, selectedColLetter) {
        if (selectedRow >= 2) "${selectedColLetter}2:${selectedColLetter}${selectedRow}"
        else "${selectedColLetter}1:${selectedColLetter}${maxOf(selectedRow, 1)}"
    }

    val committedCellRaw = selectedCell?.formula?.takeIf { it.isNotBlank() } ?: selectedCell?.value.orEmpty()
    var cellDraft by remember(safeIndex, selectedRow, selectedCol, committedCellRaw) {
        mutableStateOf(committedCellRaw)
    }

    fun updateActiveSheet(newSheet: SheetData, reEvaluate: Boolean = true) {
        val finalSheet = if (reEvaluate) OfficeDocumentWriter.evaluateSheetFormulas(newSheet) else newSheet
        if (safeIndex !in doc.sheets.indices) return
        val updatedSheets = doc.sheets.toMutableList().apply { set(safeIndex, finalSheet) }
        onUpdateDocument(doc.copy(sheets = updatedSheets))
    }

    fun commitCellEdit(newInput: String, targetRow: Int = selectedRow, targetCol: Int = selectedCol) {
        val sheet = activeSheet ?: return
        val targetCols = maxOf(sheet.columnCount, targetCol + 1)
        val targetRows = maxOf(sheet.rows.size, targetRow + 1)
        val mutableGrid = MutableList(targetRows) { r ->
            val srcRow = sheet.rows.getOrNull(r).orEmpty()
            MutableList(targetCols) { c -> srcRow.getOrElse(c) { ExcelCell("") } }
        }
        val prev = mutableGrid[targetRow][targetCol]
        val trimmed = newInput.trim()
        val updatedCell = when {
            trimmed.startsWith("=") -> prev.copy(value = "", isNumeric = true, formula = trimmed)
            trimmed.isEmpty() -> prev.copy(value = "", isNumeric = false, formula = null)
            trimmed.toDoubleOrNull() != null -> prev.copy(value = trimmed, isNumeric = true, formula = null)
            else -> prev.copy(value = newInput, isNumeric = false, formula = null)
        }
        mutableGrid[targetRow][targetCol] = updatedCell
        updateActiveSheet(
            sheet.copy(rows = mutableGrid.map { it.toList() }, columnCount = targetCols),
            reEvaluate = true
        )
    }

    fun selectCell(newRow: Int, newCol: Int) {
        if (isEditing && cellDraft != committedCellRaw) {
            commitCellEdit(cellDraft, selectedRow, selectedCol)
        }
        if (newRow == selectedRow && newCol == selectedCol && isEditing) {
            isInlineEditingCell = true
        } else {
            selectedRow = newRow
            selectedCol = newCol
            isInlineEditingCell = false
        }
    }

    fun mutateSelectedCellStyle(transform: (ExcelCell) -> ExcelCell) {
        val sheet = activeSheet ?: return
        val targetCols = maxOf(sheet.columnCount, selectedCol + 1)
        val targetRows = maxOf(sheet.rows.size, selectedRow + 1)
        val mutableGrid = MutableList(targetRows) { r ->
            val srcRow = sheet.rows.getOrNull(r).orEmpty()
            MutableList(targetCols) { c -> srcRow.getOrElse(c) { ExcelCell("") } }
        }
        mutableGrid[selectedRow][selectedCol] = transform(mutableGrid[selectedRow][selectedCol])
        updateActiveSheet(
            sheet.copy(rows = mutableGrid.map { it.toList() }, columnCount = targetCols),
            reEvaluate = false
        )
    }

    val excelFindMatchCount = remember(activeSheet, findQuery) {
        val q = findQuery.trim()
        if (q.isEmpty() || activeSheet == null) 0
        else activeSheet.rows.sumOf { row -> row.count { it.value.contains(q, ignoreCase = true) } }
    }

    fun performExcelReplace(replaceAll: Boolean) {
        val sheet = activeSheet ?: return
        val q = findQuery
        if (q.isEmpty()) return
        var replacedOnce = false
        val regex = Regex(Regex.escape(q), RegexOption.IGNORE_CASE)
        val nextRows = sheet.rows.map { row ->
            row.map { cell ->
                if (!replaceAll && replacedOnce) cell
                else if (!cell.value.contains(q, ignoreCase = true)) cell
                else {
                    val newVal = if (replaceAll) regex.replace(cell.value, replaceQuery)
                    else {
                        replacedOnce = true
                        regex.replaceFirst(cell.value, replaceQuery)
                    }
                    cell.copy(
                        value = newVal,
                        isNumeric = newVal.trim().toDoubleOrNull() != null,
                        formula = null
                    )
                }
            }
        }
        updateActiveSheet(sheet.copy(rows = nextRows), reEvaluate = true)
    }

    // Live Excel column stats (SUM, AVG, COUNT) for active column
    val colSummary = remember(activeSheet, selectedCol) {
        val nums = activeSheet?.rows?.mapNotNull { row ->
            row.getOrNull(selectedCol)?.value?.trim()?.toDoubleOrNull()
        }.orEmpty()
        if (nums.isEmpty()) null
        else Triple(nums.size, nums.sum(), nums.average())
    }

    val hScroll = rememberScrollState()
    val gridBorder = MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
    val highlightBg = MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)
    val rowNumWidth = (42f * fontScale).coerceIn(36f, 54f).dp
    val cellWidth = (118f * fontScale).coerceIn(92f, 172.dp.value).dp
    val cellMinHeight = (36f * fontScale).coerceIn(32f, 50f).dp

    Column(modifier = Modifier.fillMaxSize()) {
        // Microsoft Excel Docked Ribbon (Home | Formulas | Data) when Editing
        if (isEditing) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(accentColor.copy(alpha = 0.08f))
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ExcelRibbonTab.entries.forEach { tab ->
                            val selected = activeExcelTab == tab
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (selected) accentColor else Color.Transparent,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { activeExcelTab = tab }
                                    .testTag("excel_ribbon_${tab.name.lowercase()}")
                            ) {
                                Text(
                                    text = tab.label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "Tap cell twice to type inline",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    when (activeExcelTab) {
                        ExcelRibbonTab.HOME -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val isBold = selectedCell?.bold == true
                                val isItalic = selectedCell?.italic == true
                                val curAlign = selectedCell?.align
                                val curFmt = selectedCell?.numberFormat

                                IconButton(
                                    onClick = { mutateSelectedCellStyle { it.copy(bold = !it.bold) } },
                                    modifier = Modifier.size(34.dp).testTag("excel_cell_bold_btn")
                                ) {
                                    Icon(
                                        Icons.Default.FormatBold,
                                        contentDescription = "Bold cell",
                                        tint = if (isBold) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { mutateSelectedCellStyle { it.copy(italic = !it.italic) } },
                                    modifier = Modifier.size(34.dp).testTag("excel_cell_italic_btn")
                                ) {
                                    Icon(
                                        Icons.Default.FormatItalic,
                                        contentDescription = "Italic cell",
                                        tint = if (isItalic) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val nextAlign = when (curAlign) {
                                            null, TextAlignMode.START -> TextAlignMode.CENTER
                                            TextAlignMode.CENTER -> TextAlignMode.END
                                            TextAlignMode.END -> TextAlignMode.START
                                        }
                                        mutateSelectedCellStyle { it.copy(align = nextAlign) }
                                    },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = when (curAlign) {
                                            TextAlignMode.CENTER -> Icons.Default.FormatAlignCenter
                                            TextAlignMode.END -> Icons.AutoMirrored.Filled.FormatAlignRight
                                            else -> Icons.AutoMirrored.Filled.FormatAlignLeft
                                        },
                                        contentDescription = "Cycle alignment",
                                        tint = if (curAlign != null) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                listOf("$" to "currency", "%" to "percent", ".00" to "decimal").forEach { (lbl, fmt) ->
                                    val sel = curFmt == fmt
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (sel) accentColor.copy(alpha = 0.2f) else Color.Transparent,
                                        border = BorderStroke(1.dp, if (sel) accentColor else MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier
                                            .clickable {
                                                mutateSelectedCellStyle { it.copy(numberFormat = if (it.numberFormat == fmt) null else fmt) }
                                            }
                                            .testTag("excel_fmt_$fmt")
                                    ) {
                                        Text(
                                            lbl,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (sel) accentColor else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.width(4.dp))
                                OfficeColorSwatchRow(
                                    label = "Fill:",
                                    swatches = OFFICE_FILL_COLORS,
                                    selectedRgb = selectedCell?.bgColorRgb,
                                    onSelect = { rgb -> mutateSelectedCellStyle { it.copy(bgColorRgb = rgb) } }
                                )
                                Spacer(Modifier.width(4.dp))
                                OfficeColorSwatchRow(
                                    label = "Text:",
                                    swatches = OFFICE_TEXT_COLORS.take(5),
                                    selectedRgb = selectedCell?.textColorRgb,
                                    onSelect = { rgb -> mutateSelectedCellStyle { it.copy(textColorRgb = rgb) } }
                                )
                                IconButton(
                                    onClick = {
                                        cellDraft = ""
                                        commitCellEdit("")
                                    },
                                    modifier = Modifier.size(34.dp).testTag("excel_clear_cell_btn")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "Clear cell", modifier = Modifier.size(17.dp))
                                }
                            }
                        }

                        ExcelRibbonTab.FORMULAS -> {
                            ExcelFormulaPickerBar(
                                smartRange = smartFormulaRange,
                                onInsertFormula = { fx ->
                                    cellDraft = fx
                                    commitCellEdit(fx)
                                },
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }

                        ExcelRibbonTab.DATA -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val sheet = activeSheet
                                        if (sheet == null) {
                                            val fresh = SheetData("Sheet1", listOf(listOf(ExcelCell(""))), 1)
                                            onUpdateDocument(doc.copy(sheets = listOf(fresh)))
                                        } else {
                                            val cols = sheet.columnCount.coerceAtLeast(1)
                                            val newRow = List(cols) { ExcelCell("") }
                                            updateActiveSheet(sheet.copy(rows = sheet.rows + listOf(newRow), columnCount = cols), reEvaluate = false)
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("excel_add_row_btn")
                                ) { Text("+Row", fontSize = 12.sp) }
                                OutlinedButton(
                                    onClick = {
                                        val sheet = activeSheet ?: return@OutlinedButton
                                        if (sheet.rows.size > 1 && selectedRow in sheet.rows.indices) {
                                            val nextRows = sheet.rows.toMutableList().apply { removeAt(selectedRow) }
                                            selectedRow = selectedRow.coerceAtMost(nextRows.lastIndex)
                                            updateActiveSheet(sheet.copy(rows = nextRows), reEvaluate = true)
                                        }
                                    },
                                    enabled = (activeSheet?.rows?.size ?: 0) > 1,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("excel_del_row_btn")
                                ) { Text("-Row", fontSize = 12.sp) }
                                OutlinedButton(
                                    onClick = {
                                        val sheet = activeSheet ?: return@OutlinedButton
                                        val newCols = (sheet.columnCount + 1).coerceAtLeast(1)
                                        val baseRows = if (sheet.rows.isEmpty()) listOf(listOf(ExcelCell(""))) else sheet.rows
                                        val padded = baseRows.map { r ->
                                            if (r.size < newCols) r + List(newCols - r.size) { ExcelCell("") } else r
                                        }
                                        updateActiveSheet(sheet.copy(rows = padded, columnCount = newCols), reEvaluate = false)
                                    },
                                    enabled = activeSheet != null,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("excel_add_col_btn")
                                ) { Text("+Col", fontSize = 12.sp) }
                                OutlinedButton(
                                    onClick = {
                                        val sheet = activeSheet ?: return@OutlinedButton
                                        if (sheet.columnCount > 1 && selectedCol in 0 until sheet.columnCount) {
                                            val trimmed = sheet.rows.map { row ->
                                                row.filterIndexed { idx, _ -> idx != selectedCol }
                                            }
                                            val nextCols = sheet.columnCount - 1
                                            selectedCol = selectedCol.coerceAtMost(nextCols - 1)
                                            updateActiveSheet(sheet.copy(rows = trimmed, columnCount = nextCols), reEvaluate = true)
                                        }
                                    },
                                    enabled = (activeSheet?.columnCount ?: 0) > 1,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("excel_del_col_btn")
                                ) { Text("-Col", fontSize = 12.sp) }
                                OutlinedButton(
                                    onClick = {
                                        val sheet = activeSheet ?: return@OutlinedButton
                                        if (sheet.rows.size > 2) {
                                            val header = sheet.rows.first()
                                            val dataRows = sheet.rows.drop(1)
                                            val comparator = Comparator<List<ExcelCell>> { a, b ->
                                                val av = a.getOrNull(selectedCol)?.value.orEmpty()
                                                val bv = b.getOrNull(selectedCol)?.value.orEmpty()
                                                val an = av.toDoubleOrNull()
                                                val bn = bv.toDoubleOrNull()
                                                val cmp = if (an != null && bn != null) an.compareTo(bn)
                                                else av.compareTo(bv, ignoreCase = true)
                                                if (sortAscending) cmp else -cmp
                                            }
                                            sortAscending = !sortAscending
                                            updateActiveSheet(sheet.copy(rows = listOf(header) + dataRows.sortedWith(comparator)), reEvaluate = true)
                                        }
                                    },
                                    enabled = (activeSheet?.rows?.size ?: 0) > 2,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("excel_sort_col_btn")
                                ) {
                                    Icon(Icons.Default.SortByAlpha, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(3.dp))
                                    Text(if (sortAscending) "Sort A-Z" else "Sort Z-A", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = { showFindReplace = !showFindReplace },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("excel_find_replace_btn")
                                ) {
                                    Icon(Icons.Default.FindReplace, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(3.dp))
                                    Text("Find/Rep", fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    AnimatedVisibility(visible = showFindReplace) {
                        OfficeFindReplaceBar(
                            findQuery = findQuery,
                            replaceQuery = replaceQuery,
                            matchCount = excelFindMatchCount,
                            onFindChange = { findQuery = it },
                            onReplaceChange = { replaceQuery = it },
                            onReplaceNext = { performExcelReplace(replaceAll = false) },
                            onReplaceAll = { performExcelReplace(replaceAll = true) },
                            onClose = { showFindReplace = false },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
            HorizontalDivider(color = gridBorder)
        }

        // Classic Microsoft Excel Name Box + Formula Bar (A1 | fx [editable input] | ✓)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = accentColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = selectedRefLabel,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        ),
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp).testTag("excel_cell_ref")
                    )
                }
                Text(
                    text = "fx",
                    fontSize = 13.sp,
                    fontStyle = FontStyle.Italic,
                    fontWeight = FontWeight.Bold,
                    color = accentColor
                )
                if (isEditing && activeSheet != null) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .border(1.dp, gridBorder, RoundedCornerShape(4.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest, RoundedCornerShape(4.dp))
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        BasicTextField(
                            value = cellDraft,
                            onValueChange = { cellDraft = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 13.5.sp,
                                fontFamily = if (cellDraft.startsWith("=")) FontFamily.Monospace else FontFamily.Default
                            ),
                            cursorBrush = SolidColor(accentColor),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = {
                                commitCellEdit(cellDraft)
                                isInlineEditingCell = false
                            }),
                            modifier = Modifier.fillMaxWidth().testTag("excel_cell_editor_input"),
                            decorationBox = { inner ->
                                if (cellDraft.isEmpty()) {
                                    Text("Enter value or =SUM(A1:A5)", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                                }
                                inner()
                            }
                        )
                    }
                    IconButton(
                        onClick = {
                            commitCellEdit(cellDraft)
                            isInlineEditingCell = false
                        },
                        modifier = Modifier.size(36.dp).testTag("excel_apply_cell_btn")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = "Apply cell edit", tint = accentColor)
                    }
                } else {
                    Column(modifier = Modifier.weight(1f)) {
                        val valueText = selectedCell?.let(::formatExcelCellDisplay).orEmpty()
                        val formulaText = selectedCell?.formula
                        Text(
                            text = valueText.ifEmpty { "(empty cell)" },
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = if (valueText.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!formulaText.isNullOrBlank()) {
                            Text(
                                text = formulaText,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = accentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (!selectedCell?.value.isNullOrEmpty()) {
                        IconButton(
                            onClick = {
                                val toCopy = selectedCell?.value.orEmpty()
                                clipboard.setText(AnnotatedString(toCopy))
                                onCopiedCell("Copied $selectedRefLabel")
                            },
                            modifier = Modifier.size(36.dp).testTag("excel_copy_cell")
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy cell value", modifier = Modifier.size(17.dp))
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = gridBorder)

        if (activeSheet == null || activeSheet.rows.isEmpty() || activeSheet.columnCount == 0) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "This worksheet is empty.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            if (activeSheet.truncatedRows || activeSheet.truncatedCols) {
                Surface(
                    color = accentColor.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Showing first ${activeSheet.rows.size} rows × ${activeSheet.columnCount} columns.",
                        style = MaterialTheme.typography.labelSmall,
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            val totalGridWidth = rowNumWidth + cellWidth * activeSheet.columnCount

            // Single horizontalScroll owner wrapping sticky header + virtualized rows to avoid shared-ScrollState crashes
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .horizontalScroll(hScroll)
            ) {
                Column(
                    modifier = Modifier
                        .width(totalGridWidth)
                        .fillMaxHeight()
                ) {
                    // Sticky Column Header Row (A, B, C...)
                    Row(
                        modifier = Modifier
                            .width(totalGridWidth)
                            .background(MaterialTheme.colorScheme.surface)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(rowNumWidth)
                                .height(30.dp)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .border(0.5.dp, gridBorder),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "◢",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        for (c in 0 until activeSheet.columnCount) {
                            val isColSelected = c == selectedCol
                            Box(
                                modifier = Modifier
                                    .width(cellWidth)
                                    .height(30.dp)
                                    .background(
                                        if (isColSelected) accentColor.copy(alpha = 0.18f)
                                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                    )
                                    .border(0.5.dp, gridBorder)
                                    .clickable { selectCell(selectedRow, c) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = OfficeDocumentParser.columnIndexToLetters(c),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace
                                    ),
                                    color = if (isColSelected) accentColor else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Virtualized Microsoft Excel Spreadsheet Grid with Direct Inline Editing
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .width(totalGridWidth)
                            .testTag("excel_grid_rows")
                    ) {
                        itemsIndexed(
                            items = activeSheet.rows,
                            key = { rowIdx, _ -> "s${safeIndex}_r$rowIdx" }
                        ) { rowIdx, rowCells ->
                            val isHeaderRow = rowIdx == 0 && activeSheet.rows.size > 1
                            val isRowSelected = rowIdx == selectedRow
                            val rowBg = when {
                                isHeaderRow -> accentColor.copy(alpha = 0.06f)
                                rowIdx % 2 == 1 -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)
                                else -> MaterialTheme.colorScheme.surface
                            }

                            Row(modifier = Modifier.width(totalGridWidth).background(rowBg)) {
                                Box(
                                    modifier = Modifier
                                        .width(rowNumWidth)
                                        .defaultMinSize(minHeight = cellMinHeight)
                                        .background(
                                            if (isRowSelected) accentColor.copy(alpha = 0.18f)
                                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                        )
                                        .border(0.5.dp, gridBorder)
                                        .clickable { selectCell(rowIdx, selectedCol) }
                                        .padding(horizontal = 4.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${rowIdx + 1}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = if (isRowSelected) FontWeight.Bold else FontWeight.Normal
                                        ),
                                        color = if (isRowSelected) accentColor else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                for (c in 0 until activeSheet.columnCount) {
                                    val cell = rowCells.getOrElse(c) { ExcelCell("") }
                                    val isCellSelected = rowIdx == selectedRow && c == selectedCol
                                    val displayStr = formatExcelCellDisplay(cell)
                                    val isSearchHit = searchQuery.isNotBlank() &&
                                        displayStr.contains(searchQuery, ignoreCase = true)

                                    val customBg = cell.bgColorRgb?.let { Color(0xFF000000.toInt() or it) }
                                    val cellBg = when {
                                        isCellSelected && isEditing && isInlineEditingCell -> MaterialTheme.colorScheme.surface
                                        isCellSelected -> accentColor.copy(alpha = 0.12f)
                                        isSearchHit -> highlightBg
                                        customBg != null -> customBg
                                        else -> Color.Transparent
                                    }
                                    val cellTextColor = cell.textColorRgb?.let { Color(0xFF000000.toInt() or it) }
                                        ?: if (customBg != null && !isDarkRgb(cell.bgColorRgb)) Color(0xFF111827)
                                        else MaterialTheme.colorScheme.onSurface
                                    val cellAlignment = when (cell.align) {
                                        TextAlignMode.CENTER -> Alignment.Center
                                        TextAlignMode.END -> Alignment.CenterEnd
                                        TextAlignMode.START -> Alignment.CenterStart
                                        null -> if (cell.isNumeric && !isHeaderRow) Alignment.CenterEnd else Alignment.CenterStart
                                    }

                                    Box(
                                        modifier = Modifier
                                            .width(cellWidth)
                                            .defaultMinSize(minHeight = cellMinHeight)
                                            .background(cellBg)
                                            .border(
                                                width = if (isCellSelected) 2.dp else 0.5.dp,
                                                color = if (isCellSelected) accentColor else gridBorder
                                            )
                                            .clickable { selectCell(rowIdx, c) }
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = cellMinHeight)
                                                .padding(horizontal = 7.dp, vertical = 6.dp),
                                            contentAlignment = cellAlignment
                                        ) {
                                            if (isCellSelected && isEditing && isInlineEditingCell) {
                                                BasicTextField(
                                                    value = cellDraft,
                                                    onValueChange = { cellDraft = it },
                                                    singleLine = true,
                                                    textStyle = TextStyle(
                                                        color = cellTextColor,
                                                        fontSize = (13f * fontScale).sp,
                                                        fontWeight = if (cell.bold || isHeaderRow) FontWeight.Bold else FontWeight.Normal,
                                                        fontStyle = if (cell.italic) FontStyle.Italic else FontStyle.Normal
                                                    ),
                                                    cursorBrush = SolidColor(accentColor),
                                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                                    keyboardActions = KeyboardActions(onDone = {
                                                        commitCellEdit(cellDraft)
                                                        isInlineEditingCell = false
                                                    }),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .testTag("excel_inline_cell_input")
                                                )
                                            } else {
                                                Text(
                                                    text = highlightPlainText(displayStr, searchQuery, highlightBg),
                                                    fontSize = (13f * fontScale).sp,
                                                    fontWeight = when {
                                                        cell.bold -> FontWeight.Bold
                                                        isHeaderRow -> FontWeight.SemiBold
                                                        else -> FontWeight.Normal
                                                    },
                                                    fontStyle = if (cell.italic) FontStyle.Italic else FontStyle.Normal,
                                                    color = cellTextColor,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }

                                        // Signature Excel bottom-right fill handle dot on active cell
                                        if (isCellSelected && isEditing) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .size(6.dp)
                                                    .background(accentColor)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Live Column Stats Bar + Classic Microsoft Excel Sheet Tabs Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            shadowElevation = 6.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(color = gridBorder)
                colSummary?.let { (count, sum, avg) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(accentColor.copy(alpha = 0.08f))
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Col $selectedColLetter",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = accentColor
                        )
                        Text("COUNT: $count", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                        Text(
                            "SUM: ${String.format(Locale.US, "%,.2f", sum)}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            "AVG: ${String.format(Locale.US, "%,.2f", avg)}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .bottomAndImeSafeInsets()
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LazyRow(
                        modifier = Modifier.weight(1f).testTag("excel_sheet_tabs"),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        itemsIndexed(doc.sheets, key = { idx, sheet -> "tab_${idx}_${sheet.name}" }) { idx, sheet ->
                            val selected = idx == safeIndex
                            Box {
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        if (isEditing && cellDraft != committedCellRaw) {
                                            commitCellEdit(cellDraft)
                                        }
                                        if (selected && isEditing) {
                                            showActiveSheetMenu = true
                                        } else {
                                            onSelectSheet(idx)
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = sheet.name,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = accentColor.copy(alpha = 0.18f),
                                        selectedLabelColor = accentColor
                                    )
                                )
                                if (selected && isEditing) {
                                    DropdownMenu(
                                        expanded = showActiveSheetMenu,
                                        onDismissRequest = { showActiveSheetMenu = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Rename Sheet") },
                                            leadingIcon = { Icon(Icons.Default.DriveFileRenameOutline, null, modifier = Modifier.size(18.dp)) },
                                            onClick = {
                                                showActiveSheetMenu = false
                                                showRenameSheetDialog = true
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Duplicate Sheet") },
                                            leadingIcon = { Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(18.dp)) },
                                            onClick = {
                                                showActiveSheetMenu = false
                                                val copyName = "${sheet.name} Copy".take(31)
                                                val dup = sheet.copy(name = copyName)
                                                onUpdateDocument(doc.copy(sheets = doc.sheets + dup))
                                                onSelectSheet(doc.sheets.size)
                                            }
                                        )
                                        if (doc.sheets.size > 1) {
                                            DropdownMenuItem(
                                                text = { Text("Delete Sheet", color = MaterialTheme.colorScheme.error) },
                                                leadingIcon = {
                                                    Icon(Icons.Default.DeleteOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                                },
                                                onClick = {
                                                    showActiveSheetMenu = false
                                                    val remaining = doc.sheets.toMutableList().apply { removeAt(safeIndex) }
                                                    onUpdateDocument(doc.copy(sheets = remaining))
                                                    onSelectSheet(safeIndex.coerceAtMost(remaining.lastIndex))
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (isEditing) {
                            item(key = "excel_add_sheet_tab") {
                                IconButton(
                                    onClick = {
                                        val nextName = "Sheet${doc.sheets.size + 1}"
                                        val fresh = SheetData(
                                            name = nextName,
                                            rows = List(6) { List(4) { ExcelCell("") } },
                                            columnCount = 4
                                        )
                                        onUpdateDocument(doc.copy(sheets = doc.sheets + fresh))
                                        onSelectSheet(doc.sheets.size)
                                    },
                                    modifier = Modifier.size(36.dp).testTag("excel_add_sheet_btn")
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "Add new worksheet", tint = accentColor)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRenameSheetDialog && activeSheet != null) {
        var sheetNameInput by remember(activeSheet.name) { mutableStateOf(activeSheet.name) }
        AlertDialog(
            onDismissRequest = { showRenameSheetDialog = false },
            title = { Text("Rename Sheet") },
            text = {
                OutlinedTextField(
                    value = sheetNameInput,
                    onValueChange = { sheetNameInput = it },
                    label = { Text("Sheet name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleaned = sheetNameInput.trim().take(31)
                        if (cleaned.isNotEmpty()) {
                            val updatedSheets = doc.sheets.toMutableList().apply {
                                set(safeIndex, activeSheet.copy(name = cleaned))
                            }
                            onUpdateDocument(doc.copy(sheets = updatedSheets))
                        }
                        showRenameSheetDialog = false
                    },
                    enabled = sheetNameInput.trim().isNotEmpty()
                ) {
                    Text("Rename")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameSheetDialog = false }) { Text("Cancel") }
            }
        )
    }
}
