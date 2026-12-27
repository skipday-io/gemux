package io.skipday.tgui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat

import android.graphics.Rect
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloseFullscreen
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Mouse
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SettingsBrightness
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.WebAsset
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun TguiShellOverlay(
    state: TguiState,
    onToggleKeyboard: () -> Unit,
    onOpenX11Preferences: () -> Unit,
    onX11ViewportChanged: (Rect?) -> Unit,
    onThemeDarkChanged: (Boolean) -> Unit,
    onX11ScaleChanged: (Int) -> Unit,
    onX11TouchModeChanged: (String) -> Unit,
    onPrivacyScreenChanged: (Boolean) -> Unit,
    onExitApp: () -> Unit,
) {
    TguiTheme(mode = state.themeMode) {
        val isDark = LocalIsDarkTheme.current
        val p = LocalTguiPalette.current

        // Sync Android X11 container + X11 root/Openbox/GTK theme + Mobile Mode whenever theme or connection changes
        LaunchedEffect(isDark) {
            onThemeDarkChanged(isDark)
        }
        LaunchedEffect(state.connected, isDark) {
            if (state.connected) {
                state.syncX11Theme(isDark)
                state.syncX11MobileMode()
            }
        }
        LaunchedEffect(state.x11ScalePercent) {
            onX11ScaleChanged(state.x11ScalePercent)
        }
        LaunchedEffect(state.x11TouchMode) {
            onX11TouchModeChanged(state.x11TouchMode)
        }
        LaunchedEffect(state.privacyScreenEnabled) {
            onPrivacyScreenChanged(state.privacyScreenEnabled)
        }

        // Reset X11 viewport to fullscreen when in fullscreen mode or leaving Windows tab
        LaunchedEffect(state.x11Fullscreen, state.activeTab, state.previewEntry) {
            if (state.x11Fullscreen || state.activeTab != ShellTab.WINDOWS || state.previewEntry != null) {
                onX11ViewportChanged(null)
            }
        }

        BackHandler(enabled = state.previewEntry != null) {
            state.closePreview()
        }
        BackHandler(enabled = state.previewEntry == null && state.x11Fullscreen) {
            state.x11Fullscreen = false
        }

        // Double-tap Back to exit app (inner tab BackHandlers like Files still run first)
        var lastBackTapMs by remember { mutableStateOf(0L) }
        BackHandler(enabled = state.previewEntry == null && !state.x11Fullscreen) {
            val now = System.currentTimeMillis()
            if (now - lastBackTapMs < 2000L) {
                onExitApp()
            } else {
                lastBackTapMs = now
                state.showToast("Press back again to exit")
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            val preview = state.previewEntry
            if (preview != null) {
                FullScreenFilePreview(
                    entry = preview,
                    state = state,
                    onClose = { state.closePreview() },
                )
            } else if (state.x11Fullscreen && state.connected) {
                FloatingX11Dock(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 10.dp),
                    windowCount = state.windows.size,
                    scalePercent = state.x11ScalePercent,
                    trackpadMode = state.x11TouchMode == "1",
                    onToggleTouchMode = { state.toggleX11TouchMode() },
                    onExitFullscreen = {
                        state.x11Fullscreen = false
                        state.activeTab = ShellTab.WINDOWS
                        state.refreshWindows()
                    },
                    onToggleKeyboard = onToggleKeyboard,
                )
            } else {
                FullShellSurface(
                    state = state,
                    onToggleKeyboard = onToggleKeyboard,
                    onOpenX11Preferences = onOpenX11Preferences,
                    onX11ViewportChanged = onX11ViewportChanged,
                )
            }

            // Auto-show extra keys bar above keyboard in File Preview or Fullscreen X11
            run {
                val overlayDensity = LocalDensity.current
                val overlayImeVisible = WindowInsets.ime.getBottom(overlayDensity) > 0
                if (overlayImeVisible && (state.previewEntry != null || state.x11Fullscreen)) {
                    val rootView = LocalView.current.rootView
                    TguiExtraKeysBar(
                        ctrlState = state.extraKeysCtrlState,
                        altState = state.extraKeysAltState,
                        onCtrlStateChange = { state.extraKeysCtrlState = it },
                        onAltStateChange = { state.extraKeysAltState = it },
                        onKey = { key ->
                            dispatchExtraKeyToView(
                                rootView = rootView,
                                key = key,
                                ctrlArmed = state.extraKeysCtrlState.isActive,
                                altArmed = state.extraKeysAltState.isActive,
                            )
                        },
                        onKeyBurstFinished = { state.consumeOneShotExtraModifiers() },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .imePadding(),
                    )
                }
            }

            // Sharp Braun-style toast indicator
            state.toastMessage?.let { msg ->
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = if (state.x11Fullscreen) 64.dp else 70.dp)
                        .clip(TguiCorner)
                        .background(p.ink)
                        .border(1.dp, p.accent, TguiCorner)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.size(6.dp).background(p.accent))
                    Text(
                        text = msg,
                        fontFamily = JetBrainsMonoFont,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = p.bg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingX11Dock(
    modifier: Modifier,
    windowCount: Int,
    scalePercent: Int,
    trackpadMode: Boolean,
    onToggleTouchMode: () -> Unit,
    onExitFullscreen: () -> Unit,
    onToggleKeyboard: () -> Unit,
) {
    val p = LocalTguiPalette.current
    Row(
        modifier = modifier
            .clip(TguiCorner)
            .background(p.surface.copy(alpha = 0.94f))
            .border(1.dp, p.borderStrong, TguiCorner)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier
                .clip(TguiCornerTight)
                .background(p.surfaceSubtle)
                .border(1.dp, p.border, TguiCornerTight)
                .clickable(onClick = onExitFullscreen)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Icons.Outlined.CloseFullscreen, contentDescription = "Exit Fullscreen", tint = p.ink, modifier = Modifier.size(14.dp))
            Text(
                text = "WINDOWS",
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                letterSpacing = 0.6.sp,
                color = p.ink,
            )
            if (windowCount > 0) {
                Box(
                    modifier = Modifier
                        .clip(TguiCornerTight)
                        .background(p.accent)
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = windowCount.toString(),
                        fontFamily = JetBrainsMonoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.sp,
                        color = p.onAccent,
                    )
                }
            }
        }
        Text(
            text = "${scalePercent}%",
            fontFamily = JetBrainsMonoFont,
            fontSize = 10.sp,
            color = p.inkMuted,
        )
        TguiIconKey(
            icon = if (trackpadMode) Icons.Outlined.Mouse else Icons.Outlined.TouchApp,
            contentDescription = if (trackpadMode) "Trackpad mode" else "Direct touch mode",
            onClick = onToggleTouchMode,
            active = trackpadMode,
            size = 28.dp,
        )
        TguiIconKey(
            icon = Icons.Outlined.Keyboard,
            contentDescription = "Keyboard",
            onClick = onToggleKeyboard,
            size = 28.dp,
        )
    }
}

@Composable
private fun FullShellSurface(
    state: TguiState,
    onToggleKeyboard: () -> Unit,
    onOpenX11Preferences: () -> Unit,
    onX11ViewportChanged: (Rect?) -> Unit,
) {
    val p = LocalTguiPalette.current
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val isLiveX11Tab = state.activeTab == ShellTab.WINDOWS && state.connected

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isLiveX11Tab) Color.Transparent else p.bg)
            .imePadding(),
    ) {
        // Braun Instrument Header Strip
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(p.surface)
                .pointerInput(Unit) {}
                .statusBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    // Precision square status LED
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(if (state.connected) p.live else p.inkMuted),
                    )
                    Text(
                        text = "GEMUX",
                        fontFamily = JetBrainsMonoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        letterSpacing = 1.2.sp,
                        color = p.ink,
                    )
                    Box(
                        modifier = Modifier
                            .clip(TguiCornerTight)
                            .background(if (state.connected) p.live.copy(alpha = 0.14f) else p.surfaceSubtle)
                            .border(
                                1.dp,
                                if (state.connected) p.live.copy(alpha = 0.5f) else p.border,
                                TguiCornerTight,
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = if (state.connected) "LIVE :0" else "OFFLINE",
                            fontFamily = JetBrainsMonoFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 9.sp,
                            letterSpacing = 0.8.sp,
                            color = if (state.connected) p.live else p.inkMuted,
                        )
                    }
                    if (state.wakeLockHeld) {
                        Box(
                            modifier = Modifier
                                .clip(TguiCornerTight)
                                .background(p.accent.copy(alpha = 0.16f))
                                .border(1.dp, p.accent.copy(alpha = 0.6f), TguiCornerTight)
                                .clickable { state.toggleWakeLock() }
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "WL",
                                fontFamily = JetBrainsMonoFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.sp,
                                letterSpacing = 0.8.sp,
                                color = p.accent,
                            )
                        }
                    }
                }

                TguiIconKey(
                    icon = when (state.themeMode) {
                        ThemeMode.SYSTEM -> Icons.Outlined.SettingsBrightness
                        ThemeMode.LIGHT -> Icons.Outlined.LightMode
                        ThemeMode.DARK -> Icons.Outlined.DarkMode
                    },
                    contentDescription = "Theme",
                    onClick = {
                        val next = state.themeMode.next()
                        state.setTheme(next)
                        state.showToast("Theme: ${next.label}")
                    },
                    size = 32.dp,
                )
            }
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.border))
        }

        // Body
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .then(
                    if (isLiveX11Tab) Modifier
                    else Modifier.background(p.bg).pointerInput(Unit) {},
                ),
        ) {
            when (state.activeTab) {
                ShellTab.APPS -> AppsTab(state)
                ShellTab.TERMINAL -> TerminalTab(state)
                ShellTab.FILES -> FileManagerTab(state)
                ShellTab.WINDOWS -> WindowsTab(
                    state = state,
                    onToggleKeyboard = onToggleKeyboard,
                    onX11ViewportChanged = onX11ViewportChanged,
                )
                ShellTab.SYSTEM -> SystemTab(state, onOpenX11Preferences)
            }
        }

        // Auto-show reusable extra keys bar on top of soft keyboard anywhere outside Terminal tab
        if (imeVisible && state.activeTab != ShellTab.TERMINAL) {
            val rootView = LocalView.current.rootView
            TguiExtraKeysBar(
                ctrlState = state.extraKeysCtrlState,
                altState = state.extraKeysAltState,
                onCtrlStateChange = { state.extraKeysCtrlState = it },
                onAltStateChange = { state.extraKeysAltState = it },
                onKey = { key ->
                    dispatchExtraKeyToView(
                        rootView = rootView,
                        key = key,
                        ctrlArmed = state.extraKeysCtrlState.isActive,
                        altArmed = state.extraKeysAltState.isActive,
                    )
                },
                onKeyBurstFinished = { state.consumeOneShotExtraModifiers() },
            )
        }

        // Bottom Navigation Dock (hidden when soft keyboard is open)
        if (!imeVisible) {
            TguiBottomDock(
                activeTab = state.activeTab,
                windowCount = state.windows.size,
                systemAlert = state.autoLockQueue.isNotEmpty() || state.autoLockBusy || !state.mandatorySetupReady,
                onSelect = { tab ->
                    state.activeTab = tab
                    if (state.connected) {
                        when (tab) {
                            ShellTab.WINDOWS -> state.refreshWindows()
                            ShellTab.FILES -> if (state.files.isEmpty()) state.loadDirectory()
                            else -> {}
                        }
                    }
                },
                iconOf = { tab ->
                    when (tab) {
                        ShellTab.APPS -> Icons.Outlined.Apps
                        ShellTab.TERMINAL -> Icons.Outlined.Terminal
                        ShellTab.FILES -> Icons.Outlined.Folder
                        ShellTab.WINDOWS -> Icons.Outlined.Layers
                        ShellTab.SYSTEM -> Icons.Outlined.Tune
                    }
                },
            )
        }
    }
}

@Composable
private fun AppsTab(state: TguiState) {
    val p = LocalTguiPalette.current
    if (state.shouldShowInitialSetup) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DynamicSetupGuideCard(
                state = state,
                compactWhenReady = false,
                showContinueAction = state.mandatorySetupReady,
            )
            if (!state.connected && state.termuxInstalled && state.runCommandGranted) {
                TguiSectionCard(title = "Session Control") {
                    Text(
                        text = "Connects directly to Termux over native Binder IPC — zero daemon, zero VNC.",
                        style = MaterialTheme.typography.bodySmall,
                        color = p.inkMuted,
                    )
                    TguiButton(
                        text = if (state.startingSession) "Starting Session…" else "Start Termux X11",
                        onClick = { state.startTermuxSession() },
                        accent = true,
                        loading = state.startingSession,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        return
    }

    val categories = remember(state.apps) {
        listOf("All") + state.apps.map { it.category }.distinct().sorted()
    }
    val filtered = remember(state.apps, state.appQuery, state.selectedCategory) {
        val q = state.appQuery.trim().lowercase(Locale.ROOT)
        state.apps.filter { app ->
            val catOk = state.selectedCategory == "All" || app.category == state.selectedCategory
            val qOk = q.isEmpty() || app.name.lowercase(Locale.ROOT).contains(q) || app.id.lowercase(Locale.ROOT).contains(q)
            catOk && qOk
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 4.dp)) {
            TguiSegmentedControl(
                items = AppsSection.entries,
                selected = state.appsSection,
                labelOf = { section ->
                    when (section) {
                        AppsSection.INSTALLED -> if (state.apps.isNotEmpty()) "${section.label} (${state.apps.size})" else section.label
                        AppsSection.MARKET -> if (state.marketUpgradableCount > 0) "${section.label} · ${state.marketUpgradableCount}" else section.label
                    }
                },
                onSelect = { state.appsSection = it },
            )
        }

        if (state.appsSection == AppsSection.MARKET) {
            MarketContent(state = state)
            return
        }

        CompactSearchBar(
            value = state.appQuery,
            onValueChange = { state.appQuery = it },
            placeholder = "Search Linux apps...",
            modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        )

        // Running window strip
        if (state.windows.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                state.windows.forEach { win ->
                    Row(
                        modifier = Modifier
                            .clip(TguiCorner)
                            .background(p.surface)
                            .border(1.dp, p.borderStrong, TguiCorner)
                            .clickable { state.focusWindow(win) }
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.size(6.dp).background(p.live))
                        Text(
                            text = win.title,
                            style = MaterialTheme.typography.labelMedium,
                            color = p.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // Sharp category filter strip
        if (categories.size > 2) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                categories.forEach { cat ->
                    val active = cat == state.selectedCategory
                    Box(
                        modifier = Modifier
                            .clip(TguiCornerTight)
                            .background(if (active) p.ink else p.surface)
                            .border(1.dp, if (active) p.ink else p.border, TguiCornerTight)
                            .clickable { state.selectedCategory = cat }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = cat.uppercase(),
                            fontFamily = JetBrainsMonoFont,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 10.sp,
                            letterSpacing = 0.6.sp,
                            color = if (active) p.bg else p.inkMuted,
                        )
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                    Text(
                        if (state.apps.isEmpty()) "NO .DESKTOP APPS FOUND" else "NO MATCHING APPS",
                        fontFamily = JetBrainsMonoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        letterSpacing = 0.8.sp,
                        color = p.ink,
                    )
                    Spacer(Modifier.height(10.dp))
                    TguiButton(
                        text = "Refresh",
                        icon = Icons.Outlined.Refresh,
                        accent = false,
                        onClick = { state.refreshAll() },
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(filtered, key = { it.id }) { app ->
                    val bmp = state.iconCache[app.iconPath]
                    Column(
                        modifier = Modifier
                            .clip(TguiCorner)
                            .background(p.surface)
                            .border(1.dp, p.border, TguiCorner)
                            .clickable { state.launchApp(app) }
                            .padding(horizontal = 6.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(TguiCornerTight)
                                .background(p.surfaceSubtle)
                                .border(1.dp, p.border, TguiCornerTight),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = app.name,
                                    modifier = Modifier.size(26.dp),
                                )
                            } else {
                                Icon(
                                    if (app.terminal) Icons.Outlined.Terminal else Icons.Outlined.WebAsset,
                                    contentDescription = null,
                                    tint = p.ink,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(7.dp))
                        Text(
                            text = app.name,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                            color = p.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WindowsTab(
    state: TguiState,
    onToggleKeyboard: () -> Unit,
    onX11ViewportChanged: (Rect?) -> Unit,
) {
    val p = LocalTguiPalette.current
    var showScalePanel by remember { mutableStateOf(false) }

    if (!state.connected) {
        DisconnectedPlaceholder(
            title = "No active X11 session",
            subtitle = "Start Termux X11 to run and control Linux GUI windows directly inside this tab.",
            state = state,
        )
        return
    }

    // Periodically sync window list while on Windows tab so newly mapped windows appear right away
    LaunchedEffect(state.connected) {
        while (state.connected) {
            state.refreshWindows()
            delay(2500)
        }
    }

    val presets = remember { listOf(100, 150, 200, 250) }

    Column(modifier = Modifier.fillMaxSize()) {
        // Slim Top X11 Control Strip (opaque, consumes touches)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(p.surface)
                .pointerInput(Unit) {},
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = if (state.windows.isEmpty()) "X11 ${state.status.display}" else "X11 ${state.status.display} · ${state.windows.size}",
                    fontFamily = JetBrainsMonoFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    letterSpacing = 0.6.sp,
                    color = p.inkMuted,
                    modifier = Modifier.weight(1f).padding(start = 4.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                // Scale & Mobile drawer toggle button with live zoom readout
                Row(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(TguiCorner)
                        .background(if (showScalePanel) p.accent else p.surfaceSubtle)
                        .border(1.dp, if (showScalePanel) p.accent else p.border, TguiCorner)
                        .clickable { showScalePanel = !showScalePanel }
                        .padding(horizontal = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        Icons.Outlined.ZoomIn,
                        contentDescription = "Display Scale",
                        tint = if (showScalePanel) p.onAccent else p.ink,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f×", state.x11ScalePercent / 100f),
                        fontFamily = JetBrainsMonoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = if (showScalePanel) p.onAccent else p.ink,
                    )
                }

                TguiIconKey(
                    icon = Icons.Outlined.Refresh,
                    contentDescription = "Refresh",
                    onClick = { state.refreshWindows() },
                    size = 30.dp,
                )
                TguiIconKey(
                    icon = if (state.x11TouchMode == "1") Icons.Outlined.Mouse else Icons.Outlined.TouchApp,
                    contentDescription = if (state.x11TouchMode == "1") "Trackpad mode" else "Direct touch mode",
                    onClick = { state.toggleX11TouchMode() },
                    active = state.x11TouchMode == "1",
                    size = 30.dp,
                )
                TguiIconKey(
                    icon = Icons.Outlined.Keyboard,
                    contentDescription = "Keyboard",
                    onClick = onToggleKeyboard,
                    size = 30.dp,
                )
                TguiIconKey(
                    icon = Icons.Outlined.OpenInFull,
                    contentDescription = "Fullscreen X11",
                    onClick = { state.x11Fullscreen = true },
                    size = 30.dp,
                )
            }

            // Expandable Braun Precision Scale + Mobile Mode Panel
            AnimatedVisibility(
                visible = showScalePanel,
                enter = expandVertically(),
                exit = shrinkVertically(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(p.bg)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Row 1: Selectable presets + Mobile Mode toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            presets.forEach { preset ->
                                val active = state.x11ScalePercent == preset
                                Box(
                                    modifier = Modifier
                                        .clip(TguiCornerTight)
                                        .background(if (active) p.ink else p.surface)
                                        .border(1.dp, if (active) p.ink else p.border, TguiCornerTight)
                                        .clickable { state.setX11Scale(preset) }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = if (preset % 100 == 0) "${preset / 100}×" else String.format(Locale.US, "%.1f×", preset / 100f),
                                        fontFamily = JetBrainsMonoFont,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                        fontSize = 10.sp,
                                        color = if (active) p.bg else p.ink,
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                Icons.Outlined.Smartphone,
                                contentDescription = null,
                                tint = if (state.x11MobileMode) p.accent else p.inkMuted,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = "MOBILE",
                                fontFamily = JetBrainsMonoFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.5.sp,
                                letterSpacing = 0.6.sp,
                                color = if (state.x11MobileMode) p.ink else p.inkMuted,
                            )
                            TguiToggleSwitch(
                                checked = state.x11MobileMode,
                                onCheckedChange = { enabled ->
                                    state.updateX11MobileMode(enabled)
                                    state.showToast(if (enabled) "Mobile layout ON (relaunch apps)" else "Desktop layout ON")
                                },
                            )
                        }
                    }

                    // Row 2: Live hardware-fader zoom slider (100% - 300%)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "SCALE",
                            fontFamily = JetBrainsMonoFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 9.5.sp,
                            letterSpacing = 0.8.sp,
                            color = p.inkMuted,
                        )
                        TguiPrecisionSlider(
                            value = state.x11ScalePercent,
                            minValue = 100,
                            maxValue = 300,
                            step = 5,
                            onValueChange = { state.setX11Scale(it) },
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${state.x11ScalePercent}%",
                            fontFamily = JetBrainsMonoFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = p.accent,
                            modifier = Modifier.width(38.dp),
                            textAlign = TextAlign.End,
                        )
                    }
                }
            }

            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.border))
        }

        // Embedded Live X11 Viewport (transparent so LorieView renders & receives touches directly)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onGloballyPositioned { coords ->
                    val pos = coords.positionInWindow()
                    val sz = coords.size
                    if (sz.width > 0 && sz.height > 0) {
                        val left = pos.x.roundToInt()
                        val top = pos.y.roundToInt()
                        onX11ViewportChanged(Rect(left, top, left + sz.width, top + sz.height))
                    }
                },
        )

        // Full-width Bottom Opened App Tab Panel
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(p.surface)
                .pointerInput(Unit) {},
        ) {
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.border))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.windows.isEmpty() && state.tmuxSessions.isEmpty()) {
                    Text(
                        text = "X11 READY • NO OPEN WINDOWS",
                        fontFamily = JetBrainsMonoFont,
                        fontSize = 10.sp,
                        letterSpacing = 0.6.sp,
                        color = p.inkMuted,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                } else {
                    state.windows.forEach { win ->
                        val isActive = win.isActive
                        Row(
                            modifier = Modifier
                                .clip(TguiCornerTight)
                                .background(if (isActive) p.accent.copy(alpha = 0.14f) else p.surfaceSubtle)
                                .border(1.dp, if (isActive) p.accent else p.border, TguiCornerTight)
                                .clickable { state.focusWindow(win) }
                                .padding(start = 8.dp, end = 5.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(Modifier.size(5.dp).background(if (isActive) p.accent else p.live))
                            Text(
                                text = win.title,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 11.sp,
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                ),
                                color = p.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(TguiCornerTight)
                                    .clickable { state.closeWindow(win) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Outlined.Close,
                                    contentDescription = "Close",
                                    tint = p.danger,
                                    modifier = Modifier.size(12.dp),
                                )
                            }
                        }
                    }

                    state.tmuxSessions.forEach { sess ->
                        Row(
                            modifier = Modifier
                                .clip(TguiCornerTight)
                                .background(p.surfaceSubtle)
                                .border(1.dp, p.border, TguiCornerTight)
                                .clickable { state.openTmuxInTerminal(sess) }
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Outlined.Terminal, null, tint = p.accent, modifier = Modifier.size(12.dp))
                            Text(
                                text = "tmux:${sess.name}",
                                fontFamily = JetBrainsMonoFont,
                                fontSize = 10.sp,
                                color = p.ink,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SystemTab(
    state: TguiState,
    onOpenX11Preferences: () -> Unit,
) {
    val p = LocalTguiPalette.current
    val clipboard = LocalClipboardManager.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            TguiSectionCard(title = "X11 Session") {
                if (state.bridgeStale) {
                    Text(
                        text = "Termux bridge is running an older APK — tap Restart to reload.",
                        style = MaterialTheme.typography.bodySmall,
                        color = p.accent,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TguiButton(
                        text = if (state.connected) "Restart" else "Start X11",
                        icon = Icons.Outlined.PlayArrow,
                        accent = true,
                        onClick = { state.startTermuxSession() },
                        modifier = Modifier.weight(1f),
                    )
                    TguiButton(
                        text = "X11 Prefs",
                        icon = Icons.Outlined.Settings,
                        accent = false,
                        onClick = onOpenX11Preferences,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        if (state.connected) {
            item {
                val memText = if (state.status.memTotalMb > 0) {
                    String.format(Locale.US, "%.1f / %.1f GB", state.status.memUsedMb / 1024.0, state.status.memTotalMb / 1024.0)
                } else "--"
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("MEMORY", memText, Modifier.weight(1f))
                    StatTile(
                        "WINDOW MGR",
                        when {
                            state.status.openboxRunning -> "openbox"
                            state.status.matchboxRunning -> "matchbox"
                            else -> "none"
                        },
                        Modifier.weight(1f),
                    )
                }
            }
        }

        // X11 Display & Mobile Adaptive Layout controls
        item {
            TguiSectionCard(
                title = "Display & Mobile Layout",
                trailing = {
                    Text(
                        text = "${state.x11ScalePercent}%",
                        fontFamily = JetBrainsMonoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = p.accent,
                    )
                },
            ) {
                TguiSegmentedControl(
                    items = listOf(100, 150, 200, 250),
                    selected = state.x11ScalePercent,
                    labelOf = { if (it % 100 == 0) "${it / 100}×" else String.format(Locale.US, "%.1f×", it / 100f) },
                    onSelect = { state.setX11Scale(it) },
                )
                TguiPrecisionSlider(
                    value = state.x11ScalePercent,
                    minValue = 100,
                    maxValue = 300,
                    step = 5,
                    onValueChange = { state.setX11Scale(it) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.border))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            text = "Mobile-Adaptive Linux Apps",
                            style = MaterialTheme.typography.titleSmall,
                            color = p.ink,
                        )
                        Text(
                            text = "Single-click Thunar, QT mobile controls, GTK touch CSS & Chromium touch flags.",
                            style = MaterialTheme.typography.bodySmall,
                            color = p.inkMuted,
                        )
                    }
                    TguiToggleSwitch(
                        checked = state.x11MobileMode,
                        onCheckedChange = { state.updateX11MobileMode(it) },
                    )
                }
            }
        }

        // File & Media Cache card
        item {
            var cacheBytes by remember { mutableStateOf(state.getCacheSizeBytes()) }
            val cacheLabel = remember(cacheBytes) {
                when {
                    cacheBytes < 1024L -> "${cacheBytes} B"
                    cacheBytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", cacheBytes / 1024.0)
                    else -> String.format(Locale.US, "%.1f MB", cacheBytes / (1024.0 * 1024.0))
                }
            }
            TguiSectionCard(
                title = "File & Media Cache",
                trailing = {
                    Text(
                        text = cacheLabel,
                        fontFamily = JetBrainsMonoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = p.accent,
                    )
                },
            ) {
                Text(
                    text = "SQLite directory index & thumbnails in app cacheDir. Encrypted zcrypt media is never cached.",
                    style = MaterialTheme.typography.bodySmall,
                    color = p.inkMuted,
                )
                TguiButton(
                    text = "Clear Cache",
                    accent = false,
                    onClick = {
                        state.clearFileCache { cacheBytes = state.getCacheSizeBytes() }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // Theme selector
        item {
            TguiSectionCard(title = "Appearance") {
                TguiSegmentedControl(
                    items = ThemeMode.entries,
                    selected = state.themeMode,
                    labelOf = { it.label },
                    onSelect = { state.setTheme(it) },
                )
            }
        }

        // Manual start command card
        item {
            TguiSectionCard(
                title = "Manual Termux Command",
                trailing = {
                    TguiIconKey(
                        icon = Icons.Outlined.ContentCopy,
                        contentDescription = "Copy",
                        onClick = {
                            clipboard.setText(AnnotatedString(TermuxSessionStarter.MANUAL_COMMAND))
                            state.showToast("Command copied")
                        },
                        size = 24.dp,
                    )
                },
            ) {
                Text(
                    text = TermuxSessionStarter.MANUAL_COMMAND,
                    fontFamily = JetBrainsMonoFont,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = p.inkMuted,
                )
            }
        }

        // Dynamic Environment & Setup Checklist
        item {
            DynamicSetupGuideCard(state = state, compactWhenReady = true)
        }

        // Privacy & Security card
        item {
            TguiSectionCard(
                title = "Privacy & Security",
                trailing = {
                    if (state.privacyScreenEnabled) {
                        Text(
                            text = "SECURE",
                            fontFamily = JetBrainsMonoFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 9.5.sp,
                            letterSpacing = 0.8.sp,
                            color = p.accent,
                        )
                    }
                },
            ) {
                // Banking-style Privacy Screen toggle (FLAG_SECURE)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(TguiCorner)
                        .background(p.surfaceSubtle)
                        .border(
                            1.dp,
                            if (state.privacyScreenEnabled) p.accent.copy(alpha = 0.6f) else p.border,
                            TguiCorner,
                        )
                        .clickable { state.setPrivacyScreen(!state.privacyScreenEnabled) }
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        Icons.Outlined.VisibilityOff,
                        contentDescription = null,
                        tint = if (state.privacyScreenEnabled) p.accent else p.inkMuted,
                        modifier = Modifier.size(18.dp),
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Privacy Screen",
                            fontFamily = OutfitFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = p.ink,
                        )
                        Text(
                            text = "Blanks app preview in Recents and blocks screenshots (banking mode).",
                            style = MaterialTheme.typography.bodySmall,
                            color = p.inkMuted,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(TguiCornerTight)
                            .background(if (state.privacyScreenEnabled) p.accent else p.surface)
                            .border(
                                1.dp,
                                if (state.privacyScreenEnabled) p.accent else p.borderStrong,
                                TguiCornerTight,
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = if (state.privacyScreenEnabled) "ON" else "OFF",
                            fontFamily = JetBrainsMonoFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            letterSpacing = 0.8.sp,
                            color = if (state.privacyScreenEnabled) p.onAccent else p.inkMuted,
                        )
                    }
                }

                // Auto-Lock Re-Encryption Queue & Process Status
                val totalQueuedPaths = state.autoLockQueue.sumOf { it.paths.size }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(TguiCorner)
                        .background(
                            if (state.autoLockQueue.isNotEmpty() || state.autoLockBusy) p.accent.copy(alpha = 0.10f)
                            else p.surfaceSubtle,
                        )
                        .border(
                            1.dp,
                            if (state.autoLockQueue.isNotEmpty() || state.autoLockBusy) p.accent.copy(alpha = 0.55f)
                            else p.border,
                            TguiCorner,
                        )
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            if (state.autoLockQueue.isNotEmpty() || state.autoLockBusy) Icons.Outlined.LockOpen
                            else Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = if (state.autoLockQueue.isNotEmpty() || state.autoLockBusy) p.accent else p.inkMuted,
                            modifier = Modifier.size(16.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    state.autoLockBusy -> "RE-ENCRYPTING QUEUE…"
                                    state.autoLockQueue.isNotEmpty() -> "$totalQueuedPaths UNLOCKED · AUTO-LOCK ARMED"
                                    else -> "AUTO-LOCK QUEUE · IDLE"
                                },
                                fontFamily = JetBrainsMonoFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                letterSpacing = 0.6.sp,
                                color = if (state.autoLockQueue.isNotEmpty() || state.autoLockBusy) p.accent else p.ink,
                            )
                            Text(
                                text = if (state.autoLockQueue.isNotEmpty()) {
                                    "Re-encrypts automatically on background or screen lock · RAM-only keys"
                                } else {
                                    "No decrypted items armed for auto-lock."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = p.inkMuted,
                            )
                        }
                        if (state.autoLockQueue.isNotEmpty() || state.autoLockBusy) {
                            TguiButton(
                                text = "Lock All",
                                onClick = { state.executeAutoLockQueue(fromBackground = false) },
                                accent = true,
                                loading = state.autoLockBusy,
                                modifier = Modifier.height(30.dp),
                            )
                        }
                    }

                    if (state.autoLockQueue.isNotEmpty()) {
                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.border))
                        state.autoLockQueue.forEach { entry ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.label,
                                        fontFamily = JetBrainsMonoFont,
                                        fontSize = 11.5.sp,
                                        color = p.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${entry.paths.size} path(s) armed",
                                        fontFamily = OutfitFont,
                                        fontSize = 10.5.sp,
                                        color = p.inkMuted,
                                    )
                                }
                                TguiButton(
                                    text = "Keep",
                                    onClick = { state.dismissAutoLockEntry(entry.id) },
                                    accent = false,
                                    modifier = Modifier.height(28.dp),
                                )
                                TguiButton(
                                    text = "Lock",
                                    onClick = { state.lockAutoLockEntry(entry.id) },
                                    accent = true,
                                    modifier = Modifier.height(28.dp),
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "100% local & offline. Zero telemetry, zero cloud sync, zero analytics.\n" +
                        "• Encrypted (zcrypt) files are never indexed or cached in SQLite.\n" +
                        "• Ephemeral Peek views encrypted files in private tmp and wipes on close/exit.",
                    style = MaterialTheme.typography.bodySmall,
                    color = p.inkMuted,
                )
            }
        }

        // About GEMUX card
        item {
            TguiSectionCard(
                title = "About GEMUX",
                trailing = {
                    Text(
                        text = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        fontFamily = JetBrainsMonoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = p.accent,
                    )
                },
            ) {
                Text(
                    text = "GUI for Termux — zero-daemon native X11 desktop, PTY terminal, and fast Termux file manager.",
                    style = MaterialTheme.typography.bodySmall,
                    color = p.inkMuted,
                )
                Text(
                    text = "Licensed under GNU GPLv3 • Built on termux-x11 & Jetpack Compose.",
                    fontFamily = JetBrainsMonoFont,
                    fontSize = 10.sp,
                    color = p.inkMuted,
                )
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier) {
    val p = LocalTguiPalette.current
    Column(
        modifier = modifier
            .clip(TguiCorner)
            .background(p.surface)
            .border(1.dp, p.border, TguiCorner)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFont,
            fontWeight = FontWeight.Bold,
            fontSize = 9.5.sp,
            letterSpacing = 0.9.sp,
            color = p.inkMuted,
        )
        Text(
            text = value,
            fontFamily = JetBrainsMonoFont,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            color = p.ink,
        )
    }
}

@Composable
fun CompactSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val p = LocalTguiPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(TguiCorner)
            .background(p.surface)
            .border(1.dp, p.borderStrong, TguiCorner)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Search, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(placeholder, style = MaterialTheme.typography.bodySmall, color = p.inkMuted)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = p.ink),
                cursorBrush = SolidColor(p.accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            TguiIconKey(
                icon = Icons.Outlined.Close,
                contentDescription = "Clear",
                onClick = { onValueChange("") },
                size = 22.dp,
            )
        }
    }
}

@Composable
fun DisconnectedPlaceholder(
    title: String,
    subtitle: String,
    state: TguiState,
) {
    val p = LocalTguiPalette.current
    val clipboard = LocalClipboardManager.current
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(TguiCorner)
                .background(p.surface)
                .border(1.dp, p.border, TguiCorner)
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(10.dp).background(p.accent))
            Text(
                text = title.uppercase(),
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                letterSpacing = 1.sp,
                color = p.ink,
                textAlign = TextAlign.Center,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = p.inkMuted,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            TguiButton(
                text = if (state.startingSession) "Connecting..." else "Start Termux X11",
                icon = Icons.Outlined.PlayArrow,
                accent = true,
                loading = state.startingSession,
                enabled = !state.startingSession,
                onClick = { state.startTermuxSession() },
                modifier = Modifier.fillMaxWidth(),
            )
            TguiButton(
                text = "Copy Manual Command",
                icon = Icons.Outlined.ContentCopy,
                accent = false,
                onClick = {
                    clipboard.setText(AnnotatedString(TermuxSessionStarter.MANUAL_COMMAND))
                    state.showToast("Manual command copied")
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}


private const val TERMUX_ONE_LINE_SETUP =
    "mkdir -p ~/.termux && grep -q '^allow-external-apps=true' ~/.termux/termux.properties 2>/dev/null || echo 'allow-external-apps=true' >> ~/.termux/termux.properties && termux-reload-settings && pkg update -y && pkg install -y x11-repo && pkg install -y termux-x11-nightly openbox wmctrl xdotool xorg-xprop xorg-xrandr thunar"

@Composable
private fun DynamicSetupGuideCard(
    state: TguiState,
    compactWhenReady: Boolean,
    showContinueAction: Boolean = false,
) {
    val p = LocalTguiPalette.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val mandatoryReady = state.mandatorySetupReady
    val overlayReady = state.connected && state.status.termuxDrawOverApps
    val allReady = state.allSetupReady
    var expanded by remember(allReady, compactWhenReady) { mutableStateOf(!allReady || !compactWhenReady) }
    var showTermuxCmd by remember(state.connected) { mutableStateOf(!state.connected) }

    val openFdroidTermux = {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://f-droid.org/packages/com.termux/"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
        Unit
    }
    val requestRunCommand = {
        val act = context as? Activity
        if (act != null) {
            ActivityCompat.requestPermissions(act, arrayOf("com.termux.permission.RUN_COMMAND"), 1001)
        } else {
            runCatching {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${context.packageName}"),
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }.onFailure {
                state.showToast("Enable RUN_COMMAND in Android App Settings")
            }
        }
        Unit
    }
    val openTermuxOverlaySettings = {
        val overlayIntent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:com.termux"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching {
            state.showToast("Select Termux -> Allow \"Appear on top\"")
            context.startActivity(overlayIntent)
        }.onFailure {
            runCatching {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:com.termux"),
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }.onFailure {
                state.showToast("Open Android Settings -> Apps -> Termux -> Appear on top")
            }
        }
        Unit
    }

    val cardTitle = when {
        allReady -> "Setup · Environment Ready"
        mandatoryReady -> "Setup · Almost Done"
        else -> "Dynamic Setup Guide"
    }
    val headerTrailingText = when {
        allReady -> if (expanded) "HIDE" else "GUIDE"
        mandatoryReady -> if (expanded) "OPTIONAL" else "EXPAND"
        else -> "ACTION NEEDED"
    }
    val headerTrailingColor = when {
        allReady -> p.live
        mandatoryReady -> p.inkMuted
        else -> p.accent
    }

    TguiSectionCard(
        title = cardTitle,
        trailing = {
            Text(
                text = headerTrailingText,
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = 9.5.sp,
                color = headerTrailingColor,
                modifier = Modifier.clickable { expanded = !expanded },
            )
        },
    ) {
        SetupStatusRow(
            label = "1. Termux (F-Droid / GitHub)",
            ready = state.termuxInstalled,
            actionLabel = if (!state.termuxInstalled) "INSTALL" else null,
            onAction = if (!state.termuxInstalled) openFdroidTermux else null,
        )
        SetupStatusRow(
            label = "2. RUN_COMMAND Permission",
            ready = state.runCommandGranted,
            actionLabel = if (state.termuxInstalled && !state.runCommandGranted) "GRANT" else null,
            onAction = if (state.termuxInstalled && !state.runCommandGranted) requestRunCommand else null,
        )
        SetupStatusRow(
            label = "3. X11 Bridge & Openbox (:0)",
            ready = state.connected,
            actionLabel = if (!state.connected && state.termuxInstalled && state.runCommandGranted) {
                if (state.startingSession) "STARTING" else "START"
            } else null,
            onAction = if (!state.connected && state.termuxInstalled && state.runCommandGranted && !state.startingSession) {
                { state.startTermuxSession() }
            } else null,
        )
        if (state.termuxInstalled) {
            SetupStatusRow(
                label = "4. Termux Overlay (termux-open)",
                subtitle = if (!overlayReady) "Allow Termux \"Appear on top\" for termux-open & URLs" else null,
                ready = overlayReady,
                optional = true,
                actionLabel = if (!overlayReady) "ENABLE" else null,
                onAction = if (!overlayReady) openTermuxOverlaySettings else null,
            )
        }

        if (!expanded) return@TguiSectionCard

        if (!state.termuxInstalled) {
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.border))
            Text(
                text = "INSTALL TERMUX FIRST",
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                color = p.accent,
            )
            Text(
                text = "Termux is not installed on this device. Install the F-Droid or GitHub Releases build (do not use Google Play Store).",
                style = MaterialTheme.typography.bodySmall,
                color = p.inkMuted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                TguiButton(
                    text = "Get on F-Droid",
                    accent = true,
                    onClick = openFdroidTermux,
                    modifier = Modifier.weight(1f),
                )
                TguiButton(
                    text = "Re-Check",
                    accent = false,
                    onClick = { state.refreshSetupStatus() },
                )
            }
        }

        if (state.termuxInstalled && !state.runCommandGranted) {
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.border))
            Text(
                text = "GRANT TERMUX PERMISSION",
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                color = p.accent,
            )
            Text(
                text = "Allow GEMUX to launch X11 and bridge commands into Termux.",
                style = MaterialTheme.typography.bodySmall,
                color = p.inkMuted,
            )
            TguiButton(
                text = "Grant Permission",
                accent = true,
                onClick = requestRunCommand,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (state.termuxInstalled && !overlayReady) {
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.border))
            Text(
                text = "OPTIONAL · ENABLE TERMUX-OPEN",
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                color = if (mandatoryReady) p.accent else p.inkMuted,
            )
            Text(
                text = "Allow Termux to \"Display over other apps\" so termux-open, termux-open-url, and am start can open Android apps from GEMUX's terminal.",
                style = MaterialTheme.typography.bodySmall,
                color = p.inkMuted,
            )
            TguiButton(
                text = "Open Termux Overlay Settings",
                accent = mandatoryReady,
                onClick = openTermuxOverlaySettings,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (state.termuxInstalled) {
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.border))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showTermuxCmd = !showTermuxCmd },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "ONE-LINE TERMUX SETUP",
                    fontFamily = JetBrainsMonoFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    color = if (state.connected) p.inkMuted else p.accent,
                )
                Text(
                    text = if (showTermuxCmd) "HIDE" else "SHOW",
                    fontFamily = JetBrainsMonoFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.5.sp,
                    color = p.inkMuted,
                )
            }
            if (showTermuxCmd) {
                Text(
                    text = "Run once inside Termux to enable external apps and install X11 + Openbox + Thunar:",
                    style = MaterialTheme.typography.bodySmall,
                    color = p.inkMuted,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(TguiCorner)
                        .background(p.surfaceSubtle)
                        .border(1.dp, p.border, TguiCorner)
                        .padding(10.dp),
                ) {
                    Text(
                        text = TERMUX_ONE_LINE_SETUP,
                        fontFamily = JetBrainsMonoFont,
                        fontSize = 10.5.sp,
                        lineHeight = 15.sp,
                        color = p.ink,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    TguiButton(
                        text = "Copy Setup",
                        icon = Icons.Outlined.ContentCopy,
                        accent = !state.connected,
                        onClick = {
                            clipboard.setText(AnnotatedString(TERMUX_ONE_LINE_SETUP))
                            state.showToast("Setup command copied")
                        },
                        modifier = Modifier.weight(1f),
                    )
                    TguiButton(
                        text = "Open Termux",
                        accent = false,
                        onClick = {
                            val launch = context.packageManager.getLaunchIntentForPackage("com.termux")
                            if (launch != null) {
                                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(launch)
                            } else {
                                state.showToast("Termux not installed")
                            }
                        },
                    )
                }
            }
        }

        if (showContinueAction && mandatoryReady) {
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.border))
            TguiButton(
                text = if (allReady) "Enter GEMUX" else "Skip Optional & Continue",
                accent = allReady,
                onClick = { state.completeSetupOnboarding() },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SetupStatusRow(
    label: String,
    ready: Boolean,
    optional: Boolean = false,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val p = LocalTguiPalette.current
    val statusColor = when {
        ready -> p.live
        optional -> p.inkMuted
        else -> p.accent
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (!ready && onAction != null) Modifier.clickable(onClick = onAction) else Modifier,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(TguiCornerTight)
                    .background(statusColor),
            )
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = label,
                    fontFamily = OutfitFont,
                    fontSize = 12.5.sp,
                    color = p.ink,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        fontFamily = OutfitFont,
                        fontSize = 11.sp,
                        color = p.inkMuted,
                    )
                }
            }
        }
        if (!ready && actionLabel != null && onAction != null) {
            Box(
                modifier = Modifier
                    .clip(TguiCornerTight)
                    .background(if (optional) p.surfaceSubtle else p.accent)
                    .border(
                        1.dp,
                        if (optional) p.borderStrong else p.accent,
                        TguiCornerTight,
                    )
                    .clickable(onClick = onAction)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = actionLabel.uppercase(),
                    fontFamily = JetBrainsMonoFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.5.sp,
                    letterSpacing = 0.5.sp,
                    color = if (optional) p.ink else p.onAccent,
                )
            }
        } else {
            val badgeText = when {
                ready -> "READY"
                optional -> "OPTIONAL"
                else -> "PENDING"
            }
            Text(
                text = badgeText,
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = 9.5.sp,
                color = statusColor,
            )
        }
    }
}
