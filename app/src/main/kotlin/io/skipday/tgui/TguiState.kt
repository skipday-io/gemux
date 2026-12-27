package io.skipday.tgui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.os.PowerManager
import android.content.pm.PackageManager
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class TerminalLayoutMode(val key: String, val label: String) {
    INDIVIDUAL("individual", "Individual"),
    GRID_1_COL("grid_1", "Grid · 1 Column"),
    GRID_2_COL("grid_2", "Grid · 2 Columns");

    companion object {
        fun fromKey(k: String?): TerminalLayoutMode =
            entries.firstOrNull { it.key == k } ?: INDIVIDUAL
    }
}

enum class ShellTab(val label: String) {
    APPS("Apps"),
    TERMINAL("Terminal"),
    FILES("Files"),
    WINDOWS("Windows"),
    SYSTEM("System"),
}

class AutoLockEntry(
    val id: Long,
    val paths: List<String>,
    val label: String,
    private val passwordChars: CharArray,
    val createdAt: Long = System.currentTimeMillis(),
) {
    fun passwordString(): String = String(passwordChars)
    fun zeroOut() {
        passwordChars.fill('\u0000')
    }
}

class TguiState(
    private val context: Context,
    val rpc: TermuxRpcClient,
    private val scope: CoroutineScope,
) {
    private val prefs = context.getSharedPreferences("tgui_shell", Context.MODE_PRIVATE)

    var themeMode by mutableStateOf(ThemeMode.fromKey(prefs.getString("theme", "system")))
        private set

    var shellOpen by mutableStateOf(true)
    var x11Fullscreen by mutableStateOf(false)
    var x11ScalePercent by mutableIntStateOf(prefs.getInt("x11_scale_pct", 200).coerceIn(100, 300))
        private set
    var x11MobileMode by mutableStateOf(prefs.getBoolean("x11_mobile_mode", true))
        private set
    var x11TouchMode by mutableStateOf(prefs.getString("x11_touch_mode", "1") ?: "1")
        private set

    fun toggleX11TouchMode() {
        val next = if (x11TouchMode == "1") "3" else "1"
        x11TouchMode = next
        prefs.edit().putString("x11_touch_mode", next).apply()
        showToast(if (next == "1") "Trackpad mode (RealVNC-style)" else "Direct touch mode")
    }
    var activeTab by mutableStateOf(ShellTab.APPS)
    var connected by mutableStateOf(false)
    var startingSession by mutableStateOf(false)
    var bridgeStale by mutableStateOf(false)
        private set
    private var autoRestartAttempted = false
    var toastMessage by mutableStateOf<String?>(null)

    var status by mutableStateOf(TermuxStatus())
    var apps by mutableStateOf<List<DesktopApp>>(emptyList())
    var appQuery by mutableStateOf("")
    var selectedCategory by mutableStateOf("All")

    // Termux Package Manager (Market) state
    var appsSection by mutableStateOf(AppsSection.INSTALLED)
    var marketFilter by mutableStateOf(MarketFilter.FEATURED)
    var marketQuery by mutableStateOf("")
    var marketPackages by mutableStateOf<List<MarketPackage>>(emptyList())
        private set
    var marketLoading by mutableStateOf(false)
        private set
    var marketError by mutableStateOf<String?>(null)
        private set
    var x11RepoEnabled by mutableStateOf(true)
        private set
    var marketInstalledCount by mutableIntStateOf(0)
        private set
    var marketUpgradableCount by mutableIntStateOf(0)
        private set
    var activePkgJob by mutableStateOf<PackageJobState?>(null)
        private set
    var pkgJobLogLines by mutableStateOf<List<String>>(emptyList())
        private set
    var pkgJobSheetExpanded by mutableStateOf(false)
    var windows by mutableStateOf<List<XWindowInfo>>(emptyList())
    var tmuxSessions by mutableStateOf<List<TmuxSession>>(emptyList())
    val iconCache = mutableStateMapOf<String, Bitmap?>()

    // Native Termux File Manager state
    var currentDir by mutableStateOf("/data/data/com.termux/files/home")
    var parentDir by mutableStateOf("")
    var files by mutableStateOf<List<FileEntry>>(emptyList())
    var filesLoading by mutableStateOf(false)
    var filesError by mutableStateOf<String?>(null)
    var showHidden by mutableStateOf(prefs.getBoolean("fm_show_hidden", false))
    var fmGridMode by mutableStateOf(prefs.getBoolean("fm_grid_mode", false))
        private set
    var fmSortField by mutableStateOf(prefs.getString("fm_sort_field", "NAME") ?: "NAME")
        private set
    var fmSortAsc by mutableStateOf(prefs.getBoolean("fm_sort_asc", true))
        private set
    var fmZoomLevel by mutableIntStateOf(prefs.getInt("fm_zoom_level", 1).coerceIn(0, 3))
        private set
    var fileQuery by mutableStateOf("")
    val dirScrollPositions = mutableMapOf<String, Pair<Int, Int>>()

    fun updateFmGridMode(grid: Boolean) {
        fmGridMode = grid
        prefs.edit().putBoolean("fm_grid_mode", grid).apply()
    }

    fun updateFmSort(field: String, asc: Boolean) {
        fmSortField = field
        fmSortAsc = asc
        prefs.edit().putString("fm_sort_field", field).putBoolean("fm_sort_asc", asc).apply()
    }

    fun updateFmZoomLevel(level: Int) {
        val clamped = level.coerceIn(0, 3)
        if (fmZoomLevel == clamped) return
        fmZoomLevel = clamped
        prefs.edit().putInt("fm_zoom_level", clamped).apply()
    }

    var openTextFile by mutableStateOf<TextFileContent?>(null)
    var openImageName by mutableStateOf<String?>(null)
    var openImageBitmap by mutableStateOf<Bitmap?>(null)
    var previewEntry by mutableStateOf<FileEntry?>(null)
    var previewSiblings by mutableStateOf<List<FileEntry>>(emptyList())
    var videoMuted by mutableStateOf(prefs.getBoolean("video_muted", false))
        private set
    var zcryptBusy by mutableStateOf(false)
    var autoLockQueue by mutableStateOf<List<AutoLockEntry>>(emptyList())
        private set
    var autoLockBusy by mutableStateOf(false)
        private set
    var needsDirRefreshOnResume by mutableStateOf(false)
        private set
    var termuxInstalled by mutableStateOf(true)
        private set
    var runCommandGranted by mutableStateOf(true)
        private set
    var setupOnboardingCompleted by mutableStateOf(prefs.getBoolean("setup_onboarding_completed", false))
        private set
    var activePeekPath by mutableStateOf<String?>(null)
        private set
    private var nextAutoLockId = 1L

    val mandatorySetupReady: Boolean
        get() = termuxInstalled && runCommandGranted && connected

    val allSetupReady: Boolean
        get() = mandatorySetupReady && status.termuxDrawOverApps

    val shouldShowInitialSetup: Boolean
        get() = !mandatorySetupReady || (!setupOnboardingCompleted && !allSetupReady)

    fun completeSetupOnboarding() {
        if (!setupOnboardingCompleted) {
            setupOnboardingCompleted = true
            prefs.edit().putBoolean("setup_onboarding_completed", true).apply()
        }
    }

    fun refreshSetupStatus() {
        termuxInstalled = try {
            context.packageManager.getPackageInfo("com.termux", 0)
            true
        } catch (_: Throwable) {
            false
        }
        runCommandGranted = context.checkSelfPermission("com.termux.permission.RUN_COMMAND") ==
            PackageManager.PERMISSION_GRANTED
        if (allSetupReady) {
            completeSetupOnboarding()
        }
    }

    init {
        refreshSetupStatus()
    }

    val dirEntries: List<FileEntry> get() = files
    val loadingDir: Boolean get() = filesLoading

    // Built-in Terminal Emulator state
    var privacyScreenEnabled by mutableStateOf(prefs.getBoolean("privacy_screen", false))
        private set

    fun setPrivacyScreen(enabled: Boolean) {
        privacyScreenEnabled = enabled
        prefs.edit().putBoolean("privacy_screen", enabled).apply()
    }

    var wakeLockHeld by mutableStateOf(false)
        private set
    private var wakeLock: PowerManager.WakeLock? = null

    fun toggleWakeLock() {
        if (wakeLockHeld) {
            releaseWakeLock()
            showToast("Wakelock released")
        } else {
            runCatching {
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                val wl = wakeLock ?: pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gemux:terminal")
                if (wl != null) {
                    wl.setReferenceCounted(false)
                    if (!wl.isHeld) wl.acquire()
                    wakeLock = wl
                    wakeLockHeld = true
                    showToast("Wakelock acquired")
                }
            }.onFailure {
                showToast("Wakelock failed: ${it.message ?: "error"}")
            }
        }
    }

    fun releaseWakeLock() {
        runCatching {
            wakeLock?.let { if (it.isHeld) it.release() }
        }
        wakeLockHeld = false
    }

    val terminalSessions = mutableStateListOf<TguiTerminalSession>()
    var activeTerminalId by mutableStateOf<String?>(null)
    var terminalLayoutMode by mutableStateOf(TerminalLayoutMode.fromKey(prefs.getString("term_layout_mode", "individual")))
        private set
    var terminalRenderTick by mutableIntStateOf(0)
    var terminalFontSp by mutableFloatStateOf(prefs.getFloat("term_font_sp", 13f))
    var openingTerminal by mutableStateOf(false)
    var showTerminalExtraKeys by mutableStateOf(prefs.getBoolean("term_extra_keys", true))
    var extraKeysCtrlState by mutableStateOf(ExtraModifierState.OFF)
    var extraKeysAltState by mutableStateOf(ExtraModifierState.OFF)

    fun consumeOneShotExtraModifiers() {
        val nextCtrl = extraKeysCtrlState.afterKeyConsumed()
        val nextAlt = extraKeysAltState.afterKeyConsumed()
        if (nextCtrl != extraKeysCtrlState) extraKeysCtrlState = nextCtrl
        if (nextAlt != extraKeysAltState) extraKeysAltState = nextAlt
    }

    fun copyToSystemClipboard(text: String, toast: String? = null) {
        if (text.isEmpty()) return
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("gemux", text))
            if (!toast.isNullOrEmpty()) showToast(toast)
        }
    }

    fun triggerTerminalBell() {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() == true) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(18L, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(18L)
                }
            }
        }
    }

    fun setTerminalFont(sp: Float) {
        val clamped = sp.coerceIn(9f, 24f)
        terminalFontSp = clamped
        prefs.edit().putFloat("term_font_sp", clamped).apply()
    }

    fun toggleTerminalExtraKeys() {
        showTerminalExtraKeys = !showTerminalExtraKeys
        prefs.edit().putBoolean("term_extra_keys", showTerminalExtraKeys).apply()
    }

    fun setTheme(mode: ThemeMode) {
        themeMode = mode
        prefs.edit().putString("theme", mode.key).apply()
    }

    fun syncX11Theme(dark: Boolean) {
        if (!connected) return
        scope.launch {
            rpc.setX11Theme(dark)
        }
    }

    fun setX11Scale(percent: Int) {
        val clamped = percent.coerceIn(100, 300)
        if (x11ScalePercent == clamped) return
        x11ScalePercent = clamped
        prefs.edit().putInt("x11_scale_pct", clamped).apply()
    }

    fun updateX11MobileMode(enabled: Boolean) {
        x11MobileMode = enabled
        prefs.edit().putBoolean("x11_mobile_mode", enabled).apply()
        syncX11MobileMode()
    }

    fun syncX11MobileMode() {
        if (!connected) return
        scope.launch {
            rpc.setMobileMode(x11MobileMode)
        }
    }

    fun toggleVideoMuted() {
        videoMuted = !videoMuted
        prefs.edit().putBoolean("video_muted", videoMuted).apply()
    }

    fun openPreview(entry: FileEntry, siblings: List<FileEntry>) {
        val fileSiblings = siblings.filter { !it.isDir }
        previewSiblings = if (fileSiblings.any { it.path == entry.path }) fileSiblings else listOf(entry)
        previewEntry = entry
    }

    fun closePreview() {
        previewEntry = null
        previewSiblings = emptyList()
    }

    fun previewIndex(): Int {
        val cur = previewEntry ?: return -1
        return previewSiblings.indexOfFirst { it.path == cur.path }
    }

    fun navigatePreview(delta: Int): Boolean {
        val idx = previewIndex()
        if (idx < 0 || previewSiblings.size <= 1) return false
        val nextIdx = idx + delta
        if (nextIdx !in previewSiblings.indices) return false
        previewEntry = previewSiblings[nextIdx]
        return true
    }

    fun canNavigateUp(): Boolean {
        return parentDir.isNotEmpty() &&
            parentDir != currentDir &&
            currentDir != status.home &&
            currentDir != "/"
    }

    fun navigateUp(): Boolean {
        if (!canNavigateUp()) return false
        loadDirectory(parentDir)
        return true
    }

    fun showToast(msg: String) {
        toastMessage = msg
        scope.launch {
            delay(2400)
            if (toastMessage == msg) toastMessage = null
        }
    }

    fun onConnectionChanged(isConnected: Boolean) {
        connected = isConnected
        if (isConnected) {
            startingSession = false
            refreshAll()
        } else {
            windows = emptyList()
            x11Fullscreen = false
        }
    }

    fun startTermuxSession() {
        startingSession = true
        val res = TermuxSessionStarter.startViaRunCommand(context)
        res.onSuccess {
            showToast("Starting Termux X11...")
            scope.launch {
                delay(6000)
                if (!connected) startingSession = false
            }
        }.onFailure { err ->
            startingSession = false
            showToast("Cannot invoke Termux: ${err.message ?: "check allow-external-apps"}")
        }
    }

    private fun isBridgeStale(bridgeApkPath: String): Boolean {
        val currentApk = context.applicationInfo.sourceDir.orEmpty()
        if (currentApk.isEmpty()) return false
        val currentCanon = runCatching { java.io.File(currentApk).canonicalPath }.getOrDefault(currentApk)
        val runningPaths = bridgeApkPath.split(':').filter { it.isNotBlank() }
        if (runningPaths.isEmpty()) return true
        return runningPaths.none { path ->
            path == currentApk ||
                runCatching { java.io.File(path).canonicalPath }.getOrDefault(path) == currentCanon
        }
    }

    fun refreshAll() {
        scope.launch {
            var restartingStaleBridge = false
            rpc.getStatus().onSuccess { st ->
                status = st
                if (currentDir.isEmpty()) currentDir = st.home
                if (allSetupReady) completeSetupOnboarding()
                val stale = isBridgeStale(st.bridgeApkPath)
                bridgeStale = stale
                if (stale && !autoRestartAttempted) {
                    autoRestartAttempted = true
                    val res = TermuxSessionStarter.startViaRunCommand(context)
                    res.onSuccess {
                        restartingStaleBridge = true
                        startingSession = true
                        showToast("App updated — reloading Termux bridge...")
                        scope.launch {
                            delay(6000)
                            if (!connected) startingSession = false
                        }
                    }.onFailure {
                        showToast("App updated — tap Restart in System → X11 Session")
                    }
                }
            }
            if (restartingStaleBridge) return@launch
            rpc.listApps().onSuccess { list ->
                apps = list
                loadAppIcons(list)
            }
            refreshWindows()
            loadDirectory(currentDir, forceRefresh = true)
        }
    }

    fun refreshWindows() {
        scope.launch {
            rpc.listWindows().onSuccess { windows = it }
            rpc.listTmux().onSuccess { tmuxSessions = it }
        }
    }

    private fun loadAppIcons(list: List<DesktopApp>) {
        list.forEach { app ->
            if (app.iconPath.isNotEmpty() && !iconCache.containsKey(app.iconPath)) {
                iconCache[app.iconPath] = null
                scope.launch {
                    val bytes = rpc.readBytes(app.iconPath, 256 * 1024)
                    if (bytes != null) {
                        val bmp = withContext(Dispatchers.Default) {
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        }
                        iconCache[app.iconPath] = bmp
                    }
                }
            }
        }
    }

    fun launchApp(app: DesktopApp) {
        scope.launch {
            rpc.launchApp(app.id)
                .onSuccess { name ->
                    showToast("Launched $name")
                    activeTab = ShellTab.WINDOWS
                    x11Fullscreen = false
                    delay(700)
                    refreshWindows()
                    delay(1200)
                    refreshWindows()
                    delay(1500)
                    refreshWindows()
                }
                .onFailure { showToast(it.message ?: "Launch failed") }
        }
    }

    fun focusWindow(win: XWindowInfo) {
        windows = windows.map { it.copy(isActive = it.id == win.id) }
        scope.launch {
            rpc.focusWindow(win.id)
                .onSuccess {
                    activeTab = ShellTab.WINDOWS
                    delay(150)
                    refreshWindows()
                }
                .onFailure { showToast(it.message ?: "Focus failed") }
        }
    }

    fun closeWindow(win: XWindowInfo) {
        scope.launch {
            rpc.closeWindow(win.id)
                .onSuccess {
                    showToast("Closed ${win.title}")
                    delay(350)
                    refreshWindows()
                }
                .onFailure { showToast(it.message ?: "Close failed") }
        }
    }

    fun openTmuxInTerminal(session: TmuxSession) {
        scope.launch {
            rpc.openInTerminal(status.home, session.name)
                .onSuccess {
                    showToast("Attaching tmux: ${session.name}")
                    activeTab = ShellTab.WINDOWS
                    x11Fullscreen = false
                    delay(1000)
                    refreshWindows()
                }
                .onFailure { showToast(it.message ?: "Failed to open terminal") }
        }
    }

    // --- File Manager actions ---

    private var loadDirGen = 0
    private var inFlightDirPath: String? = null

    fun invalidateDirCache(path: String = currentDir) {
        scope.launch(Dispatchers.IO) {
            MediaCacheDb.getInstance(context).invalidateDir(path)
        }
    }

    fun getCacheSizeBytes(): Long = MediaCacheDb.getInstance(context).cacheSizeBytes(context)

    fun clearFileCache(onDone: (Long) -> Unit = {}) {
        scope.launch {
            val freed = withContext(Dispatchers.IO) {
                MediaCacheDb.getInstance(context).clearAll(context)
            }
            showToast("Cleared ${formatCacheBytes(freed)} cache")
            onDone(freed)
        }
    }

    private fun formatCacheBytes(bytes: Long): String = formatStorageBytes(bytes)

    // --- Storage Management (Termux + GEMUX) ---

    var storageScan by mutableStateOf<StorageScanResult?>(null)
    var storageScanning by mutableStateOf(false)
    var storageCleaning by mutableStateOf(false)
    var storageError by mutableStateOf<String?>(null)
    var showStorageSheet by mutableStateOf(false)

    private fun dirSizeBytes(dir: java.io.File): Long {
        if (!dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        val kids = dir.listFiles() ?: return 0L
        var total = 0L
        for (k in kids) total += dirSizeBytes(k)
        return total
    }

    private fun buildGemuxStorageItems(): List<StorageItem> {
        val out = mutableListOf<StorageItem>()
        val fileCacheBytes = MediaCacheDb.getInstance(context).cacheSizeBytes(context)
        if (fileCacheBytes > 0L) {
            out.add(
                StorageItem(
                    id = "gemux_file_cache",
                    name = "GEMUX File & Media Cache",
                    category = "GEMUX",
                    path = "app cacheDir / thumbs + db",
                    description = "SQLite directory index & thumbnails (zcrypt never cached)",
                    bytes = fileCacheBytes,
                    isAppCache = true,
                )
            )
        }
        val iconDir = java.io.File(context.cacheDir, "market_icons")
        val iconBytes = dirSizeBytes(iconDir)
        if (iconBytes > 0L) {
            out.add(
                StorageItem(
                    id = "gemux_icon_cache",
                    name = "GEMUX Market Icon Cache",
                    category = "GEMUX",
                    path = "app cacheDir / market_icons",
                    description = "Cached package icons downloaded for Market",
                    bytes = iconBytes,
                    isAppCache = true,
                )
            )
        }
        return out
    }

    fun scanStorage() {
        if (storageScanning) return
        storageScanning = true
        storageError = null
        scope.launch {
            try {
                val appItems = withContext(Dispatchers.IO) { buildGemuxStorageItems() }
                if (connected) {
                    rpc.scanStorage()
                        .onSuccess { termux ->
                            val merged = (termux.items + appItems).sortedByDescending { it.bytes }
                            storageScan = termux.copy(items = merged)
                        }
                        .onFailure { err ->
                            storageError = err.message ?: "Failed to scan Termux storage"
                            storageScan = StorageScanResult(
                                homeBytes = 0L,
                                prefixBytes = 0L,
                                deviceTotalBytes = context.cacheDir.totalSpace,
                                deviceFreeBytes = context.cacheDir.usableSpace,
                                items = appItems.sortedByDescending { it.bytes },
                            )
                        }
                } else {
                    storageScan = StorageScanResult(
                        homeBytes = 0L,
                        prefixBytes = 0L,
                        deviceTotalBytes = context.cacheDir.totalSpace,
                        deviceFreeBytes = context.cacheDir.usableSpace,
                        items = appItems.sortedByDescending { it.bytes },
                    )
                }
            } finally {
                storageScanning = false
            }
        }
    }

    fun cleanStorage(selectedIds: Set<String>, onDone: (Long) -> Unit = {}) {
        if (selectedIds.isEmpty() || storageCleaning) return
        storageCleaning = true
        storageError = null
        scope.launch {
            var totalFreed = 0L
            val errors = mutableListOf<String>()
            try {
                val localIds = selectedIds.filter { it.startsWith("gemux_") }
                val termuxIds = selectedIds.filter { !it.startsWith("gemux_") }

                if (localIds.isNotEmpty()) {
                    totalFreed += withContext(Dispatchers.IO) {
                        var freed = 0L
                        if ("gemux_file_cache" in localIds) {
                            freed += MediaCacheDb.getInstance(context).clearAll(context)
                        }
                        if ("gemux_icon_cache" in localIds) {
                            val iconDir = java.io.File(context.cacheDir, "market_icons")
                            val before = dirSizeBytes(iconDir)
                            iconDir.listFiles()?.forEach { it.deleteRecursively() }
                            val after = dirSizeBytes(iconDir)
                            freed += (before - after).coerceAtLeast(0L)
                        }
                        freed
                    }
                }

                if (termuxIds.isNotEmpty() && connected) {
                    rpc.cleanStorage(termuxIds)
                        .onSuccess { res ->
                            totalFreed += res.freedBytes
                            errors.addAll(res.errors)
                        }
                        .onFailure { err ->
                            errors.add(err.message ?: "Termux clean failed")
                        }
                }

                if (errors.isNotEmpty()) {
                    storageError = errors.joinToString("; ")
                }
                showToast("Freed ${formatStorageBytes(totalFreed)}")
                onDone(totalFreed)
            } finally {
                storageCleaning = false
                scanStorage()
            }
        }
    }

    fun loadDirectory(path: String = currentDir, forceRefresh: Boolean = false) {
        if (!forceRefresh && inFlightDirPath == path) return
        val gen = ++loadDirGen
        inFlightDirPath = path
        val hidden = showHidden
        val switchingDir = path != currentDir
        scope.launch {
            try {
                filesError = null
                val db = MediaCacheDb.getInstance(context)
                val cached = if (!forceRefresh) {
                    withContext(Dispatchers.IO) { db.getDir(path, hidden) }
                } else null

                if (gen != loadDirGen) return@launch

                if (cached != null) {
                    // Instant stale-while-revalidate: render cached folder in <5ms with zero spinner
                    currentDir = cached.path
                    parentDir = cached.parent
                    if (files != cached.entries) {
                        files = cached.entries
                    }
                    if (switchingDir) fileQuery = ""
                    filesLoading = false
                } else if (switchingDir || files.isEmpty()) {
                    filesLoading = true
                }

                val cachedMtime = cached?.dirMtime ?: -1L
                rpc.listDir(path, hidden, cachedMtime)
                    .onSuccess { listing ->
                        if (gen != loadDirGen) return@onSuccess
                        if (!listing.unchanged) {
                            currentDir = listing.path
                            parentDir = listing.parent
                            if (files != listing.entries) {
                                files = listing.entries
                            }
                            if (switchingDir) fileQuery = ""
                            withContext(Dispatchers.IO) {
                                db.putDir(listing.path, hidden, listing.parent, listing.dirMtime, listing.entries)
                                if (path != listing.path) {
                                    db.putDir(path, hidden, listing.parent, listing.dirMtime, listing.entries)
                                }
                            }
                        }
                    }
                    .onFailure { err ->
                        if (gen == loadDirGen && cached == null) {
                            filesError = err.message ?: "Failed to list directory"
                        }
                    }
            } finally {
                if (gen == loadDirGen) {
                    filesLoading = false
                    inFlightDirPath = null
                }
            }
        }
    }

    fun toggleShowHidden() {
        showHidden = !showHidden
        prefs.edit().putBoolean("fm_show_hidden", showHidden).apply()
        loadDirectory(currentDir, forceRefresh = true)
    }

    fun openFile(entry: FileEntry) {
        if (entry.isDir) {
            loadDirectory(entry.path)
            return
        }
        openPreview(entry, files)
    }

    fun saveTextFile(path: String, newContent: String) {
        scope.launch {
            rpc.writeText(path, newContent)
                .onSuccess {
                    showToast("Saved")
                    openTextFile = openTextFile?.copy(content = newContent)
                    loadDirectory(currentDir, forceRefresh = true)
                }
                .onFailure { showToast(it.message ?: "Save failed") }
        }
    }

    fun createFolder(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val target = if (currentDir.endsWith("/")) "$currentDir$clean" else "$currentDir/$clean"
        scope.launch {
            rpc.mkdir(target)
                .onSuccess {
                    showToast("Created $clean")
                    loadDirectory(currentDir, forceRefresh = true)
                }
                .onFailure { showToast(it.message ?: "Create folder failed") }
        }
    }

    fun createEmptyFile(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val target = if (currentDir.endsWith("/")) "$currentDir$clean" else "$currentDir/$clean"
        scope.launch {
            rpc.writeText(target, "")
                .onSuccess {
                    showToast("Created $clean")
                    loadDirectory(currentDir, forceRefresh = true)
                }
                .onFailure { showToast(it.message ?: "Create file failed") }
        }
    }

    fun renameEntry(entry: FileEntry, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty() || clean == entry.name) return
        val dir = entry.path.substringBeforeLast('/', "")
        val target = if (dir.isEmpty()) "/$clean" else "$dir/$clean"
        scope.launch {
            rpc.rename(entry.path, target)
                .onSuccess {
                    showToast("Renamed to $clean")
                    loadDirectory(currentDir, forceRefresh = true)
                }
                .onFailure { showToast(it.message ?: "Rename failed") }
        }
    }

    fun deleteEntry(entry: FileEntry) {
        scope.launch {
            rpc.delete(entry.path)
                .onSuccess {
                    showToast("Deleted ${entry.name}")
                    loadDirectory(currentDir, forceRefresh = true)
                }
                .onFailure { showToast(it.message ?: "Delete failed") }
        }
    }

    fun zcryptEncrypt(paths: List<String>, password: String, onDone: ((ZcryptResult?) -> Unit)? = null) {
        if (paths.isEmpty() || password.isEmpty() || zcryptBusy) return
        zcryptBusy = true
        scope.launch {
            rpc.zcryptEncrypt(paths, password)
                .onSuccess { res ->
                    val summary = buildString {
                        append("Encrypted ${res.processed}")
                        if (res.skipped > 0) append(", skipped ${res.skipped}")
                        if (res.failed > 0) append(", failed ${res.failed}")
                    }
                    showToast(summary)
                    loadDirectory(currentDir, forceRefresh = true)
                    onDone?.invoke(res)
                }
                .onFailure { err ->
                    showToast(err.message ?: "zcrypt encrypt failed")
                    onDone?.invoke(null)
                }
            zcryptBusy = false
        }
    }

    fun zcryptDecrypt(
        paths: List<String>,
        password: String,
        autoReencryptOnExit: Boolean = true,
        onDone: ((ZcryptResult?) -> Unit)? = null,
    ) {
        if (paths.isEmpty() || password.isEmpty() || zcryptBusy) return
        zcryptBusy = true
        scope.launch {
            rpc.zcryptDecrypt(paths, password)
                .onSuccess { res ->
                    if (autoReencryptOnExit && res.processed > 0) {
                        val targets = if (res.outputPaths.isNotEmpty()) res.outputPaths else paths
                        val label = when {
                            targets.size == 1 -> targets.first().substringAfterLast('/')
                            paths.size == 1 -> "${paths.first().substringAfterLast('/')} (${targets.size})"
                            else -> "${targets.size} decrypted items"
                        }
                        val entry = AutoLockEntry(
                            id = nextAutoLockId++,
                            paths = targets,
                            label = label,
                            passwordChars = password.toCharArray(),
                        )
                        autoLockQueue = autoLockQueue + entry
                    }
                    val summary = when {
                        res.processed > 0 -> buildString {
                            append("Decrypted ${res.processed}")
                            if (autoReencryptOnExit) append(" · auto-lock armed")
                            if (res.skipped > 0) append(", skipped ${res.skipped}")
                            if (res.failed > 0) append(", failed ${res.failed}")
                        }
                        res.failed > 0 -> res.errors.firstOrNull() ?: "Wrong password or corrupt file"
                        else -> "No zcrypt files found"
                    }
                    showToast(summary)
                    loadDirectory(currentDir, forceRefresh = true)
                    onDone?.invoke(res)
                }
                .onFailure { err ->
                    showToast(err.message ?: "zcrypt decrypt failed")
                    onDone?.invoke(null)
                }
            zcryptBusy = false
        }
    }

    fun dismissAutoLockEntry(id: Long) {
        val target = autoLockQueue.firstOrNull { it.id == id } ?: return
        target.zeroOut()
        autoLockQueue = autoLockQueue.filterNot { it.id == id }
    }

    private fun purgeDecryptedUiAndCaches(lockedPaths: List<String>) {
        // Immediately close any open image/file preview so decrypted bitmaps never linger on screen
        closePreview()
        openImageBitmap = null
        openImageName = null
        openTextFile = null
        files = emptyList()
        needsDirRefreshOnResume = true

        // Evict RAM + disk thumbnails and SQLite directory cache for locked paths
        ThumbCache.clearAll(context)
        val dirsToInvalidate = buildSet {
            if (currentDir.isNotEmpty()) add(currentDir)
            lockedPaths.forEach { p ->
                add(p)
                val parent = p.substringBeforeLast('/', "")
                if (parent.isNotEmpty()) add(parent)
            }
        }
        GlobalScope.launch(Dispatchers.IO) {
            val db = MediaCacheDb.getInstance(context)
            dirsToInvalidate.forEach { dir ->
                runCatching { db.invalidateDir(dir) }
            }
        }
    }

    fun onAppResumed() {
        refreshSetupStatus()
        if (connected) {
            scope.launch {
                rpc.getStatus().onSuccess { st ->
                    status = st
                    if (allSetupReady) completeSetupOnboarding()
                }
            }
        }
        if (needsDirRefreshOnResume && connected && !autoLockBusy) {
            needsDirRefreshOnResume = false
            loadDirectory(currentDir, forceRefresh = true)
        }
    }

    fun lockAutoLockEntry(id: Long) {
        val target = autoLockQueue.firstOrNull { it.id == id } ?: return
        if (autoLockBusy) return
        autoLockBusy = true
        autoLockQueue = autoLockQueue.filterNot { it.id == id }
        purgeDecryptedUiAndCaches(target.paths)
        scope.launch {
            try {
                val pw = target.passwordString()
                rpc.zcryptEncrypt(target.paths, pw)
                    .onSuccess { res ->
                        showToast("Re-encrypted ${res.processed} item(s)")
                    }
                    .onFailure { err ->
                        showToast(err.message ?: "Re-encrypt failed")
                    }
            } finally {
                target.zeroOut()
                autoLockBusy = false
                if (connected) {
                    needsDirRefreshOnResume = false
                    loadDirectory(currentDir, forceRefresh = true)
                }
            }
        }
    }

    @OptIn(DelicateCoroutinesApi::class)
    fun executeAutoLockQueue(fromBackground: Boolean = false) {
        val snapshot = autoLockQueue
        if (snapshot.isEmpty() || autoLockBusy) return
        autoLockBusy = true
        autoLockQueue = emptyList()
        val allPaths = snapshot.flatMap { it.paths }
        purgeDecryptedUiAndCaches(allPaths)
        GlobalScope.launch(Dispatchers.IO) {
            var totalEncrypted = 0
            try {
                for (entry in snapshot) {
                    try {
                        val pw = entry.passwordString()
                        val res = rpc.zcryptEncrypt(entry.paths, pw).getOrNull()
                        if (res != null) totalEncrypted += res.processed
                    } finally {
                        entry.zeroOut()
                    }
                }
            } finally {
                // Re-clear caches after encryption completes in case any in-flight thumbnail finished mid-lock
                ThumbCache.clearAll(context)
                val db = MediaCacheDb.getInstance(context)
                if (currentDir.isNotEmpty()) runCatching { db.invalidateDir(currentDir) }
                allPaths.forEach { p ->
                    runCatching { db.invalidateDir(p) }
                    val parent = p.substringBeforeLast('/', "")
                    if (parent.isNotEmpty()) runCatching { db.invalidateDir(parent) }
                }
                withContext(Dispatchers.Main) {
                    val home = status.home.ifEmpty { "/data/data/com.termux/files/home" }
                    currentDir = home
                    parentDir = ""
                    fileQuery = ""
                    autoLockBusy = false
                    if (!fromBackground && totalEncrypted > 0) {
                        showToast("Locked $totalEncrypted item(s)")
                    }
                    if (connected) {
                        needsDirRefreshOnResume = false
                        loadDirectory(home, forceRefresh = true)
                    } else {
                        needsDirRefreshOnResume = true
                    }
                }
            }
        }
    }

    suspend fun zcryptPeek(path: String, password: String): Result<ZcryptPeekResult> {
        val result = rpc.zcryptPeek(path, password)
        result.onSuccess { res ->
            activePeekPath = res.peekPath
        }
        return result
    }

    @OptIn(DelicateCoroutinesApi::class)
    fun wipePeek(path: String = "") {
        val hadPeek = activePeekPath != null
        if (path.isEmpty() || path == activePeekPath) {
            activePeekPath = null
        }
        if (hadPeek && path.isEmpty()) {
            closePreview()
            ThumbCache.clearAll(context)
        }
        GlobalScope.launch(Dispatchers.IO) {
            rpc.zcryptWipePeek(path)
        }
    }

    fun openDirInTerminal(path: String = currentDir) {
        scope.launch {
            rpc.openInTerminal(path)
                .onSuccess {
                    showToast("Opened terminal")
                    activeTab = ShellTab.WINDOWS
                    x11Fullscreen = false
                    delay(1000)
                    refreshWindows()
                }
                .onFailure { showToast(it.message ?: "Terminal unavailable") }
        }
    }

    fun openDirInThunar(path: String = currentDir) {
        scope.launch {
            rpc.openInThunar(path)
                .onSuccess {
                    showToast("Opened Thunar")
                    activeTab = ShellTab.WINDOWS
                    x11Fullscreen = false
                    delay(1000)
                    refreshWindows()
                }
                .onFailure { showToast(it.message ?: "Thunar unavailable") }
        }
    }

    fun loadDir(path: String, forceRefresh: Boolean = false) = loadDirectory(path, forceRefresh)

    fun openCurrentDirInThunar() = openDirInThunar(currentDir)

    fun activeTerminalSession(): TguiTerminalSession? =
        terminalSessions.firstOrNull { it.id == activeTerminalId } ?: terminalSessions.firstOrNull()

    fun focusTerminalSession(id: String) {
        if (activeTerminalId == id) return
        if (terminalSessions.any { it.id == id }) {
            activeTerminalId = id
            terminalRenderTick++
        }
    }

    fun setTerminalLayout(mode: TerminalLayoutMode) {
        terminalLayoutMode = mode
        prefs.edit().putString("term_layout_mode", mode.key).apply()
        terminalRenderTick++
    }

    fun openNewTerminal(cwd: String = status.home) {
        if (!connected || openingTerminal) return
        openingTerminal = true
        scope.launch {
            rpc.openTerminal(cwd, 80, 24)
                .onSuccess { opened ->
                    val id = TguiTerminalSession.nextId()
                    val session = TguiTerminalSession(
                        id = id,
                        pid = opened.pid,
                        shellName = opened.shell,
                        initialCwd = opened.cwd,
                        pfd = opened.pfd,
                        rpc = rpc,
                        cols = 80,
                        rows = 24,
                        onDirty = { terminalRenderTick++ },
                        onTitleChanged = { terminalRenderTick++ },
                        onExited = { terminalRenderTick++ },
                        onCopyToClipboard = { text -> copyToSystemClipboard(text, "Copied via OSC 52") },
                        onBell = { triggerTerminalBell() },
                    )
                    terminalSessions.add(session)
                    activeTerminalId = id
                    terminalRenderTick++
                }
                .onFailure { err ->
                    showToast(err.message ?: "Could not start terminal")
                }
            openingTerminal = false
        }
    }

    fun openBuiltInTerminalAt(cwd: String) {
        activeTab = ShellTab.TERMINAL
        openNewTerminal(cwd)
    }

    fun findDesktopAppForPackage(pkgName: String): DesktopApp? {
        val lower = pkgName.lowercase(java.util.Locale.ROOT)
        return apps.firstOrNull { app ->
            app.id.equals(lower, ignoreCase = true) ||
                app.name.equals(lower, ignoreCase = true) ||
                app.exec.substringBefore(' ').substringAfterLast('/').equals(lower, ignoreCase = true)
        }
    }

    fun launchMarketPackage(pkg: MarketPackage) {
        val desktopApp = findDesktopAppForPackage(pkg.name)
        if (desktopApp != null) {
            launchApp(desktopApp)
            return
        }
        // Terminal / CLI package: switch to Terminal, reuse a standby session or open a new one,
        // and pre-fill the command without pressing Enter so the user can review or add args.
        activeTab = ShellTab.TERMINAL
        scope.launch {
            val bin = rpc.resolvePackageBinary(pkg.name).getOrDefault(pkg.name).ifBlank { pkg.name }
            val cmdText = "$bin "
            val standby = terminalSessions.firstOrNull { it.id == activeTerminalId && it.isOpen }
                ?: terminalSessions.firstOrNull { it.isOpen }
            if (standby != null) {
                activeTerminalId = standby.id
                terminalRenderTick++
                standby.sendText(cmdText)
                showToast("Ready in terminal: $bin")
            } else if (connected && !openingTerminal) {
                openingTerminal = true
                rpc.openTerminal(status.home, 80, 24)
                    .onSuccess { opened ->
                        val id = TguiTerminalSession.nextId()
                        val session = TguiTerminalSession(
                            id = id,
                            pid = opened.pid,
                            shellName = opened.shell,
                            initialCwd = opened.cwd,
                            pfd = opened.pfd,
                            rpc = rpc,
                            cols = 80,
                            rows = 24,
                            onDirty = { terminalRenderTick++ },
                            onTitleChanged = { terminalRenderTick++ },
                            onExited = { terminalRenderTick++ },
                            onCopyToClipboard = { text -> copyToSystemClipboard(text, "Copied via OSC 52") },
                            onBell = { triggerTerminalBell() },
                        )
                        terminalSessions.add(session)
                        activeTerminalId = id
                        terminalRenderTick++
                        openingTerminal = false
                        delay(550)
                        session.sendText(cmdText)
                        showToast("Ready in terminal: $bin")
                    }
                    .onFailure { err ->
                        openingTerminal = false
                        showToast(err.message ?: "Could not start terminal")
                    }
            }
        }
    }

    fun closeTerminalSession(id: String) {
        val idx = terminalSessions.indexOfFirst { it.id == id }
        if (idx >= 0) {
            val sess = terminalSessions.removeAt(idx)
            sess.close()
            if (activeTerminalId == id) {
                activeTerminalId = terminalSessions.getOrNull((idx - 1).coerceAtLeast(0))?.id
            }
            terminalRenderTick++
        }
    }

    fun loadMarketPackages(forceRefresh: Boolean = false) {
        if (!connected || marketLoading) return
        marketLoading = true
        marketError = null
        scope.launch {
            rpc.loadPackageCatalog(force = forceRefresh)
                .onSuccess { cat ->
                    marketPackages = cat.packages
                    x11RepoEnabled = cat.x11RepoEnabled
                    marketInstalledCount = cat.installedCount
                    marketUpgradableCount = cat.upgradableCount
                }
                .onFailure { err ->
                    marketError = err.message ?: "Failed to load package catalog"
                }
            marketLoading = false
        }
    }

    fun runPackageAction(action: String, packages: List<String> = emptyList()) {
        if (!connected) return
        if (activePkgJob?.running == true) {
            showToast("Package operation already running")
            pkgJobSheetExpanded = true
            return
        }
        val label = when (action) {
            "update" -> "Sync repos"
            "enableX11" -> "Enable x11-repo"
            "upgradeAll" -> "Upgrade all"
            "install" -> "Install ${packages.joinToString(", ")}"
            "uninstall" -> "Remove ${packages.joinToString(", ")}"
            "upgrade" -> "Update ${packages.joinToString(", ")}"
            else -> action
        }
        scope.launch {
            rpc.startPackageJob(action, packages)
                .onSuccess { jobId ->
                    activePkgJob = PackageJobState(
                        id = jobId,
                        action = action,
                        packages = packages,
                        label = label,
                        running = true,
                    )
                    pkgJobLogLines = emptyList()
                    pkgJobSheetExpanded = true
                    pollPackageJobUntilDone(jobId)
                }
                .onFailure { err ->
                    showToast(err.message ?: "Failed to start package job")
                }
        }
    }

    private suspend fun pollPackageJobUntilDone(jobId: String) {
        var cursor = 0
        while (true) {
            delay(350L)
            val poll = rpc.pollPackageJob(jobId, cursor).getOrNull() ?: break
            if (poll.lines.isNotEmpty()) {
                val merged = (pkgJobLogLines + poll.lines)
                pkgJobLogLines = if (merged.size > 500) merged.takeLast(500) else merged
            }
            cursor = poll.totalLines
            val cur = activePkgJob
            if (cur == null || cur.id != jobId) break
            activePkgJob = cur.copy(running = poll.running, exitCode = poll.exitCode)
            if (!poll.running) {
                if (poll.exitCode == 0) {
                    showToast("${cur.label} completed")
                } else {
                    showToast("${cur.label} failed (exit ${poll.exitCode})")
                }
                loadMarketPackages(forceRefresh = true)
                rpc.listApps().onSuccess { list ->
                    apps = list
                    loadAppIcons(list)
                }
                break
            }
        }
    }

    fun cancelActivePackageJob() {
        val job = activePkgJob ?: return
        if (!job.running) return
        scope.launch {
            rpc.cancelPackageJob(job.id)
        }
    }

    fun dismissPackageJob() {
        if (activePkgJob?.running == true) {
            pkgJobSheetExpanded = false
        } else {
            activePkgJob = null
            pkgJobLogLines = emptyList()
            pkgJobSheetExpanded = false
        }
    }

        fun closeAllTerminals() {
        terminalSessions.forEach { it.close() }
        terminalSessions.clear()
        activeTerminalId = null
    }
}
