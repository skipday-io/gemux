package io.skipday.tgui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Backspace
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.CropSquare
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.TextDecrease
import androidx.compose.material.icons.outlined.TextIncrease
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TerminalTab(state: TguiState) {
    val isDark = LocalIsDarkTheme.current
    val p = LocalTguiPalette.current
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current

    var showLayoutSheet by remember { mutableStateOf(false) }
    var tabMenuSession by remember { mutableStateOf<TguiTerminalSession?>(null) }
    var canvasMenuSession by remember { mutableStateOf<TguiTerminalSession?>(null) }

    // Auto-open first terminal session once connected
    LaunchedEffect(state.connected, state.terminalSessions.size) {
        if (state.connected && state.terminalSessions.isEmpty() && !state.openingTerminal) {
            state.openNewTerminal(state.currentDir.ifEmpty { state.status.home })
        }
    }

    val activeSession = state.activeTerminalSession()

    Column(
        modifier = Modifier.fillMaxSize(),
    ) {
        // Session tab bar (no X button — long-press any tab for Clear / Kill / Wakelock)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(p.surface)
                .border(0.5.dp, p.border)
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                state.terminalSessions.forEach { sess ->
                    val isActive = sess.id == activeSession?.id
                    Row(
                        modifier = Modifier
                            .clip(TguiCornerTight)
                            .background(if (isActive) p.ink else p.surfaceSubtle)
                            .border(
                                1.dp,
                                if (isActive) p.accent else p.border,
                                TguiCornerTight,
                            )
                            .combinedClickable(
                                onClick = { state.focusTerminalSession(sess.id) },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    tabMenuSession = sess
                                },
                            )
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (isActive) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .background(p.accent),
                            )
                        }
                        Text(
                            text = sess.title.ifBlank { sess.shellName },
                            fontFamily = JetBrainsMonoFont,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isActive) p.bg else p.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // Add tab button
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(TguiCornerTight)
                        .background(p.surfaceSubtle)
                        .border(1.dp, p.border, TguiCornerTight)
                        .clickable(enabled = state.connected) {
                            state.openNewTerminal(state.currentDir.ifEmpty { state.status.home })
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.Add,
                        contentDescription = "New terminal",
                        modifier = Modifier.size(15.dp),
                        tint = p.ink,
                    )
                }
            }

            // View style button: Individual / Grid 1-Col / Grid 2-Col
            val layoutIcon = when (state.terminalLayoutMode) {
                TerminalLayoutMode.INDIVIDUAL -> Icons.Outlined.CropSquare
                TerminalLayoutMode.GRID_1_COL -> Icons.Outlined.ViewAgenda
                TerminalLayoutMode.GRID_2_COL -> Icons.Outlined.GridView
            }
            SmallTermIconBtn(
                icon = layoutIcon,
                desc = "View style",
                active = state.terminalLayoutMode != TerminalLayoutMode.INDIVIDUAL,
            ) {
                showLayoutSheet = true
            }

            // Font - / + and Paste
            SmallTermIconBtn(Icons.Outlined.TextDecrease, "Smaller") {
                state.setTerminalFont(state.terminalFontSp - 1f)
            }
            SmallTermIconBtn(Icons.Outlined.TextIncrease, "Larger") {
                state.setTerminalFont(state.terminalFontSp + 1f)
            }
            SmallTermIconBtn(Icons.Outlined.ContentPaste, "Paste") {
                val clip = clipboard.getText()?.text
                if (!clip.isNullOrEmpty()) {
                    activeSession?.sendText(clip)
                }
            }
        }

        // Terminal canvas area: Individual or Borderless Grid (1-col / 2-col)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds(),
        ) {
            if (!state.connected) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "Connect Termux session to open terminal",
                        style = MaterialTheme.typography.bodySmall,
                        color = p.inkMuted,
                    )
                }
            } else if (activeSession == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    TguiButton(
                        text = "New Terminal",
                        onClick = { state.openNewTerminal(state.status.home) },
                        accent = true,
                    )
                }
            } else if (state.terminalLayoutMode == TerminalLayoutMode.INDIVIDUAL) {
                TerminalPane(
                    session = activeSession,
                    state = state,
                    isDark = isDark,
                    isGrid = false,
                    isFocused = true,
                    onFocus = { state.focusTerminalSession(activeSession.id) },
                    onLongPress = { canvasMenuSession = activeSession },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                val columns = if (state.terminalLayoutMode == TerminalLayoutMode.GRID_2_COL) 2 else 1
                val rows = state.terminalSessions.chunked(columns)
                val scrollable = rows.size > 2
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    rows.forEach { rowSessions ->
                        val rowMod = if (scrollable) {
                            Modifier.fillMaxWidth().height(230.dp)
                        } else {
                            Modifier.fillMaxWidth().weight(1f)
                        }
                        Row(
                            modifier = rowMod,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            rowSessions.forEach { sess ->
                                val isFocused = sess.id == activeSession.id
                                TerminalPane(
                                    session = sess,
                                    state = state,
                                    isDark = isDark,
                                    isGrid = true,
                                    isFocused = isFocused,
                                    onFocus = { state.focusTerminalSession(sess.id) },
                                    onLongPress = { canvasMenuSession = sess },
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                )
                            }
                            if (rowSessions.size < columns) {
                                Spacer(modifier = Modifier.weight((columns - rowSessions.size).toFloat()))
                            }
                        }
                    }
                }
            }
        }

        // Reusable Braun Extra Keys Bar
        if (activeSession != null && state.showTerminalExtraKeys) {
            TguiExtraKeysBar(
                ctrlArmed = state.extraKeysCtrlArmed,
                altArmed = state.extraKeysAltArmed,
                onToggleCtrl = { state.extraKeysCtrlArmed = !state.extraKeysCtrlArmed },
                onToggleAlt = { state.extraKeysAltArmed = !state.extraKeysAltArmed },
                onKey = { key ->
                    val bytes = key.terminalByte
                    val txt = key.terminalText
                    when {
                        bytes != null -> activeSession.sendBytes(byteArrayOf(bytes))
                        txt != null -> activeSession.sendText(txt)
                    }
                    if (!key.isModifier && (state.extraKeysCtrlArmed || state.extraKeysAltArmed)) {
                        state.extraKeysCtrlArmed = false
                        state.extraKeysAltArmed = false
                    }
                },
            )
        }
    }

    // Terminal View Style sheet
    if (showLayoutSheet) {
        TguiActionSheet(
            title = "Terminal View",
            subtitle = "Choose how terminal sessions are arranged",
            onDismiss = { showLayoutSheet = false },
        ) {
            TguiActionRow(
                icon = Icons.Outlined.CropSquare,
                label = "Individual",
                accent = state.terminalLayoutMode == TerminalLayoutMode.INDIVIDUAL,
                trailing = if (state.terminalLayoutMode == TerminalLayoutMode.INDIVIDUAL) "ACTIVE" else null,
                onClick = {
                    showLayoutSheet = false
                    state.setTerminalLayout(TerminalLayoutMode.INDIVIDUAL)
                },
            )
            TguiActionRow(
                icon = Icons.Outlined.ViewAgenda,
                label = "Grid · 1 Column",
                accent = state.terminalLayoutMode == TerminalLayoutMode.GRID_1_COL,
                trailing = if (state.terminalLayoutMode == TerminalLayoutMode.GRID_1_COL) "ACTIVE" else null,
                onClick = {
                    showLayoutSheet = false
                    state.setTerminalLayout(TerminalLayoutMode.GRID_1_COL)
                },
            )
            TguiActionRow(
                icon = Icons.Outlined.GridView,
                label = "Grid · 2 Columns",
                accent = state.terminalLayoutMode == TerminalLayoutMode.GRID_2_COL,
                trailing = if (state.terminalLayoutMode == TerminalLayoutMode.GRID_2_COL) "ACTIVE" else null,
                onClick = {
                    showLayoutSheet = false
                    state.setTerminalLayout(TerminalLayoutMode.GRID_2_COL)
                },
            )
        }
    }

    // Long-press Tab Context Menu (Clear / Wakelock / Kill)
    tabMenuSession?.let { sess ->
        TguiActionSheet(
            title = sess.title.ifBlank { sess.shellName },
            subtitle = "PID ${sess.pid} · ${sess.initialCwd}",
            onDismiss = { tabMenuSession = null },
        ) {
            TguiActionRow(
                icon = Icons.Outlined.Backspace,
                label = "Clear terminal",
                trailing = "^L",
                onClick = {
                    tabMenuSession = null
                    sess.sendBytes(byteArrayOf(0x0c))
                },
            )
            TguiActionRow(
                icon = Icons.Outlined.Bolt,
                label = if (state.wakeLockHeld) "Deactivate wakelock" else "Activate wakelock",
                accent = state.wakeLockHeld,
                trailing = if (state.wakeLockHeld) "ACTIVE" else "OFF",
                onClick = {
                    tabMenuSession = null
                    state.toggleWakeLock()
                },
            )
            TguiActionRow(
                icon = Icons.Outlined.Close,
                label = "Kill terminal",
                danger = true,
                onClick = {
                    tabMenuSession = null
                    state.closeTerminalSession(sess.id)
                },
            )
        }
    }

    // Long-press Canvas Context Menu (Termux actions)
    canvasMenuSession?.let { sess ->
        TguiActionSheet(
            title = sess.title.ifBlank { sess.shellName },
            subtitle = "PID ${sess.pid} · ${sess.initialCwd}",
            onDismiss = { canvasMenuSession = null },
        ) {
            TguiActionRow(
                icon = Icons.Outlined.ContentPaste,
                label = "Paste",
                onClick = {
                    canvasMenuSession = null
                    val clip = clipboard.getText()?.text
                    if (!clip.isNullOrEmpty()) {
                        sess.sendText(clip)
                    } else {
                        state.showToast("Clipboard is empty")
                    }
                },
            )
            TguiActionRow(
                icon = Icons.Outlined.ContentCopy,
                label = "Copy visible output",
                onClick = {
                    canvasMenuSession = null
                    val text = sess.getVisibleText()
                    if (text.isNotBlank()) {
                        clipboard.setText(AnnotatedString(text))
                        state.showToast("Copied terminal output")
                    } else {
                        state.showToast("Nothing to copy")
                    }
                },
            )
            TguiActionRow(
                icon = Icons.Outlined.Cancel,
                label = "Send Ctrl+C",
                trailing = "^C",
                onClick = {
                    canvasMenuSession = null
                    sess.sendBytes(byteArrayOf(0x03))
                },
            )
            TguiActionRow(
                icon = Icons.Outlined.Backspace,
                label = "Clear terminal",
                trailing = "^L",
                onClick = {
                    canvasMenuSession = null
                    sess.sendBytes(byteArrayOf(0x0c))
                },
            )
            TguiActionRow(
                icon = Icons.Outlined.Refresh,
                label = "Reset terminal",
                onClick = {
                    canvasMenuSession = null
                    sess.resetTerminal()
                    state.showToast("Terminal reset")
                },
            )
            TguiActionRow(
                icon = Icons.Outlined.Bolt,
                label = if (state.wakeLockHeld) "Deactivate wakelock" else "Activate wakelock",
                accent = state.wakeLockHeld,
                trailing = if (state.wakeLockHeld) "ACTIVE" else "OFF",
                onClick = {
                    canvasMenuSession = null
                    state.toggleWakeLock()
                },
            )
            TguiActionRow(
                icon = Icons.Outlined.Add,
                label = "New session",
                onClick = {
                    canvasMenuSession = null
                    state.openNewTerminal(state.currentDir.ifEmpty { state.status.home })
                },
            )
            TguiActionRow(
                icon = Icons.Outlined.Keyboard,
                label = "Extra keys bar",
                trailing = if (state.showTerminalExtraKeys) "ON" else "OFF",
                onClick = {
                    canvasMenuSession = null
                    state.toggleTerminalExtraKeys()
                },
            )
            TguiActionRow(
                icon = Icons.Outlined.GridView,
                label = "View style",
                trailing = state.terminalLayoutMode.label,
                onClick = {
                    canvasMenuSession = null
                    showLayoutSheet = true
                },
            )
            TguiActionRow(
                icon = Icons.Outlined.TextIncrease,
                label = "Increase font size",
                trailing = "${state.terminalFontSp.toInt()}sp",
                onClick = {
                    state.setTerminalFont(state.terminalFontSp + 1f)
                },
            )
            TguiActionRow(
                icon = Icons.Outlined.TextDecrease,
                label = "Decrease font size",
                trailing = "${state.terminalFontSp.toInt()}sp",
                onClick = {
                    state.setTerminalFont(state.terminalFontSp - 1f)
                },
            )
            TguiActionRow(
                icon = Icons.Outlined.Close,
                label = "Kill terminal",
                danger = true,
                onClick = {
                    canvasMenuSession = null
                    state.closeTerminalSession(sess.id)
                },
            )
        }
    }
}

@Composable
private fun TerminalPane(
    session: TguiTerminalSession,
    state: TguiState,
    isDark: Boolean,
    isGrid: Boolean,
    isFocused: Boolean,
    onFocus: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalTguiPalette.current
    val tick = state.terminalRenderTick
    val borderMod = if (isGrid) {
        Modifier.border(
            width = if (isFocused) 2.dp else 0.5.dp,
            color = if (isFocused) p.accent else p.border,
        )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .then(borderMod)
            .clipToBounds(),
    ) {
        key(session.id) {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds(),
                factory = { ctx ->
                    TerminalCanvasView(ctx).apply {
                        setPadding(10, 6, 10, 6)
                        this.session = session
                        this.darkTheme = isDark
                        this.fontSizeSp = state.terminalFontSp
                        this.onModifierConsumed = {
                            state.extraKeysCtrlArmed = false
                            state.extraKeysAltArmed = false
                        }
                        this.onFontSizeChanged = { sp -> state.setTerminalFont(sp) }
                        this.onTapFocus = onFocus
                        this.onLongPress = onLongPress
                    }
                },
                update = { view ->
                    @Suppress("UNUSED_EXPRESSION")
                    tick
                    if (view.session !== session) {
                        view.session = session
                    }
                    view.darkTheme = isDark
                    view.fontSizeSp = state.terminalFontSp
                    view.ctrlArmed = if (isFocused) state.extraKeysCtrlArmed else false
                    view.altArmed = if (isFocused) state.extraKeysAltArmed else false
                    view.onTapFocus = onFocus
                    view.onLongPress = onLongPress
                    view.invalidate()
                },
            )
        }
    }
}

@Composable
private fun SmallTermIconBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val p = LocalTguiPalette.current
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(TguiCornerTight)
            .background(if (active) p.accent else p.surfaceSubtle)
            .border(1.dp, if (active) p.accent else p.border, TguiCornerTight)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = desc,
            modifier = Modifier.size(14.dp),
            tint = if (active) p.onAccent else p.ink,
        )
    }
}
