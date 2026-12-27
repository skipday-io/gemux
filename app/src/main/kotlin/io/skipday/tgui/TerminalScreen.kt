package io.skipday.tgui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.OpenInNew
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.roundToInt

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
    var clearSelectionTick by remember { mutableIntStateOf(0) }
    var scrollToBottomTick by remember { mutableIntStateOf(0) }
    var toggleKeyboardTick by remember { mutableIntStateOf(0) }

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
            SmallTermIconBtn(Icons.Outlined.Keyboard, "Keyboard") {
                toggleKeyboardTick++
            }
            SmallTermIconBtn(Icons.Outlined.ContentPaste, "Paste") {
                clearSelectionTick++
                scrollToBottomTick++
                val clip = clipboard.getText()?.text
                if (!clip.isNullOrEmpty()) {
                    activeSession?.paste(clip)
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
                    clearSelectionTick = clearSelectionTick,
                    scrollToBottomTick = scrollToBottomTick,
                    toggleKeyboardTick = toggleKeyboardTick,
                    onFocus = { state.focusTerminalSession(activeSession.id) },
                    onOpenMoreSheet = { canvasMenuSession = activeSession },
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
                                    clearSelectionTick = clearSelectionTick,
                                    scrollToBottomTick = scrollToBottomTick,
                                    toggleKeyboardTick = toggleKeyboardTick,
                                    onFocus = { state.focusTerminalSession(sess.id) },
                                    onOpenMoreSheet = { canvasMenuSession = sess },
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

        // Reusable Braun Extra Keys Bar (long-press repeat + 3-state modifiers + DECCKM/xterm encoding)
        if (activeSession != null && state.showTerminalExtraKeys) {
            TguiExtraKeysBar(
                ctrlState = state.extraKeysCtrlState,
                altState = state.extraKeysAltState,
                onCtrlStateChange = { state.extraKeysCtrlState = it },
                onAltStateChange = { state.extraKeysAltState = it },
                onKey = { key ->
                    clearSelectionTick++
                    scrollToBottomTick++
                    activeSession.sendExtraKey(
                        key = key,
                        ctrl = state.extraKeysCtrlState.isActive,
                        alt = state.extraKeysAltState.isActive,
                    )
                },
                onKeyBurstFinished = {
                    state.consumeOneShotExtraModifiers()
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

    // Full Terminal Context Menu Bottom Sheet (opened via "More" in the floating context menu)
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
                        sess.paste(clip)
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
    clearSelectionTick: Int,
    scrollToBottomTick: Int,
    toggleKeyboardTick: Int,
    onFocus: () -> Unit,
    onOpenMoreSheet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalTguiPalette.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val tick = state.terminalRenderTick
    val borderMod = if (isGrid) {
        Modifier.border(
            width = if (isFocused) 2.dp else 0.5.dp,
            color = if (isFocused) p.accent else p.border,
        )
    } else {
        Modifier
    }

    var canvasViewRef by remember(session.id) { mutableStateOf<TerminalCanvasView?>(null) }
    var contextMenuAnchor by remember(session.id) { mutableStateOf<TerminalContextMenuAnchor?>(null) }
    var selectionActive by remember(session.id) { mutableStateOf(false) }
    var scrolledUpRows by remember(session.id) { mutableIntStateOf(0) }

    LaunchedEffect(isFocused) {
        if (!isFocused) {
            canvasViewRef?.clearSelection()
        }
    }

    LaunchedEffect(clearSelectionTick) {
        if (clearSelectionTick > 0) {
            canvasViewRef?.clearSelection()
        }
    }

    LaunchedEffect(scrollToBottomTick) {
        if (scrollToBottomTick > 0 && isFocused) {
            canvasViewRef?.scrollToBottom()
        }
    }

    LaunchedEffect(toggleKeyboardTick) {
        if (toggleKeyboardTick > 0 && isFocused) {
            canvasViewRef?.toggleSoftKeyboard()
        }
    }

    BackHandler(enabled = isFocused && (selectionActive || contextMenuAnchor != null)) {
        canvasViewRef?.clearSelection()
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
                        this.paneFocused = isFocused
                        this.onModifierConsumed = { state.consumeOneShotExtraModifiers() }
                        this.onFontSizeChanged = { sp -> state.setTerminalFont(sp) }
                        this.onTapFocus = onFocus
                        this.onContextMenuChanged = { anchor -> contextMenuAnchor = anchor }
                        this.onSelectionActiveChanged = { active -> selectionActive = active }
                        this.onScrolledUpRowsChanged = { rowsUp -> scrolledUpRows = rowsUp }
                        canvasViewRef = this
                    }
                },
                update = { view ->
                    @Suppress("UNUSED_EXPRESSION")
                    tick
                    canvasViewRef = view
                    if (view.session !== session) {
                        view.session = session
                    }
                    view.darkTheme = isDark
                    view.paneFocused = isFocused
                    view.fontSizeSp = state.terminalFontSp
                    view.ctrlArmed = if (isFocused) state.extraKeysCtrlState.isActive else false
                    view.altArmed = if (isFocused) state.extraKeysAltState.isActive else false
                    view.ctrlLocked = if (isFocused) state.extraKeysCtrlState.isLocked else false
                    view.altLocked = if (isFocused) state.extraKeysAltState.isLocked else false
                    view.onTapFocus = onFocus
                    view.onContextMenuChanged = { anchor -> contextMenuAnchor = anchor }
                    view.onSelectionActiveChanged = { active -> selectionActive = active }
                    view.onScrolledUpRowsChanged = { rowsUp -> scrolledUpRows = rowsUp }
                    view.invalidate()
                },
            )
        }

        if (scrolledUpRows > 0 && contextMenuAnchor == null) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp)
                    .shadow(elevation = 4.dp, shape = TguiCorner)
                    .clip(TguiCorner)
                    .background(p.surfaceElevated)
                    .border(1.dp, p.accent, TguiCorner)
                    .clickable { canvasViewRef?.scrollToBottom() }
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.ArrowDownward,
                    contentDescription = "Scroll to bottom",
                    modifier = Modifier.size(12.dp),
                    tint = p.accent,
                )
                Text(
                    text = "$scrolledUpRows",
                    fontFamily = JetBrainsMonoFont,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.ink,
                )
            }
        }

        contextMenuAnchor?.let { anchor ->
            val detectedUrl = remember(anchor.selectedText) { extractFirstUrl(anchor.selectedText) }
            TerminalFloatingContextMenu(
                anchor = anchor,
                compact = isGrid,
                detectedUrl = detectedUrl,
                onOpenUrl = detectedUrl?.let { url ->
                    {
                        canvasViewRef?.clearSelection()
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }.onFailure {
                            state.showToast("Cannot open URL")
                        }
                    }
                },
                onCopy = {
                    val text = canvasViewRef?.getSelectedText().orEmpty().ifEmpty { anchor.selectedText }
                    canvasViewRef?.clearSelection()
                    if (text.isNotEmpty()) {
                        clipboard.setText(AnnotatedString(text))
                        state.showToast("Copied to clipboard")
                    } else {
                        state.showToast("Nothing to copy")
                    }
                },
                onPaste = {
                    canvasViewRef?.clearSelection()
                    val clip = clipboard.getText()?.text
                    if (!clip.isNullOrEmpty()) {
                        session.paste(clip)
                    } else {
                        state.showToast("Clipboard is empty")
                    }
                },
                onMore = {
                    canvasViewRef?.clearSelection()
                    onOpenMoreSheet()
                },
            )
        }
    }
}

private val TERMINAL_URL_REGEX = Regex("""https?://[^\s<>"'\])}>]+""", RegexOption.IGNORE_CASE)

private fun extractFirstUrl(text: String): String? {
    if (text.isBlank()) return null
    val match = TERMINAL_URL_REGEX.find(text) ?: return null
    return match.value.trimEnd('.', ',', ';', ':')
}

@Composable
private fun TerminalFloatingContextMenu(
    anchor: TerminalContextMenuAnchor,
    compact: Boolean,
    detectedUrl: String?,
    onOpenUrl: (() -> Unit)?,
    onCopy: () -> Unit,
    onPaste: () -> Unit,
    onMore: () -> Unit,
) {
    val p = LocalTguiPalette.current
    val density = LocalDensity.current
    var barSize by remember { mutableStateOf(IntSize.Zero) }

    val marginPx = with(density) { 8.dp.roundToPx() }
    val gapAbovePx = with(density) { 10.dp.roundToPx() }
    val gapBelowSelectionPx = with(density) { 26.dp.roundToPx() }
    val gapBelowPointPx = with(density) { 10.dp.roundToPx() }

    val offset = remember(anchor, barSize) {
        if (barSize.width == 0 || barSize.height == 0) {
            IntOffset(marginPx, marginPx)
        } else {
            val maxX = (anchor.viewWidthPx - barSize.width - marginPx).coerceAtLeast(marginPx)
            val idealX = ((anchor.leftPx + anchor.rightPx) * 0.5f - barSize.width * 0.5f).roundToInt()
            val x = idealX.coerceIn(marginPx, maxX)

            val maxY = (anchor.viewHeightPx - barSize.height - marginPx).coerceAtLeast(marginPx)
            val aboveY = (anchor.topPx - barSize.height - gapAbovePx).roundToInt()
            val belowGap = if (anchor.hasSelection) gapBelowSelectionPx else gapBelowPointPx
            val belowY = (anchor.bottomPx + belowGap).roundToInt()

            val y = when {
                aboveY >= marginPx -> aboveY
                belowY <= maxY -> belowY
                else -> marginPx
            }.coerceIn(marginPx, maxY)
            IntOffset(x, y)
        }
    }

    val dividerHeight = if (compact) 20.dp else 22.dp

    Row(
        modifier = Modifier
            .offset { offset }
            .onSizeChanged { barSize = it }
            .alpha(if (barSize.width > 0) 1f else 0f)
            .shadow(elevation = 8.dp, shape = TguiCorner)
            .clip(TguiCorner)
            .background(p.surfaceElevated)
            .border(1.dp, p.borderStrong, TguiCorner),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (anchor.hasSelection) {
            FloatingContextAction(
                icon = Icons.Outlined.ContentCopy,
                label = "Copy",
                accent = true,
                compact = compact,
                onClick = onCopy,
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(dividerHeight)
                    .background(p.border),
            )
            if (detectedUrl != null && onOpenUrl != null) {
                FloatingContextAction(
                    icon = Icons.Outlined.OpenInNew,
                    label = "Open",
                    accent = true,
                    compact = compact,
                    onClick = onOpenUrl,
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(dividerHeight)
                        .background(p.border),
                )
            }
        }
        FloatingContextAction(
            icon = Icons.Outlined.ContentPaste,
            label = "Paste",
            accent = false,
            compact = compact,
            onClick = onPaste,
        )
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(dividerHeight)
                .background(p.border),
        )
        FloatingContextAction(
            icon = Icons.Outlined.MoreHoriz,
            label = "More",
            accent = false,
            compact = compact,
            onClick = onMore,
        )
    }
}

@Composable
private fun FloatingContextAction(
    icon: ImageVector,
    label: String,
    accent: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
) {
    val p = LocalTguiPalette.current
    Row(
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(
                horizontal = if (compact) 8.dp else 11.dp,
                vertical = if (compact) 7.dp else 9.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 5.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            modifier = Modifier.size(if (compact) 12.dp else 14.dp),
            tint = if (accent) p.accent else p.ink,
        )
        Text(
            text = label.uppercase(),
            fontFamily = JetBrainsMonoFont,
            fontSize = if (compact) 9.5.sp else 10.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
            color = p.ink,
            maxLines = 1,
        )
    }
}

@Composable
private fun SmallTermIconBtn(
    icon: ImageVector,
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
