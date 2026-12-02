package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.Functions
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ExcelCell
import java.util.Locale

/**
 * Lightweight bounded undo/redo stack for Word, Excel, and PowerPoint documents.
 */
class OfficeUndoStack<T>(private val maxDepth: Int = 30) {
    private val undoStack = mutableStateListOf<T>()
    private val redoStack = mutableStateListOf<T>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun pushSnapshot(currentState: T) {
        if (undoStack.lastOrNull() == currentState) return
        undoStack.add(currentState)
        if (undoStack.size > maxDepth) {
            undoStack.removeAt(0)
        }
        redoStack.clear()
    }

    fun undo(currentState: T): T? {
        if (undoStack.isEmpty()) return null
        val prev = undoStack.removeAt(undoStack.lastIndex)
        redoStack.add(currentState)
        return prev
    }

    fun redo(currentState: T): T? {
        if (redoStack.isEmpty()) return null
        val next = redoStack.removeAt(redoStack.lastIndex)
        undoStack.add(currentState)
        return next
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }
}

@Composable
fun <T> rememberOfficeUndoStack(key: Any?): OfficeUndoStack<T> {
    return remember(key) { OfficeUndoStack() }
}

/**
 * Shared Find & Replace ribbon for Microsoft Word & Excel editors.
 */
@Composable
fun OfficeFindReplaceBar(
    findQuery: String,
    replaceQuery: String,
    matchCount: Int,
    onFindChange: (String) -> Unit,
    onReplaceChange: (String) -> Unit,
    onReplaceNext: () -> Unit,
    onReplaceAll: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    Icons.Default.FindReplace,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    if (findQuery.isEmpty()) {
                        Text("Find text...", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    BasicTextField(
                        value = findQuery,
                        onValueChange = onFindChange,
                        singleLine = true,
                        textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("office_find_input")
                    )
                }
                if (findQuery.isNotBlank()) {
                    Text(
                        "$matchCount",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (matchCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close Find and Replace", modifier = Modifier.size(16.dp))
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    if (replaceQuery.isEmpty()) {
                        Text("Replace with...", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    BasicTextField(
                        value = replaceQuery,
                        onValueChange = onReplaceChange,
                        singleLine = true,
                        textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("office_replace_input")
                    )
                }
                OutlinedButton(
                    onClick = onReplaceNext,
                    enabled = findQuery.isNotBlank() && matchCount > 0,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    modifier = Modifier
                        .height(30.dp)
                        .testTag("office_replace_one_btn")
                ) {
                    Text("Replace", fontSize = 11.sp)
                }
                FilledTonalButton(
                    onClick = onReplaceAll,
                    enabled = findQuery.isNotBlank() && matchCount > 0,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    modifier = Modifier
                        .height(30.dp)
                        .testTag("office_replace_all_btn")
                ) {
                    Text("All", fontSize = 11.sp)
                }
            }
        }
    }
}

val OFFICE_TEXT_COLORS = listOf(
    "Auto" to null,
    "Navy" to 0x1E3A8A,
    "Red" to 0xC62828,
    "Green" to 0x1B7A43,
    "Orange" to 0xC2410C,
    "Purple" to 0x6D28D9,
    "Teal" to 0x0F766E
)

val OFFICE_FILL_COLORS = listOf(
    "None" to null,
    "Cream" to 0xFEF3C7,
    "Mint" to 0xDCFCE7,
    "Sky" to 0xDBEAFE,
    "Rose" to 0xFFE4E6,
    "Lavender" to 0xEDE9FE,
    "Slate" to 0xE2E8F0
)

data class SlideThemePreset(
    val name: String,
    val bgRgb: Int?
)

val SLIDE_THEME_PRESETS = listOf(
    SlideThemePreset("Classic", null),
    SlideThemePreset("Navy", 0x1B2A4A),
    SlideThemePreset("Forest", 0x183A2F),
    SlideThemePreset("Warm", 0xFDF6EC),
    SlideThemePreset("Slate", 0x1E242E),
    SlideThemePreset("Ocean", 0xE8F3FC)
)

fun isDarkRgb(rgb: Int?): Boolean {
    if (rgb == null) return false
    val r = (rgb shr 16) and 0xFF
    val g = (rgb shr 8) and 0xFF
    val b = rgb and 0xFF
    val luminance = 0.299 * r + 0.587 * g + 0.114 * b
    return luminance < 135.0
}

@Composable
fun OfficeColorSwatchRow(
    label: String,
    swatches: List<Pair<String, Int?>>,
    selectedRgb: Int?,
    onSelect: (Int?) -> Unit,
    modifier: Modifier = Modifier,
    scrollable: Boolean = false
) {
    Row(
        modifier = if (scrollable) modifier.horizontalScroll(rememberScrollState()) else modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (label.isNotBlank()) {
            Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium)
        }
        swatches.forEach { (_, rgb) ->
            val selected = selectedRgb == rgb
            val displayColor = if (rgb != null) Color(0xFF000000.toInt() or rgb) else Color.Transparent
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (rgb != null) displayColor else MaterialTheme.colorScheme.surface)
                    .border(
                        width = if (selected) 2.5.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        shape = CircleShape
                    )
                    .clickable { onSelect(rgb) },
                contentAlignment = Alignment.Center
            ) {
                if (rgb == null) {
                    Text("×", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/**
 * 1-tap Excel formula builder chips (=SUM, =AVERAGE, =MIN, =MAX, =COUNT, =IF).
 */
@Composable
fun ExcelFormulaPickerBar(
    smartRange: String,
    onInsertFormula: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val templates = remember(smartRange) {
        listOf(
            "SUM" to "=SUM($smartRange)",
            "AVG" to "=AVERAGE($smartRange)",
            "MIN" to "=MIN($smartRange)",
            "MAX" to "=MAX($smartRange)",
            "COUNT" to "=COUNT($smartRange)",
            "IF" to "=IF(${smartRange.substringBefore(':')}=0, \"No\", \"Yes\")"
        )
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            Icons.Default.Functions,
            contentDescription = "Quick formulas",
            tint = Color(0xFF1D6F42),
            modifier = Modifier.size(16.dp)
        )
        templates.forEach { (label, formula) ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF1D6F42).copy(alpha = 0.12f),
                border = BorderStroke(1.dp, Color(0xFF1D6F42).copy(alpha = 0.35f)),
                modifier = Modifier
                    .clickable { onInsertFormula(formula) }
                    .testTag("excel_quick_fx_${label.lowercase()}")
            ) {
                Text(
                    "=$label",
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1D6F42),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

/**
 * Applies Excel cell numberFormat ("currency", "percent", "decimal") for UI display while keeping raw value intact.
 */
fun formatExcelCellDisplay(cell: ExcelCell): String {
    val raw = cell.value
    if (raw.isBlank()) return ""
    val num = raw.toDoubleOrNull() ?: return raw
    return when (cell.numberFormat) {
        "currency" -> String.format(Locale.US, "$%,.2f", num)
        "percent" -> String.format(Locale.US, "%.1f%%", num * 100.0)
        "decimal" -> String.format(Locale.US, "%,.2f", num)
        else -> raw
    }
}
