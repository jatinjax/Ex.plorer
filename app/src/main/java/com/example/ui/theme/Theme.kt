package com.example.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.example.model.DarkThemeOption
import com.example.model.ThemeMode

@Immutable
data class XPlorerPalette(
    val treeGuide: Color,
    val folderAmber: Color,
    val archiveViolet: Color,
    val mediaTeal: Color,
    val codeIndigo: Color,
    val apkOrange: Color,
    val successEmerald: Color,
    val selectedRowBg: Color,
    val focusedRowBg: Color,
    val focusedRowBorder: Color,
    val paneBackground: Color,
    val breadcrumbPillBg: Color,
    val railBackground: Color,
    val gutterBackground: Color,
    val expandTriangle: Color,
    val storageBarFill: Color,
    val activePaneBorder: Color,
    val inactivePaneDim: Color
)

@Immutable
data class ThemePreviewSwatch(
    val background: Color,
    val surface: Color,
    val folderAccent: Color,
    val primaryAccent: Color
)

val LocalXPlorerPalette = staticCompositionLocalOf {
    XPlorerPalette(
        treeGuide = SageTreeGuide,
        folderAmber = AmberFolder,
        archiveViolet = VioletArchive,
        mediaTeal = TealMedia,
        codeIndigo = IndigoCode,
        apkOrange = OrangeApk,
        successEmerald = EmeraldSuccess,
        selectedRowBg = SageSurfaceHighlight,
        focusedRowBg = SageSurfaceHighlight,
        focusedRowBorder = AmberFolder,
        paneBackground = SagePaneBg,
        breadcrumbPillBg = SageBreadcrumbPill,
        railBackground = SageRailBg,
        gutterBackground = SageGutterBg,
        expandTriangle = SageTriangleBlue,
        storageBarFill = SageStorageTeal,
        activePaneBorder = AmberFolder,
        inactivePaneDim = SageOnSurfaceMuted
    )
}

fun themePreviewSwatch(mode: ThemeMode): ThemePreviewSwatch = when (mode) {
    ThemeMode.XPLORE_SAGE -> ThemePreviewSwatch(SagePaneBg, SageSurfaceHighlight, AmberFolder, SageBreadcrumbPill)
    ThemeMode.DARK_CLASSIC -> ThemePreviewSwatch(DarkBackground, DarkSurface, AmberFolder, CyanAccent)
    ThemeMode.AMOLED_BLACK -> ThemePreviewSwatch(AmoledBackground, AmoledSurfaceElevated, AmberFolder, CyanAccent)
    ThemeMode.MIDNIGHT_NAVY -> ThemePreviewSwatch(NavyBackground, NavySurfaceElevated, GoldFolder, CyanAccent)
    ThemeMode.FOREST_EMERALD -> ThemePreviewSwatch(ForestBackground, ForestSurfaceElevated, LimeFolder, EmeraldSuccess)
    ThemeMode.CRIMSON_GRAPHITE -> ThemePreviewSwatch(CrimsonBackground, CrimsonSurfaceElevated, AmberFolder, CoralAccent)
    ThemeMode.LIGHT_CLASSIC -> ThemePreviewSwatch(LightBackground, LightSurface, AmberFolderDeep, CyanAccentDeep)
    ThemeMode.WARM_SEPIA -> ThemePreviewSwatch(SepiaBackground, SepiaSurface, TerracottaFolder, CyanAccentDeep)
    ThemeMode.SYSTEM_DYNAMIC -> ThemePreviewSwatch(DarkSurfaceElevated, LightSurfaceElevated, AmberFolder, CyanAccent)
}

private val XploreSageScheme = lightColorScheme(
    primary = SageTriangleBlue,
    onPrimary = Color.White,
    primaryContainer = SageElevated,
    onPrimaryContainer = SageOnSurface,
    secondary = AmberFolder,
    onSecondary = Color.White,
    secondaryContainer = SageSurfaceHighlight,
    onSecondaryContainer = SageOnSurface,
    tertiary = SageStorageTeal,
    background = SagePaneBg,
    onBackground = SageOnSurface,
    surface = SageTopBarBg,
    onSurface = SageOnSurface,
    surfaceVariant = SageRailBg,
    onSurfaceVariant = SageOnSurfaceMuted,
    outline = SageOutline,
    error = RoseDanger,
    onError = Color.White
)

private val DarkClassicScheme = darkColorScheme(
    primary = CyanAccent,
    onPrimary = DarkBackground,
    primaryContainer = DarkSurfaceHighlight,
    onPrimaryContainer = CyanAccent,
    secondary = AmberFolder,
    onSecondary = DarkBackground,
    secondaryContainer = DarkSurfaceElevated,
    onSecondaryContainer = AmberFolder,
    tertiary = VioletArchive,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceElevated,
    onSurfaceVariant = DarkOnSurfaceMuted,
    outline = DarkOutline,
    error = RoseDanger,
    onError = Color.White
)

private val AmoledBlackScheme = darkColorScheme(
    primary = CyanAccent,
    onPrimary = AmoledBackground,
    primaryContainer = AmoledSurfaceHighlight,
    onPrimaryContainer = CyanAccent,
    secondary = AmberFolder,
    onSecondary = AmoledBackground,
    secondaryContainer = AmoledSurfaceElevated,
    onSecondaryContainer = AmberFolder,
    tertiary = VioletArchive,
    background = AmoledBackground,
    onBackground = DarkOnSurface,
    surface = AmoledSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = AmoledSurfaceElevated,
    onSurfaceVariant = DarkOnSurfaceMuted,
    outline = AmoledOutline,
    error = RoseDanger,
    onError = Color.White
)

private val MidnightNavyScheme = darkColorScheme(
    primary = CyanAccent,
    onPrimary = NavyBackground,
    primaryContainer = NavySurfaceHighlight,
    onPrimaryContainer = CyanAccent,
    secondary = GoldFolder,
    onSecondary = NavyBackground,
    secondaryContainer = NavySurfaceElevated,
    onSecondaryContainer = GoldFolder,
    tertiary = VioletArchive,
    background = NavyBackground,
    onBackground = NavyOnSurface,
    surface = NavySurface,
    onSurface = NavyOnSurface,
    surfaceVariant = NavySurfaceElevated,
    onSurfaceVariant = NavyOnSurfaceMuted,
    outline = NavyOutline,
    error = RoseDanger,
    onError = Color.White
)

private val ForestEmeraldScheme = darkColorScheme(
    primary = EmeraldSuccess,
    onPrimary = ForestBackground,
    primaryContainer = ForestSurfaceHighlight,
    onPrimaryContainer = EmeraldSuccess,
    secondary = LimeFolder,
    onSecondary = ForestBackground,
    secondaryContainer = ForestSurfaceElevated,
    onSecondaryContainer = LimeFolder,
    tertiary = TealMedia,
    background = ForestBackground,
    onBackground = ForestOnSurface,
    surface = ForestSurface,
    onSurface = ForestOnSurface,
    surfaceVariant = ForestSurfaceElevated,
    onSurfaceVariant = ForestOnSurfaceMuted,
    outline = ForestOutline,
    error = RoseDanger,
    onError = Color.White
)

private val CrimsonGraphiteScheme = darkColorScheme(
    primary = CoralAccent,
    onPrimary = CrimsonBackground,
    primaryContainer = CrimsonSurfaceHighlight,
    onPrimaryContainer = CoralAccent,
    secondary = AmberFolder,
    onSecondary = CrimsonBackground,
    secondaryContainer = CrimsonSurfaceElevated,
    onSecondaryContainer = AmberFolder,
    tertiary = VioletArchive,
    background = CrimsonBackground,
    onBackground = CrimsonOnSurface,
    surface = CrimsonSurface,
    onSurface = CrimsonOnSurface,
    surfaceVariant = CrimsonSurfaceElevated,
    onSurfaceVariant = CrimsonOnSurfaceMuted,
    outline = CrimsonOutline,
    error = RoseDanger,
    onError = Color.White
)

private val LightClassicScheme = lightColorScheme(
    primary = CyanAccentDeep,
    onPrimary = Color.White,
    primaryContainer = LightSurfaceHighlight,
    onPrimaryContainer = CyanAccentDeep,
    secondary = AmberFolderDeep,
    onSecondary = Color.White,
    secondaryContainer = LightSurfaceElevated,
    onSecondaryContainer = AmberFolderDeep,
    tertiary = VioletArchive,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceElevated,
    onSurfaceVariant = LightOnSurfaceMuted,
    outline = LightOutline,
    error = RoseDanger,
    onError = Color.White
)

private val WarmSepiaScheme = lightColorScheme(
    primary = CyanAccentDeep,
    onPrimary = Color.White,
    primaryContainer = SepiaSurfaceHighlight,
    onPrimaryContainer = CyanAccentDeep,
    secondary = TerracottaFolder,
    onSecondary = Color.White,
    secondaryContainer = SepiaSurfaceElevated,
    onSecondaryContainer = TerracottaFolder,
    tertiary = VioletArchive,
    background = SepiaBackground,
    onBackground = SepiaOnSurface,
    surface = SepiaSurface,
    onSurface = SepiaOnSurface,
    surfaceVariant = SepiaSurfaceElevated,
    onSurfaceVariant = SepiaOnSurfaceMuted,
    outline = SepiaOutline,
    error = RoseDanger,
    onError = Color.White
)

@Composable
fun XPlorerTheme(
    themeMode: ThemeMode = ThemeMode.XPLORE_SAGE,
    darkThemeOption: DarkThemeOption = DarkThemeOption.AUTO,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val effectiveSystemDark = when (darkThemeOption) {
        DarkThemeOption.AUTO -> systemDark
        DarkThemeOption.DARK -> true
        DarkThemeOption.LIGHT -> false
    }
    val effectiveThemeMode = when (darkThemeOption) {
        DarkThemeOption.AUTO -> themeMode
        DarkThemeOption.DARK -> when (themeMode) {
            ThemeMode.XPLORE_SAGE, ThemeMode.LIGHT_CLASSIC, ThemeMode.WARM_SEPIA -> ThemeMode.DARK_CLASSIC
            else -> themeMode
        }
        DarkThemeOption.LIGHT -> when (themeMode) {
            ThemeMode.DARK_CLASSIC, ThemeMode.AMOLED_BLACK, ThemeMode.MIDNIGHT_NAVY,
            ThemeMode.FOREST_EMERALD, ThemeMode.CRIMSON_GRAPHITE -> ThemeMode.LIGHT_CLASSIC
            else -> themeMode
        }
    }

    val isDark = when (effectiveThemeMode) {
        ThemeMode.XPLORE_SAGE, ThemeMode.LIGHT_CLASSIC, ThemeMode.WARM_SEPIA -> false
        ThemeMode.SYSTEM_DYNAMIC -> effectiveSystemDark
        else -> true
    }

    val colorScheme: ColorScheme = when (effectiveThemeMode) {
        ThemeMode.XPLORE_SAGE -> XploreSageScheme
        ThemeMode.DARK_CLASSIC -> DarkClassicScheme
        ThemeMode.AMOLED_BLACK -> AmoledBlackScheme
        ThemeMode.MIDNIGHT_NAVY -> MidnightNavyScheme
        ThemeMode.FOREST_EMERALD -> ForestEmeraldScheme
        ThemeMode.CRIMSON_GRAPHITE -> CrimsonGraphiteScheme
        ThemeMode.LIGHT_CLASSIC -> LightClassicScheme
        ThemeMode.WARM_SEPIA -> WarmSepiaScheme
        ThemeMode.SYSTEM_DYNAMIC -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (effectiveSystemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (effectiveSystemDark) DarkClassicScheme else LightClassicScheme
            }
        }
    }

    val palette = when (effectiveThemeMode) {
        ThemeMode.XPLORE_SAGE -> XPlorerPalette(
            treeGuide = SageTreeGuide,
            folderAmber = AmberFolder,
            archiveViolet = VioletArchive,
            mediaTeal = TealMedia,
            codeIndigo = IndigoCode,
            apkOrange = OrangeApk,
            successEmerald = EmeraldSuccess,
            selectedRowBg = AmberFolder.copy(alpha = 0.25f),
            focusedRowBg = SageSurfaceHighlight,
            focusedRowBorder = AmberFolder,
            paneBackground = SagePaneBg,
            breadcrumbPillBg = SageBreadcrumbPill,
            railBackground = SageRailBg,
            gutterBackground = SageGutterBg,
            expandTriangle = SageTriangleBlue,
            storageBarFill = SageStorageTeal,
            activePaneBorder = AmberFolder,
            inactivePaneDim = SageOnSurfaceMuted
        )
        ThemeMode.DARK_CLASSIC -> XPlorerPalette(
            treeGuide = DarkTreeGuide,
            folderAmber = AmberFolder,
            archiveViolet = VioletArchive,
            mediaTeal = TealMedia,
            codeIndigo = IndigoCode,
            apkOrange = OrangeApk,
            successEmerald = EmeraldSuccess,
            selectedRowBg = AmberFolder.copy(alpha = 0.20f),
            focusedRowBg = DarkSurfaceHighlight,
            focusedRowBorder = AmberFolder,
            paneBackground = DarkSurface,
            breadcrumbPillBg = CyanAccent.copy(alpha = 0.25f),
            railBackground = DarkSurfaceElevated,
            gutterBackground = DarkOutline,
            expandTriangle = CyanAccent,
            storageBarFill = EmeraldSuccess,
            activePaneBorder = AmberFolder,
            inactivePaneDim = DarkOnSurfaceMuted
        )
        ThemeMode.AMOLED_BLACK -> XPlorerPalette(
            treeGuide = AmoledOutline,
            folderAmber = AmberFolder,
            archiveViolet = VioletArchive,
            mediaTeal = TealMedia,
            codeIndigo = IndigoCode,
            apkOrange = OrangeApk,
            successEmerald = EmeraldSuccess,
            selectedRowBg = AmberFolder.copy(alpha = 0.22f),
            focusedRowBg = AmoledSurfaceHighlight,
            focusedRowBorder = AmberFolder,
            paneBackground = AmoledSurface,
            breadcrumbPillBg = CyanAccent.copy(alpha = 0.22f),
            railBackground = AmoledSurfaceElevated,
            gutterBackground = AmoledOutline,
            expandTriangle = CyanAccent,
            storageBarFill = EmeraldSuccess,
            activePaneBorder = AmberFolder,
            inactivePaneDim = DarkOnSurfaceMuted
        )
        ThemeMode.MIDNIGHT_NAVY -> XPlorerPalette(
            treeGuide = NavyOutline,
            folderAmber = GoldFolder,
            archiveViolet = VioletArchive,
            mediaTeal = TealMedia,
            codeIndigo = IndigoCode,
            apkOrange = OrangeApk,
            successEmerald = EmeraldSuccess,
            selectedRowBg = GoldFolder.copy(alpha = 0.20f),
            focusedRowBg = NavySurfaceHighlight,
            focusedRowBorder = GoldFolder,
            paneBackground = NavySurface,
            breadcrumbPillBg = CyanAccent.copy(alpha = 0.22f),
            railBackground = NavySurfaceElevated,
            gutterBackground = NavyOutline,
            expandTriangle = CyanAccent,
            storageBarFill = EmeraldSuccess,
            activePaneBorder = GoldFolder,
            inactivePaneDim = NavyOnSurfaceMuted
        )
        ThemeMode.FOREST_EMERALD -> XPlorerPalette(
            treeGuide = ForestOutline,
            folderAmber = LimeFolder,
            archiveViolet = VioletArchive,
            mediaTeal = TealMedia,
            codeIndigo = IndigoCode,
            apkOrange = OrangeApk,
            successEmerald = EmeraldSuccess,
            selectedRowBg = EmeraldSuccess.copy(alpha = 0.22f),
            focusedRowBg = ForestSurfaceHighlight,
            focusedRowBorder = LimeFolder,
            paneBackground = ForestSurface,
            breadcrumbPillBg = EmeraldSuccess.copy(alpha = 0.24f),
            railBackground = ForestSurfaceElevated,
            gutterBackground = ForestOutline,
            expandTriangle = EmeraldSuccess,
            storageBarFill = EmeraldSuccess,
            activePaneBorder = EmeraldSuccess,
            inactivePaneDim = ForestOnSurfaceMuted
        )
        ThemeMode.CRIMSON_GRAPHITE -> XPlorerPalette(
            treeGuide = CrimsonOutline,
            folderAmber = AmberFolder,
            archiveViolet = VioletArchive,
            mediaTeal = TealMedia,
            codeIndigo = IndigoCode,
            apkOrange = OrangeApk,
            successEmerald = EmeraldSuccess,
            selectedRowBg = CoralAccent.copy(alpha = 0.20f),
            focusedRowBg = CrimsonSurfaceHighlight,
            focusedRowBorder = CoralAccent,
            paneBackground = CrimsonSurface,
            breadcrumbPillBg = CoralAccent.copy(alpha = 0.24f),
            railBackground = CrimsonSurfaceElevated,
            gutterBackground = CrimsonOutline,
            expandTriangle = CoralAccent,
            storageBarFill = EmeraldSuccess,
            activePaneBorder = CoralAccent,
            inactivePaneDim = CrimsonOnSurfaceMuted
        )
        ThemeMode.LIGHT_CLASSIC -> XPlorerPalette(
            treeGuide = LightTreeGuide,
            folderAmber = AmberFolderDeep,
            archiveViolet = VioletArchive,
            mediaTeal = TealMedia,
            codeIndigo = IndigoCode,
            apkOrange = OrangeApk,
            successEmerald = EmeraldSuccess,
            selectedRowBg = AmberFolderDeep.copy(alpha = 0.16f),
            focusedRowBg = LightSurfaceHighlight,
            focusedRowBorder = AmberFolderDeep,
            paneBackground = LightBackground,
            breadcrumbPillBg = CyanAccentDeep.copy(alpha = 0.22f),
            railBackground = LightSurface,
            gutterBackground = LightOutline,
            expandTriangle = CyanAccentDeep,
            storageBarFill = SageStorageTeal,
            activePaneBorder = AmberFolderDeep,
            inactivePaneDim = LightOnSurfaceMuted
        )
        ThemeMode.WARM_SEPIA -> XPlorerPalette(
            treeGuide = SepiaTreeGuide,
            folderAmber = TerracottaFolder,
            archiveViolet = VioletArchive,
            mediaTeal = TealMedia,
            codeIndigo = IndigoCode,
            apkOrange = OrangeApk,
            successEmerald = EmeraldSuccess,
            selectedRowBg = TerracottaFolder.copy(alpha = 0.16f),
            focusedRowBg = SepiaSurfaceHighlight,
            focusedRowBorder = TerracottaFolder,
            paneBackground = SepiaBackground,
            breadcrumbPillBg = TerracottaFolder.copy(alpha = 0.22f),
            railBackground = SepiaSurface,
            gutterBackground = SepiaOutline,
            expandTriangle = CyanAccentDeep,
            storageBarFill = SageStorageTeal,
            activePaneBorder = TerracottaFolder,
            inactivePaneDim = SepiaOnSurfaceMuted
        )
        ThemeMode.SYSTEM_DYNAMIC -> XPlorerPalette(
            treeGuide = colorScheme.outline,
            folderAmber = if (effectiveSystemDark) AmberFolder else AmberFolderDeep,
            archiveViolet = VioletArchive,
            mediaTeal = TealMedia,
            codeIndigo = IndigoCode,
            apkOrange = OrangeApk,
            successEmerald = EmeraldSuccess,
            selectedRowBg = colorScheme.primary.copy(alpha = 0.18f),
            focusedRowBg = colorScheme.surfaceVariant,
            focusedRowBorder = colorScheme.primary,
            paneBackground = colorScheme.background,
            breadcrumbPillBg = colorScheme.primaryContainer,
            railBackground = colorScheme.surfaceVariant,
            gutterBackground = colorScheme.outline,
            expandTriangle = colorScheme.primary,
            storageBarFill = colorScheme.tertiary,
            activePaneBorder = colorScheme.primary,
            inactivePaneDim = colorScheme.onSurfaceVariant
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                view.isForceDarkAllowed = false
            }
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !isDark
                controller.isAppearanceLightNavigationBars = !isDark
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    window.isNavigationBarContrastEnforced = false
                    window.isStatusBarContrastEnforced = false
                }
            }
        }
    }

    CompositionLocalProvider(LocalXPlorerPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = XPlorerTypography,
            content = content
        )
    }
}
