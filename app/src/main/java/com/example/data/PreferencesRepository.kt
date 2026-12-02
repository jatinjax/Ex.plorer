package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.example.model.AppLanguageOption
import com.example.model.AppPreferences
import com.example.model.BookmarkEntry
import com.example.model.DEFAULT_HIDDEN_RAIL_BUTTONS
import com.example.model.DEFAULT_RAIL_BUTTON_ORDER
import com.example.model.DEFAULT_RAIL_LONG_PRESS
import com.example.model.DarkThemeOption
import com.example.model.GridModeOption
import com.example.model.LinkedSafFolder
import com.example.model.PaneLayoutMode
import com.example.model.PaneRootVisibility
import com.example.model.PaneSide
import com.example.model.PortraitToolbarButton
import com.example.model.RecycleBinMode
import com.example.model.RootAccessMode
import com.example.model.SortBy
import com.example.model.SortFoldersBy
import com.example.model.SortMediaBy
import com.example.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

private object DataStoreRegistry {
    private val stores = ConcurrentHashMap<String, DataStore<Preferences>>()

    fun get(context: Context): DataStore<Preferences> {
        val appContext = context.applicationContext ?: context
        val file = appContext.preferencesDataStoreFile("xplorer_prefs")
        val key = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
        return stores.computeIfAbsent(key) {
            PreferenceDataStoreFactory.create(
                produceFile = { file }
            )
        }
    }
}

class PreferencesRepository(private val context: Context) {

    private val dataStore: DataStore<Preferences>
        get() = DataStoreRegistry.get(context)

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SHOW_HIDDEN = booleanPreferencesKey("show_hidden")
        val SHOW_TREE_LINES = booleanPreferencesKey("show_tree_lines")
        val USE_RECYCLE_BIN = booleanPreferencesKey("use_recycle_bin")
        val PANE_LAYOUT_MODE = stringPreferencesKey("pane_layout_mode")
        val RESOLUTION_SCALE = floatPreferencesKey("resolution_scale")
        val SORT_BY = stringPreferencesKey("sort_by")
        val SORT_ASC = booleanPreferencesKey("sort_asc")
        val BOOKMARKS_JSON = stringPreferencesKey("bookmarks_json")
        val LINKED_FOLDERS_JSON = stringPreferencesKey("linked_folders_json")
        val VAULT_PIN_HASH = stringPreferencesKey("vault_pin_hash")
        val LEFT_ROOT_VIS_JSON = stringPreferencesKey("left_root_vis_json")
        val RIGHT_ROOT_VIS_JSON = stringPreferencesKey("right_root_vis_json")
        val HIDDEN_RAIL_BUTTONS = stringPreferencesKey("hidden_rail_buttons")
        val RAIL_BUTTON_ORDER = stringPreferencesKey("rail_button_order")
        val RAIL_LONG_PRESS_JSON = stringPreferencesKey("rail_long_press_json")
        val ROOT_ACCESS_MODE = stringPreferencesKey("root_access_mode")
        val SHOW_MEDIA_DETAILS = booleanPreferencesKey("show_media_details")
        val GRID_MODE = stringPreferencesKey("grid_mode")
        val OPEN_APK_AS_ZIP = booleanPreferencesKey("open_apk_as_zip")
        val SORT_MEDIA_BY = stringPreferencesKey("sort_media_by")
        val SORT_REVERSED = booleanPreferencesKey("sort_reversed")
        val SORT_AUDIO_BY_META = booleanPreferencesKey("sort_audio_by_meta")
        val SORT_FOLDERS_BY = stringPreferencesKey("sort_folders_by")
        val TEXT_ENCODING = stringPreferencesKey("text_encoding")
        val VIBRATE_ON_OPS = booleanPreferencesKey("vibrate_on_ops")
        val ITEM_HEIGHT_PERCENT = intPreferencesKey("item_height_percent")
        val FONT_SCALE_PERCENT = intPreferencesKey("font_scale_percent")
        val FULLSCREEN_MODE = booleanPreferencesKey("fullscreen_mode")
        val PROGRAM_PASSWORD_HASH = stringPreferencesKey("program_password_hash")
        val USE_FINGERPRINT_LOCK = booleanPreferencesKey("use_fingerprint_lock")
        val DARK_THEME_OPTION = stringPreferencesKey("dark_theme_option")
        val REMEMBER_LAST_PATH = booleanPreferencesKey("remember_last_path")
        val SAVED_LEFT_PATH = stringPreferencesKey("saved_left_path")
        val SAVED_RIGHT_PATH = stringPreferencesKey("saved_right_path")
        val SAVED_ACTIVE_PANE = stringPreferencesKey("saved_active_pane")
        val SAVED_LEFT_EXPANDED_IDS = stringPreferencesKey("saved_left_expanded_ids")
        val SAVED_RIGHT_EXPANDED_IDS = stringPreferencesKey("saved_right_expanded_ids")
        val SAVED_LEFT_FOCUSED_ID = stringPreferencesKey("saved_left_focused_id")
        val SAVED_RIGHT_FOCUSED_ID = stringPreferencesKey("saved_right_focused_id")
        val ASK_TO_EXIT = booleanPreferencesKey("ask_to_exit")
        val RECYCLE_BIN_MODE = stringPreferencesKey("recycle_bin_mode")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val CLIPBOARD_TOOLBAR = booleanPreferencesKey("clipboard_toolbar")
        val SHOW_FOLDER_DETAILS = booleanPreferencesKey("show_folder_details")
        val PORTRAIT_TOOLBAR_BUTTONS = stringPreferencesKey("portrait_toolbar_buttons")
    }

    val preferences: Flow<AppPreferences> = dataStore.data.map { prefs ->
        val theme = when (val raw = prefs[Keys.THEME_MODE]) {
            "DARK" -> ThemeMode.DARK_CLASSIC
            "LIGHT" -> ThemeMode.LIGHT_CLASSIC
            "SYSTEM" -> ThemeMode.SYSTEM_DYNAMIC
            null -> ThemeMode.XPLORE_SAGE
            else -> runCatching { ThemeMode.valueOf(raw) }.getOrDefault(ThemeMode.XPLORE_SAGE)
        }
        val sortBy = prefs[Keys.SORT_BY]?.let { runCatching { SortBy.valueOf(it) }.getOrNull() }
            ?: SortBy.NAME
        val layoutMode = prefs[Keys.PANE_LAYOUT_MODE]?.let { runCatching { PaneLayoutMode.valueOf(it) }.getOrNull() }
            ?: PaneLayoutMode.AUTO
        val useRecycleBool = prefs[Keys.USE_RECYCLE_BIN] ?: true
        val recycleBinMode = prefs[Keys.RECYCLE_BIN_MODE]
            ?.let { runCatching { RecycleBinMode.valueOf(it) }.getOrNull() }
            ?: if (useRecycleBool) RecycleBinMode.ENABLED else RecycleBinMode.DISABLED

        val hiddenSet = prefs[Keys.HIDDEN_RAIL_BUTTONS]?.let { raw ->
            if (raw.isBlank()) emptySet() else raw.split(',').filter { it.isNotBlank() }.toSet()
        } ?: DEFAULT_HIDDEN_RAIL_BUTTONS

        val savedOrder = prefs[Keys.RAIL_BUTTON_ORDER]
            ?.split(',')
            ?.filter { it.isNotBlank() }
            ?.takeIf { it.isNotEmpty() }
            ?.let { list ->
                val missing = DEFAULT_RAIL_BUTTON_ORDER.filterNot { it in list }
                list + missing
            }
            ?: DEFAULT_RAIL_BUTTON_ORDER

        val portraitButtons = prefs[Keys.PORTRAIT_TOOLBAR_BUTTONS]?.let { raw ->
            if (raw.isBlank()) emptySet()
            else raw.split(',').mapNotNull { runCatching { PortraitToolbarButton.valueOf(it) }.getOrNull() }.toSet()
        } ?: setOf(PortraitToolbarButton.SWITCH_PANE)

        AppPreferences(
            themeMode = theme,
            showHiddenFiles = prefs[Keys.SHOW_HIDDEN] ?: false,
            showTreeLines = prefs[Keys.SHOW_TREE_LINES] ?: true,
            useRecycleBin = recycleBinMode == RecycleBinMode.ENABLED,
            paneLayoutMode = layoutMode,
            resolutionScale = (prefs[Keys.RESOLUTION_SCALE] ?: 1.0f).coerceIn(0.70f, 1.40f),
            sortBy = sortBy,
            sortAscending = prefs[Keys.SORT_ASC] ?: true,
            bookmarks = parseBookmarks(prefs[Keys.BOOKMARKS_JSON]),
            linkedFolders = parseLinkedFolders(prefs[Keys.LINKED_FOLDERS_JSON]),
            vaultPinHash = prefs[Keys.VAULT_PIN_HASH],
            leftRootVisibility = parsePaneVisibility(prefs[Keys.LEFT_ROOT_VIS_JSON], PaneRootVisibility.defaultMainPane()),
            rightRootVisibility = parsePaneVisibility(prefs[Keys.RIGHT_ROOT_VIS_JSON], PaneRootVisibility.defaultOtherPane()),
            hiddenRailButtons = hiddenSet,
            railButtonOrder = savedOrder,
            railLongPressActions = parseStringMap(prefs[Keys.RAIL_LONG_PRESS_JSON], DEFAULT_RAIL_LONG_PRESS),
            rootAccessMode = prefs[Keys.ROOT_ACCESS_MODE]?.let { runCatching { RootAccessMode.valueOf(it) }.getOrNull() } ?: RootAccessMode.NORMAL,
            showMediaDetails = prefs[Keys.SHOW_MEDIA_DETAILS] ?: true,
            gridMode = prefs[Keys.GRID_MODE]?.let { runCatching { GridModeOption.valueOf(it) }.getOrNull() } ?: GridModeOption.DISABLED,
            openApkAsZip = prefs[Keys.OPEN_APK_AS_ZIP] ?: false,
            sortMediaBy = prefs[Keys.SORT_MEDIA_BY]?.let { runCatching { SortMediaBy.valueOf(it) }.getOrNull() } ?: SortMediaBy.DEFAULT,
            sortReversed = prefs[Keys.SORT_REVERSED] ?: false,
            sortAudioByMetadata = prefs[Keys.SORT_AUDIO_BY_META] ?: false,
            sortFoldersBy = prefs[Keys.SORT_FOLDERS_BY]?.let { runCatching { SortFoldersBy.valueOf(it) }.getOrNull() } ?: SortFoldersBy.NAME,
            textEncoding = prefs[Keys.TEXT_ENCODING] ?: "utf-8",
            vibrateOnOps = prefs[Keys.VIBRATE_ON_OPS] ?: true,
            itemHeightPercent = (prefs[Keys.ITEM_HEIGHT_PERCENT] ?: 100).coerceIn(80, 160),
            fontScalePercent = (prefs[Keys.FONT_SCALE_PERCENT] ?: 100).coerceIn(80, 150),
            fullscreenMode = prefs[Keys.FULLSCREEN_MODE] ?: false,
            programPasswordHash = prefs[Keys.PROGRAM_PASSWORD_HASH],
            useFingerprintLock = prefs[Keys.USE_FINGERPRINT_LOCK] ?: false,
            darkThemeOption = prefs[Keys.DARK_THEME_OPTION]?.let { runCatching { DarkThemeOption.valueOf(it) }.getOrNull() } ?: DarkThemeOption.AUTO,
            rememberLastPath = prefs[Keys.REMEMBER_LAST_PATH] ?: true,
            savedLeftPath = prefs[Keys.SAVED_LEFT_PATH] ?: "",
            savedRightPath = prefs[Keys.SAVED_RIGHT_PATH] ?: "",
            savedActivePane = prefs[Keys.SAVED_ACTIVE_PANE]?.let { runCatching { PaneSide.valueOf(it) }.getOrNull() } ?: PaneSide.LEFT,
            savedLeftExpandedIds = parseStringSet(prefs[Keys.SAVED_LEFT_EXPANDED_IDS]),
            savedRightExpandedIds = parseStringSet(prefs[Keys.SAVED_RIGHT_EXPANDED_IDS]),
            savedLeftFocusedId = prefs[Keys.SAVED_LEFT_FOCUSED_ID] ?: "",
            savedRightFocusedId = prefs[Keys.SAVED_RIGHT_FOCUSED_ID] ?: "",
            askToExit = prefs[Keys.ASK_TO_EXIT] ?: true,
            recycleBinMode = recycleBinMode,
            appLanguage = prefs[Keys.APP_LANGUAGE]?.let { runCatching { AppLanguageOption.valueOf(it) }.getOrNull() } ?: AppLanguageOption.DEFAULT,
            clipboardToolbar = prefs[Keys.CLIPBOARD_TOOLBAR] ?: false,
            showFolderDetails = prefs[Keys.SHOW_FOLDER_DETAILS] ?: true,
            portraitToolbarButtons = portraitButtons
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setShowHiddenFiles(show: Boolean) {
        dataStore.edit { it[Keys.SHOW_HIDDEN] = show }
    }

    suspend fun setShowTreeLines(show: Boolean) {
        dataStore.edit { it[Keys.SHOW_TREE_LINES] = show }
    }

    suspend fun setUseRecycleBin(use: Boolean) {
        dataStore.edit {
            it[Keys.USE_RECYCLE_BIN] = use
            it[Keys.RECYCLE_BIN_MODE] = if (use) RecycleBinMode.ENABLED.name else RecycleBinMode.DISABLED.name
        }
    }

    suspend fun setRecycleBinMode(mode: RecycleBinMode) {
        dataStore.edit {
            it[Keys.RECYCLE_BIN_MODE] = mode.name
            it[Keys.USE_RECYCLE_BIN] = (mode == RecycleBinMode.ENABLED)
        }
    }

    suspend fun setPaneLayoutMode(mode: PaneLayoutMode) {
        dataStore.edit { it[Keys.PANE_LAYOUT_MODE] = mode.name }
    }

    suspend fun setResolutionScale(scale: Float) {
        dataStore.edit { it[Keys.RESOLUTION_SCALE] = scale.coerceIn(0.70f, 1.40f) }
    }

    suspend fun setSort(sortBy: SortBy, ascending: Boolean) {
        dataStore.edit {
            it[Keys.SORT_BY] = sortBy.name
            it[Keys.SORT_ASC] = ascending
        }
    }

    suspend fun setVaultPinHash(hash: String?) {
        dataStore.edit {
            if (hash == null) it.remove(Keys.VAULT_PIN_HASH)
            else it[Keys.VAULT_PIN_HASH] = hash
        }
    }

    suspend fun setRootAccessMode(mode: RootAccessMode) {
        dataStore.edit { it[Keys.ROOT_ACCESS_MODE] = mode.name }
    }

    suspend fun setShowMediaDetails(show: Boolean) {
        dataStore.edit { it[Keys.SHOW_MEDIA_DETAILS] = show }
    }

    suspend fun setGridMode(mode: GridModeOption) {
        dataStore.edit { it[Keys.GRID_MODE] = mode.name }
    }

    suspend fun setOpenApkAsZip(open: Boolean) {
        dataStore.edit { it[Keys.OPEN_APK_AS_ZIP] = open }
    }

    suspend fun setSortMediaBy(sort: SortMediaBy) {
        dataStore.edit { it[Keys.SORT_MEDIA_BY] = sort.name }
    }

    suspend fun setSortReversed(reversed: Boolean) {
        dataStore.edit { it[Keys.SORT_REVERSED] = reversed }
    }

    suspend fun setSortAudioByMetadata(enabled: Boolean) {
        dataStore.edit { it[Keys.SORT_AUDIO_BY_META] = enabled }
    }

    suspend fun setSortFoldersBy(sort: SortFoldersBy) {
        dataStore.edit { it[Keys.SORT_FOLDERS_BY] = sort.name }
    }

    suspend fun setTextEncoding(encoding: String) {
        dataStore.edit { it[Keys.TEXT_ENCODING] = encoding }
    }

    suspend fun setVibrateOnOps(vibrate: Boolean) {
        dataStore.edit { it[Keys.VIBRATE_ON_OPS] = vibrate }
    }

    suspend fun setItemHeightPercent(percent: Int) {
        dataStore.edit { it[Keys.ITEM_HEIGHT_PERCENT] = percent.coerceIn(80, 160) }
    }

    suspend fun setFontScalePercent(percent: Int) {
        dataStore.edit { it[Keys.FONT_SCALE_PERCENT] = percent.coerceIn(80, 150) }
    }

    suspend fun setFullscreenMode(fullscreen: Boolean) {
        dataStore.edit { it[Keys.FULLSCREEN_MODE] = fullscreen }
    }

    suspend fun setProgramPasswordHash(hash: String?) {
        dataStore.edit {
            if (hash == null) it.remove(Keys.PROGRAM_PASSWORD_HASH)
            else it[Keys.PROGRAM_PASSWORD_HASH] = hash
        }
    }

    suspend fun setUseFingerprintLock(enabled: Boolean) {
        dataStore.edit { it[Keys.USE_FINGERPRINT_LOCK] = enabled }
    }

    suspend fun setDarkThemeOption(option: DarkThemeOption) {
        dataStore.edit { it[Keys.DARK_THEME_OPTION] = option.name }
    }

    suspend fun setRememberLastPath(remember: Boolean) {
        dataStore.edit { it[Keys.REMEMBER_LAST_PATH] = remember }
    }

    suspend fun setSavedPanePath(side: PaneSide, path: String) {
        dataStore.edit {
            if (side == PaneSide.LEFT) it[Keys.SAVED_LEFT_PATH] = path
            else it[Keys.SAVED_RIGHT_PATH] = path
        }
    }

    suspend fun setSavedActivePane(side: PaneSide) {
        dataStore.edit {
            it[Keys.SAVED_ACTIVE_PANE] = side.name
        }
    }

    suspend fun setSavedPaneState(
        side: PaneSide,
        path: String,
        expandedIds: Set<String>,
        focusedId: String
    ) {
        val serializedExpanded = serializeStringSet(expandedIds)
        dataStore.edit {
            if (side == PaneSide.LEFT) {
                it[Keys.SAVED_LEFT_PATH] = path
                it[Keys.SAVED_LEFT_EXPANDED_IDS] = serializedExpanded
                it[Keys.SAVED_LEFT_FOCUSED_ID] = focusedId
            } else {
                it[Keys.SAVED_RIGHT_PATH] = path
                it[Keys.SAVED_RIGHT_EXPANDED_IDS] = serializedExpanded
                it[Keys.SAVED_RIGHT_FOCUSED_ID] = focusedId
            }
        }
    }

    suspend fun setAskToExit(ask: Boolean) {
        dataStore.edit { it[Keys.ASK_TO_EXIT] = ask }
    }

    suspend fun setAppLanguage(language: AppLanguageOption) {
        dataStore.edit { it[Keys.APP_LANGUAGE] = language.name }
    }

    suspend fun setClipboardToolbar(enabled: Boolean) {
        dataStore.edit { it[Keys.CLIPBOARD_TOOLBAR] = enabled }
    }

    suspend fun setShowFolderDetails(show: Boolean) {
        dataStore.edit { it[Keys.SHOW_FOLDER_DETAILS] = show }
    }

    suspend fun setPortraitToolbarButtons(buttons: Set<PortraitToolbarButton>) {
        dataStore.edit {
            it[Keys.PORTRAIT_TOOLBAR_BUTTONS] = buttons.joinToString(",") { b -> b.name }
        }
    }

    suspend fun setRailButtonOrder(order: List<String>) {
        dataStore.edit {
            it[Keys.RAIL_BUTTON_ORDER] = order.joinToString(",")
        }
    }

    suspend fun setRailLongPressActions(actions: Map<String, String>) {
        dataStore.edit {
            it[Keys.RAIL_LONG_PRESS_JSON] = JSONObject(actions).toString()
        }
    }

    suspend fun resetRailButtonConfig() {
        dataStore.edit {
            it[Keys.HIDDEN_RAIL_BUTTONS] = DEFAULT_HIDDEN_RAIL_BUTTONS.joinToString(",")
            it[Keys.RAIL_BUTTON_ORDER] = DEFAULT_RAIL_BUTTON_ORDER.joinToString(",")
            it[Keys.RAIL_LONG_PRESS_JSON] = JSONObject(DEFAULT_RAIL_LONG_PRESS).toString()
        }
    }

    suspend fun addBookmark(entry: BookmarkEntry) {
        dataStore.edit { prefs ->
            val current = parseBookmarks(prefs[Keys.BOOKMARKS_JSON]).toMutableList()
            if (current.none { it.pathOrUri == entry.pathOrUri && it.documentId == entry.documentId }) {
                current.add(entry)
                prefs[Keys.BOOKMARKS_JSON] = serializeBookmarks(current)
            }
        }
    }

    suspend fun removeBookmark(id: String) {
        dataStore.edit { prefs ->
            val current = parseBookmarks(prefs[Keys.BOOKMARKS_JSON]).filterNot { it.id == id }
            prefs[Keys.BOOKMARKS_JSON] = serializeBookmarks(current)
        }
    }

    suspend fun addLinkedFolder(folder: LinkedSafFolder) {
        dataStore.edit { prefs ->
            val current = parseLinkedFolders(prefs[Keys.LINKED_FOLDERS_JSON]).toMutableList()
            if (current.none { it.treeUri == folder.treeUri }) {
                current.add(folder)
                prefs[Keys.LINKED_FOLDERS_JSON] = serializeLinkedFolders(current)
            }
        }
    }

    suspend fun removeLinkedFolder(treeUri: String) {
        dataStore.edit { prefs ->
            val current = parseLinkedFolders(prefs[Keys.LINKED_FOLDERS_JSON]).filterNot { it.treeUri == treeUri }
            prefs[Keys.LINKED_FOLDERS_JSON] = serializeLinkedFolders(current)
        }
    }

    private fun parseBookmarks(raw: String?): List<BookmarkEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        BookmarkEntry(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            pathOrUri = obj.getString("pathOrUri"),
                            isSaf = obj.optBoolean("isSaf", false),
                            treeUri = obj.optString("treeUri", ""),
                            documentId = obj.optString("documentId", "")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun serializeBookmarks(list: List<BookmarkEntry>): String {
        val arr = JSONArray()
        list.forEach { b ->
            arr.put(JSONObject().apply {
                put("id", b.id)
                put("name", b.name)
                put("pathOrUri", b.pathOrUri)
                put("isSaf", b.isSaf)
                put("treeUri", b.treeUri)
                put("documentId", b.documentId)
            })
        }
        return arr.toString()
    }

    private fun parseLinkedFolders(raw: String?): List<LinkedSafFolder> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        LinkedSafFolder(
                            treeUri = obj.getString("treeUri"),
                            displayName = obj.getString("displayName")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun serializeLinkedFolders(list: List<LinkedSafFolder>): String {
        val arr = JSONArray()
        list.forEach { f ->
            arr.put(JSONObject().apply {
                put("treeUri", f.treeUri)
                put("displayName", f.displayName)
            })
        }
        return arr.toString()
    }

    suspend fun updatePaneRootVisibility(side: PaneSide, transform: (PaneRootVisibility) -> PaneRootVisibility) {
        val key = if (side == PaneSide.LEFT) Keys.LEFT_ROOT_VIS_JSON else Keys.RIGHT_ROOT_VIS_JSON
        val defaultVis = if (side == PaneSide.LEFT) PaneRootVisibility.defaultMainPane() else PaneRootVisibility.defaultOtherPane()
        dataStore.edit { prefs ->
            val current = parsePaneVisibility(prefs[key], defaultVis)
            val updated = transform(current)
            prefs[key] = serializePaneVisibility(updated)
        }
    }

    suspend fun setHiddenRailButtons(hiddenIds: Set<String>) {
        dataStore.edit { prefs ->
            prefs[Keys.HIDDEN_RAIL_BUTTONS] = hiddenIds.joinToString(",")
        }
    }

    private fun parsePaneVisibility(raw: String?, fallback: PaneRootVisibility): PaneRootVisibility {
        if (raw.isNullOrBlank()) return fallback
        return runCatching {
            val o = JSONObject(raw)
            PaneRootVisibility(
                showRecentFiles = o.optBoolean("recent", fallback.showRecentFiles),
                showLan = o.optBoolean("lan", fallback.showLan),
                showFtp = o.optBoolean("ftp", fallback.showFtp),
                showWebStorage = o.optBoolean("web", fallback.showWebStorage),
                showAppManager = o.optBoolean("apps", fallback.showAppManager),
                showSsh = o.optBoolean("ssh", fallback.showSsh),
                showWifiFileSharing = o.optBoolean("wifi", fallback.showWifiFileSharing),
                showDlna = o.optBoolean("dlna", fallback.showDlna),
                showVault = o.optBoolean("vault", fallback.showVault),
                showFavorites = o.optBoolean("fav", fallback.showFavorites),
                showMedia = o.optBoolean("media", fallback.showMedia),
                showLocalSend = o.optBoolean("localsend", fallback.showLocalSend),
                showTrash = o.optBoolean("trash", fallback.showTrash),
                showLinkFolder = o.optBoolean("link", fallback.showLinkFolder)
            )
        }.getOrDefault(fallback)
    }

    private fun serializePaneVisibility(v: PaneRootVisibility): String {
        return JSONObject().apply {
            put("recent", v.showRecentFiles)
            put("lan", v.showLan)
            put("ftp", v.showFtp)
            put("web", v.showWebStorage)
            put("apps", v.showAppManager)
            put("ssh", v.showSsh)
            put("wifi", v.showWifiFileSharing)
            put("dlna", v.showDlna)
            put("vault", v.showVault)
            put("fav", v.showFavorites)
            put("media", v.showMedia)
            put("localsend", v.showLocalSend)
            put("trash", v.showTrash)
            put("link", v.showLinkFolder)
        }.toString()
    }

    private fun parseStringMap(raw: String?, fallback: Map<String, String>): Map<String, String> {
        if (raw.isNullOrBlank()) return fallback
        return runCatching {
            val obj = JSONObject(raw)
            val result = LinkedHashMap<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optString(k, "")
                if (v.isNotEmpty()) result[k] = v
            }
            result
        }.getOrDefault(fallback)
    }

    private fun parseStringSet(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        return runCatching {
            val arr = JSONArray(raw)
            val set = LinkedHashSet<String>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.optString(i, "")
                if (item.isNotBlank()) set.add(item)
            }
            set
        }.getOrDefault(emptySet())
    }

    private fun serializeStringSet(values: Set<String>): String {
        val arr = JSONArray()
        values.forEach { if (it.isNotBlank()) arr.put(it) }
        return arr.toString()
    }
}
