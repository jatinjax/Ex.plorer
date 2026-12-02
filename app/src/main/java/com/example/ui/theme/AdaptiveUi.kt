package com.example.ui.theme

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Container-based responsive width buckets so layouts adapt predictably across
 * compact phones (320-359dp), standard Android phones across all OEMs,
 * foldables (Galaxy Z Fold/Flip, Pixel Fold, OnePlus Open), tablets, and desktop/DeX.
 */
enum class DeviceWidthClass {
    ULTRA_COMPACT, // < 360.dp (compact phones, cover displays, narrow split-screen)
    COMPACT,       // 360.dp .. 599.dp (standard phones across all brands)
    MEDIUM,        // 600.dp .. 839.dp (unfolded foldables, small tablets, landscape phones)
    EXPANDED       // >= 840.dp (tablets, Samsung DeX, ChromeOS)
}

/**
 * Container-based vertical height buckets for landscape phones, split-screen multi-window,
 * and tall 20:9 / 21:9 displays (Sony, Samsung Ultra, Xiaomi, Vivo, OnePlus).
 */
enum class DeviceHeightClass {
    SHORT,   // < 480.dp (landscape phones, top/bottom split-screen)
    NORMAL,  // 480.dp .. 849.dp
    TALL     // >= 850.dp (tall modern aspect ratios & tablets)
}

@Immutable
data class AdaptiveUiMetrics(
    val widthClass: DeviceWidthClass,
    val heightClass: DeviceHeightClass,
    val windowWidth: Dp,
    val windowHeight: Dp,
    val isLandscape: Boolean,
    val isShortHeight: Boolean,
    val peekingSidebarWidth: Dp,
    val centerRailWidth: Dp,
    val topBarHorizontalPadding: Dp,
    val contentHorizontalPadding: Dp,
    val dialogMaxWidth: Dp,
    val dialogMaxHeight: Dp,
    val readableContentMaxWidth: Dp,
    val gridMinTileWidth: Dp
)

fun computeAdaptiveUiMetrics(windowWidth: Dp, windowHeight: Dp): AdaptiveUiMetrics {
    val widthClass = when {
        windowWidth < 360.dp -> DeviceWidthClass.ULTRA_COMPACT
        windowWidth < 600.dp -> DeviceWidthClass.COMPACT
        windowWidth < 840.dp -> DeviceWidthClass.MEDIUM
        else -> DeviceWidthClass.EXPANDED
    }
    val heightClass = when {
        windowHeight < 480.dp -> DeviceHeightClass.SHORT
        windowHeight < 850.dp -> DeviceHeightClass.NORMAL
        else -> DeviceHeightClass.TALL
    }
    val isLandscape = windowWidth > windowHeight
    val isShortHeight = heightClass == DeviceHeightClass.SHORT

    val peekingSidebarWidth = when (widthClass) {
        DeviceWidthClass.ULTRA_COMPACT -> 58.dp
        DeviceWidthClass.COMPACT -> 66.dp
        DeviceWidthClass.MEDIUM -> 72.dp
        DeviceWidthClass.EXPANDED -> 76.dp
    }
    val centerRailWidth = when (widthClass) {
        DeviceWidthClass.ULTRA_COMPACT -> 46.dp
        DeviceWidthClass.COMPACT -> 50.dp
        DeviceWidthClass.MEDIUM -> 54.dp
        DeviceWidthClass.EXPANDED -> 58.dp
    }
    val topBarHorizontalPadding = when (widthClass) {
        DeviceWidthClass.ULTRA_COMPACT -> 2.dp
        DeviceWidthClass.COMPACT -> 4.dp
        DeviceWidthClass.MEDIUM -> 8.dp
        DeviceWidthClass.EXPANDED -> 12.dp
    }
    val contentHorizontalPadding = when (widthClass) {
        DeviceWidthClass.ULTRA_COMPACT -> 8.dp
        DeviceWidthClass.COMPACT -> 12.dp
        DeviceWidthClass.MEDIUM -> 16.dp
        DeviceWidthClass.EXPANDED -> 20.dp
    }
    val dialogMaxWidth = when (widthClass) {
        DeviceWidthClass.ULTRA_COMPACT -> 312.dp
        DeviceWidthClass.COMPACT -> 380.dp
        DeviceWidthClass.MEDIUM -> 480.dp
        DeviceWidthClass.EXPANDED -> 540.dp
    }
    val dialogMaxHeight = (windowHeight * 0.86f).coerceIn(260.dp, 620.dp)
    val gridMinTileWidth = when (widthClass) {
        DeviceWidthClass.ULTRA_COMPACT -> 92.dp
        DeviceWidthClass.COMPACT -> 104.dp
        DeviceWidthClass.MEDIUM -> 116.dp
        DeviceWidthClass.EXPANDED -> 132.dp
    }

    return AdaptiveUiMetrics(
        widthClass = widthClass,
        heightClass = heightClass,
        windowWidth = windowWidth,
        windowHeight = windowHeight,
        isLandscape = isLandscape,
        isShortHeight = isShortHeight,
        peekingSidebarWidth = peekingSidebarWidth,
        centerRailWidth = centerRailWidth,
        topBarHorizontalPadding = topBarHorizontalPadding,
        contentHorizontalPadding = contentHorizontalPadding,
        dialogMaxWidth = dialogMaxWidth,
        dialogMaxHeight = dialogMaxHeight,
        readableContentMaxWidth = 760.dp,
        gridMinTileWidth = gridMinTileWidth
    )
}

val LocalAdaptiveUi = staticCompositionLocalOf {
    computeAdaptiveUiMetrics(windowWidth = 411.dp, windowHeight = 891.dp)
}

/**
 * Safe insets for top app bars across all Android OEMs:
 * - Portrait: clears status bar + camera punch-hole / notch / waterfall cutout.
 * - Landscape: clears status bar + left/right camera cutout + left/right 3-button nav bar.
 */
@Composable
fun Modifier.topBarSafeInsets(): Modifier = this.windowInsetsPadding(
    WindowInsets.statusBars
        .union(WindowInsets.displayCutout)
        .union(WindowInsets.navigationBars)
        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
)

/**
 * Safe insets for bottom toolbars, snackbars, mini-players, and non-IME bottom containers:
 * - Clears gesture bar / 3-button nav bar on the bottom AND cutouts / side nav bars horizontally.
 */
@Composable
fun Modifier.bottomBarSafeInsets(): Modifier = this.windowInsetsPadding(
    WindowInsets.navigationBars
        .union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
)

/**
 * Safe insets for screens with text inputs, search bars, or editors:
 * - Clears bottom nav bar, soft keyboard (Samsung/Gboard/MIUI/SwiftKey), and horizontal cutouts.
 */
@Composable
fun Modifier.bottomAndImeSafeInsets(): Modifier = this.windowInsetsPadding(
    WindowInsets.navigationBars
        .union(WindowInsets.ime)
        .union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
)

/**
 * Safe horizontal insets for main content containers and sidebars so landscape camera cutouts
 * and side 3-button navigation bars never clip file lists, buttons, or rails.
 */
@Composable
fun Modifier.horizontalSafeInsets(): Modifier = this.windowInsetsPadding(
    WindowInsets.displayCutout
        .union(WindowInsets.navigationBars)
        .only(WindowInsetsSides.Horizontal)
)

/**
 * Caps single-column settings, forms, and utility screens to a comfortable reading width on
 * tablets, foldables, and Samsung DeX while staying full-width on phones.
 */
@Composable
fun Modifier.readableWidthCap(maxWidth: Dp = LocalAdaptiveUi.current.readableContentMaxWidth): Modifier =
    this.widthIn(max = maxWidth)
