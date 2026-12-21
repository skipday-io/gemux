package io.skipday.tgui

import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.ui.platform.LocalClipboardManager
import java.text.SimpleDateFormat
import java.util.Date

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.SurfaceTexture
import android.graphics.pdf.PdfRenderer
import android.media.MediaPlayer
import android.os.ParcelFileDescriptor
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.automirrored.outlined.WrapText
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale

enum class PreviewKind(val badge: String, val color: Color) {
    ZCRYPT("ZCRYPT", Color(0xFFF59E0B)),
    IMAGE("IMG", Color(0xFF38BDF8)),
    PDF("PDF", Color(0xFFF87171)),
    AUDIO("AUD", Color(0xFFC084FC)),
    VIDEO("VID", Color(0xFFFB923C)),
    ARCHIVE("ZIP", Color(0xFFFACC15)),
    MARKDOWN("MD", Color(0xFF22C55E)),
    CODE("CODE", Color(0xFF60A5FA)),
    BINARY("BIN", Color(0xFF94A3B8)),
}

private val IMAGE_EXTS = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic")
private val AUDIO_EXTS = setOf("mp3", "wav", "ogg", "flac", "m4a", "aac", "opus")
private val VIDEO_EXTS = setOf("mp4", "webm", "mkv", "mov", "3gp", "m4v", "avi", "ts")
private val ARCHIVE_EXTS = setOf("zip", "jar", "apk", "tar", "gz", "tgz", "xz", "bz2")
private val MARKDOWN_EXTS = setOf("md", "markdown")
private val CODE_EXTS = setOf(
    "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "json", "xml", "html", "htm", "css", "scss",
    "yaml", "yml", "toml", "sh", "bash", "zsh", "fish", "c", "h", "cpp", "hpp", "cc", "rs", "go",
    "sql", "gradle", "properties", "conf", "ini", "cfg", "env", "log", "txt", "csv", "tsv",
    "dockerfile", "makefile", "gitignore", "editorconfig", "aidl", "cmake", "lua", "rb", "php", "swift",
)

fun classifyFile(entry: FileEntry): PreviewKind {
    if (entry.isZcrypt) return PreviewKind.ZCRYPT
    val ext = entry.ext.lowercase(Locale.ROOT)
    val lowerName = entry.name.lowercase(Locale.ROOT)
    return when {
        ext in IMAGE_EXTS -> PreviewKind.IMAGE
        ext == "pdf" -> PreviewKind.PDF
        ext in AUDIO_EXTS -> PreviewKind.AUDIO
        ext in VIDEO_EXTS -> PreviewKind.VIDEO
        ext in ARCHIVE_EXTS || lowerName.endsWith(".tar.gz") || lowerName.endsWith(".tar.xz") || lowerName.endsWith(".tar.bz2") -> PreviewKind.ARCHIVE
        ext in MARKDOWN_EXTS -> PreviewKind.MARKDOWN
        ext in CODE_EXTS || lowerName in setOf("makefile", "dockerfile", "readme", "license", "cmakelists.txt", ".bashrc", ".zshrc", ".profile") -> PreviewKind.CODE
        entry.size == 0L -> PreviewKind.CODE
        else -> PreviewKind.BINARY
    }
}

/**
 * Custom zoom & pan gesture that plays nicely with HorizontalPager:
 * - When scale <= 1.02f and only 1 finger is down, events are NOT consumed,
 *   so HorizontalPager smoothly drags and peeks/reveals the adjacent page!
 * - When 2+ fingers pinch OR scale > 1.02f, events ARE consumed for smooth zoom & pan.
 */
private fun Modifier.zoomPanWithinPager(
    key: Any,
    scaleProvider: () -> Float,
    onTransform: (zoom: Float, pan: Offset) -> Unit,
): Modifier = this.pointerInput(key) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        do {
            val event = awaitPointerEvent()
            val pressedCount = event.changes.count { it.pressed }
            val currentScale = scaleProvider()
            if (pressedCount >= 2 || currentScale > 1.02f) {
                val zoom = event.calculateZoom()
                val pan = event.calculatePan()
                if (zoom != 1f || pan != Offset.Zero) {
                    onTransform(zoom, pan)
                    event.changes.forEach { ch ->
                        if (ch.positionChanged()) ch.consume()
                    }
                }
            }
        } while (event.changes.any { it.pressed })
    }
}

@Composable
fun FullScreenFilePreview(
    entry: FileEntry,
    state: TguiState,
    onClose: () -> Unit,
) {
    val siblings = remember(state.previewSiblings, entry.path) {
        val list = state.previewSiblings
        if (list.isNotEmpty() && list.any { it.path == entry.path }) list else listOf(entry)
    }
    val initialPage = remember(siblings) {
        siblings.indexOfFirst { it.path == entry.path }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { siblings.size })
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var currentPageZoomed by remember { mutableStateOf(false) }
    var peekOverrides by remember { mutableStateOf<Map<String, FileEntry>>(emptyMap()) }
    var contextMenuTarget by remember { mutableStateOf<Pair<FileEntry, Boolean>?>(null) }
    var renameTarget by remember { mutableStateOf<FileEntry?>(null) }
    var deleteTarget by remember { mutableStateOf<FileEntry?>(null) }
    var infoTarget by remember { mutableStateOf<FileEntry?>(null) }
    var zcryptTarget by remember { mutableStateOf<Pair<FileEntry, Boolean>?>(null) }

    // Wipe any ephemeral peek files when preview closes
    DisposableEffect(Unit) {
        onDispose {
            if (peekOverrides.isNotEmpty()) {
                state.wipePeek()
            }
        }
    }

    // Keep state.previewEntry synced & wipe ephemeral peek when swiping away
    LaunchedEffect(pagerState.currentPage, siblings) {
        val current = siblings.getOrNull(pagerState.currentPage)
        if (current != null && state.previewEntry?.path != current.path) {
            state.previewEntry = current
        }
        val stale = peekOverrides.filterKeys { it != current?.path }
        if (stale.isNotEmpty()) {
            stale.values.forEach { state.wipePeek(it.path) }
            peekOverrides = peekOverrides - stale.keys
        }
    }

    // Reset zoom lock whenever we settle on a new page
    LaunchedEffect(pagerState.settledPage) {
        currentPageZoomed = false
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !currentPageZoomed,
            beyondViewportPageCount = 1,
            pageSpacing = 12.dp,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) { page ->
            val rawEntry = siblings[page]
            val peekEntry = peekOverrides[rawEntry.path]
            val isPeeked = peekEntry != null
            val pageEntry = peekEntry ?: rawEntry
            val kind = remember(pageEntry.path, pageEntry.isZcrypt) { classifyFile(pageEntry) }
            val isActivePage = pagerState.currentPage == page
            val onNavigateDelta: (Int) -> Unit = { delta ->
                val target = (page + delta).coerceIn(0, siblings.lastIndex)
                if (target != page) {
                    scope.launch { pagerState.animateScrollToPage(target) }
                }
            }
            val onZoomChanged: (Boolean) -> Unit = { zoomed ->
                if (pagerState.currentPage == page) {
                    currentPageZoomed = zoomed
                }
            }
            val onLongPressEntry: () -> Unit = {
                contextMenuTarget = (if (isPeeked) pageEntry else rawEntry) to isPeeked
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(rawEntry.path, isPeeked) {
                        detectTapGestures(onLongPress = { onLongPressEntry() })
                    },
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    when (kind) {
                        PreviewKind.ZCRYPT -> ZcryptPreviewBody(
                            entry = pageEntry,
                            pageIndex = page,
                            pageCount = siblings.size,
                            state = state,
                            onClose = onClose,
                            onNavigateDelta = onNavigateDelta,
                            onPeekSuccess = { peekRes ->
                                peekOverrides = peekOverrides + (
                                    rawEntry.path to rawEntry.copy(
                                        name = peekRes.originalName,
                                        path = peekRes.peekPath,
                                        size = peekRes.size,
                                        isZcrypt = false,
                                    )
                                )
                            },
                        )
                        PreviewKind.IMAGE -> ImagePreviewBody(pageEntry, page, siblings.size, state, onClose, onNavigateDelta, onZoomChanged, onLongPressEntry)
                        PreviewKind.PDF -> PdfPreviewBody(pageEntry, page, siblings.size, state, onClose, onNavigateDelta)
                        PreviewKind.AUDIO -> AudioPreviewBody(pageEntry, page, siblings.size, isActivePage, state, onClose, onNavigateDelta)
                        PreviewKind.VIDEO -> VideoPreviewBody(pageEntry, page, siblings.size, isActivePage, state, onClose, onNavigateDelta, onZoomChanged, onLongPressEntry)
                        PreviewKind.ARCHIVE -> ArchivePreviewBody(pageEntry, page, siblings.size, state, onClose, onNavigateDelta)
                        PreviewKind.MARKDOWN -> CodeOrMarkdownPreviewBody(pageEntry, page, siblings.size, state, isMarkdown = true, onClose = onClose, onNavigateDelta = onNavigateDelta)
                        PreviewKind.CODE -> CodeOrMarkdownPreviewBody(pageEntry, page, siblings.size, state, isMarkdown = false, onClose = onClose, onNavigateDelta = onNavigateDelta)
                        PreviewKind.BINARY -> BinaryPreviewBody(pageEntry, page, siblings.size, state, onClose, onNavigateDelta)
                    }
                }

                // Floating ephemeral-peek badge with instant wipe button
                if (isPeeked) {
                    val pal = LocalTguiPalette.current
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 14.dp)
                            .clip(TguiCorner)
                            .background(pal.surface.copy(alpha = 0.92f))
                            .border(1.dp, pal.accent, TguiCorner)
                            .clickable {
                                state.wipePeek(pageEntry.path)
                                peekOverrides = peekOverrides - rawEntry.path
                                state.showToast("Ephemeral peek wiped")
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Outlined.Lock, contentDescription = null, tint = pal.accent, modifier = Modifier.size(13.dp))
                        Text(
                            text = "PEEK · EPHEMERAL · TAP TO WIPE",
                            fontFamily = JetBrainsMonoFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 9.5.sp,
                            letterSpacing = 0.7.sp,
                            color = pal.accent,
                        )
                    }
                }
            }
        }
    }

    // Long-press context menu
    contextMenuTarget?.let { (target, isPeeked) ->
        TguiActionSheet(
            title = target.name,
            subtitle = if (isPeeked) "EPHEMERAL PEEK · ORIGINAL STAYS ENCRYPTED" else target.path,
            onDismiss = { contextMenuTarget = null },
        ) {
            TguiActionRow(
                icon = Icons.Outlined.Info,
                label = "Properties & Info",
                onClick = {
                    contextMenuTarget = null
                    infoTarget = target
                },
            )
            TguiActionRow(
                icon = Icons.Outlined.ContentCopy,
                label = "Copy Path",
                onClick = {
                    contextMenuTarget = null
                    clipboard.setText(AnnotatedString(target.path))
                    state.showToast("Path copied")
                },
            )
            if (!isPeeked) {
                TguiActionRow(
                    icon = Icons.Outlined.DriveFileRenameOutline,
                    label = "Rename",
                    onClick = {
                        contextMenuTarget = null
                        renameTarget = target
                    },
                )
                TguiActionRow(
                    icon = if (target.isZcrypt) Icons.Outlined.LockOpen else Icons.Outlined.Lock,
                    label = if (target.isZcrypt) "Decrypt with zcrypt" else "Encrypt with zcrypt",
                    accent = true,
                    onClick = {
                        contextMenuTarget = null
                        zcryptTarget = target to !target.isZcrypt
                    },
                )
                TguiActionRow(
                    icon = Icons.Outlined.FolderOpen,
                    label = "Open Folder in Thunar",
                    onClick = {
                        contextMenuTarget = null
                        val parent = target.path.substringBeforeLast('/', state.currentDir)
                        state.openDirInThunar(parent)
                        onClose()
                    },
                )
                TguiActionRow(
                    icon = Icons.Outlined.Delete,
                    label = "Delete File",
                    danger = true,
                    onClick = {
                        contextMenuTarget = null
                        deleteTarget = target
                    },
                )
            } else {
                TguiActionRow(
                    icon = Icons.Outlined.Lock,
                    label = "Wipe Ephemeral Peek Now",
                    accent = true,
                    onClick = {
                        contextMenuTarget = null
                        state.wipePeek(target.path)
                        peekOverrides = peekOverrides.filterValues { it.path != target.path }
                        state.showToast("Ephemeral peek wiped")
                    },
                )
            }
        }
    }

    renameTarget?.let { target ->
        NameInputDialog(
            title = "Rename File",
            initial = target.name,
            placeholder = "New filename",
            confirmLabel = "Rename",
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                renameTarget = null
                state.renameEntry(target, newName)
                onClose()
            },
        )
    }

    deleteTarget?.let { target ->
        TguiDialog(
            title = "Delete ${target.name}",
            onDismiss = { deleteTarget = null },
            confirmText = "Delete",
            danger = true,
            onConfirm = {
                deleteTarget = null
                state.deleteEntry(target)
                onClose()
            },
        ) {
            Text(
                text = "This permanently deletes ${target.name} from Termux.",
                fontFamily = OutfitFont,
                fontSize = 13.sp,
                color = LocalTguiPalette.current.inkMuted,
            )
        }
    }

    infoTarget?.let { target ->
        val pal = LocalTguiPalette.current
        val df = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT) }
        TguiDialog(
            title = target.name,
            onDismiss = { infoTarget = null },
            confirmText = "Copy Path",
            dismissText = "Close",
            onConfirm = {
                clipboard.setText(AnnotatedString(target.path))
                state.showToast("Path copied")
                infoTarget = null
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("PATH", fontFamily = JetBrainsMonoFont, fontSize = 9.5.sp, color = pal.inkMuted)
                Text(target.path, fontFamily = JetBrainsMonoFont, fontSize = 11.sp, color = pal.ink)
                Text("TYPE · ${classifyFile(target).name}", fontFamily = JetBrainsMonoFont, fontSize = 10.5.sp, color = pal.inkMuted)
                Text("SIZE · ${formatBytes(target.size)} (${target.size} B)", fontFamily = JetBrainsMonoFont, fontSize = 10.5.sp, color = pal.inkMuted)
                Text("MODIFIED · ${df.format(Date(target.modified))}", fontFamily = JetBrainsMonoFont, fontSize = 10.5.sp, color = pal.inkMuted)
            }
        }
    }

    zcryptTarget?.let { (target, encrypt) ->
        ZcryptPasswordDialog(
            encrypt = encrypt,
            targetLabel = target.name,
            onDismiss = { zcryptTarget = null },
            onConfirm = { password, autoReencrypt ->
                zcryptTarget = null
                if (encrypt) {
                    state.zcryptEncrypt(listOf(target.path), password) { res ->
                        if (res != null && res.processed > 0) onClose()
                    }
                } else {
                    state.zcryptDecrypt(listOf(target.path), password, autoReencryptOnExit = autoReencrypt) { res ->
                        if (res != null && res.processed > 0) onClose()
                    }
                }
            },
        )
    }
}

@Composable
private fun PreviewTopBar(
    title: String,
    subtitle: String,
    kind: PreviewKind,
    pageIndex: Int,
    pageCount: Int,
    onClose: () -> Unit,
    onNavigateDelta: (Int) -> Unit,
    actions: @Composable () -> Unit = {},
) {
    val hasPrev = pageIndex > 0
    val hasNext = pageIndex < pageCount - 1

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .border(0.5.dp, MaterialTheme.colorScheme.outline)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", modifier = Modifier.size(19.dp))
        }
        Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(kind.color.copy(alpha = 0.16f))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = kind.badge,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                        color = kind.color,
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            Text(
                text = buildString {
                    if (pageCount > 1) {
                        append("${pageIndex + 1}/$pageCount • ")
                    }
                    append(subtitle)
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            actions()
            if (pageCount > 1) {
                IconButton(
                    enabled = hasPrev,
                    onClick = { onNavigateDelta(-1) },
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                        contentDescription = "Previous file",
                        modifier = Modifier.size(20.dp),
                        tint = if (hasPrev) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                    )
                }
                IconButton(
                    enabled = hasNext,
                    onClick = { onNavigateDelta(1) },
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = "Next file",
                        modifier = Modifier.size(20.dp),
                        tint = if (hasNext) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                    )
                }
            }
        }
    }
}

// ---- ZCRYPT ENCRYPTED FILE PREVIEW ----

@Composable
private fun ColumnScope.ZcryptPreviewBody(
    entry: FileEntry,
    pageIndex: Int,
    pageCount: Int,
    state: TguiState,
    onClose: () -> Unit,
    onNavigateDelta: (Int) -> Unit,
    onPeekSuccess: (ZcryptPeekResult) -> Unit,
) {
    val pal = LocalTguiPalette.current
    val scope = rememberCoroutineScope()
    var password by remember(entry.path) { mutableStateOf("") }
    var autoReencrypt by remember(entry.path) { mutableStateOf(true) }
    var peekLoading by remember(entry.path) { mutableStateOf(false) }
    var peekError by remember(entry.path) { mutableStateOf<String?>(null) }

    fun triggerPeek() {
        if (password.isEmpty() || peekLoading || state.zcryptBusy) return
        peekLoading = true
        peekError = null
        scope.launch {
            state.zcryptPeek(entry.path, password)
                .onSuccess { res ->
                    peekLoading = false
                    onPeekSuccess(res)
                }
                .onFailure { err ->
                    peekLoading = false
                    peekError = err.message ?: "Wrong password or corrupt file"
                }
        }
    }

    PreviewTopBar(
        title = entry.name,
        subtitle = "ZCRYPT v1 • ${formatBytes(entry.size)}",
        kind = PreviewKind.ZCRYPT,
        pageIndex = pageIndex,
        pageCount = pageCount,
        onClose = onClose,
        onNavigateDelta = onNavigateDelta,
    )

    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        TguiSectionCard(
            title = "ZCRYPT V1 · ENCRYPTED CONTAINER",
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(TguiCorner)
                        .background(pal.accent.copy(alpha = 0.14f))
                        .border(1.dp, pal.accent.copy(alpha = 0.45f), TguiCorner),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(19.dp), tint = pal.accent)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AES-256-GCM + scrypt",
                        fontFamily = OutfitFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = pal.ink,
                    )
                    Text(
                        text = "Peek views privately without touching the encrypted file on disk.",
                        fontFamily = OutfitFont,
                        fontSize = 11.5.sp,
                        color = pal.inkMuted,
                    )
                }
            }

            TguiTextField(
                value = password,
                onValueChange = {
                    password = it
                    peekError = null
                },
                label = "Passphrase",
                placeholder = "Enter zcrypt password",
                isPassword = true,
                onImeAction = { triggerPeek() },
            )

            if (!peekError.isNullOrBlank()) {
                Text(
                    text = peekError!!.uppercase(),
                    fontFamily = JetBrainsMonoFont,
                    fontSize = 10.sp,
                    color = pal.danger,
                )
            }

            TguiButton(
                text = if (peekLoading) "Decrypting Peek…" else "Peek (Ephemeral)",
                icon = Icons.Outlined.Visibility,
                onClick = { triggerPeek() },
                accent = true,
                enabled = password.isNotEmpty() && !peekLoading && !state.zcryptBusy,
                loading = peekLoading,
                modifier = Modifier.fillMaxWidth(),
            )

            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(pal.border))

            TguiCheckbox(
                checked = autoReencrypt,
                onCheckedChange = { autoReencrypt = it },
                label = "Auto-re-encrypt on exit",
                subtitle = "Applies to Decrypt In Place · re-locks on background/screen off",
            )

            TguiButton(
                text = if (state.zcryptBusy) "Decrypting…" else "Decrypt In Place",
                icon = Icons.Outlined.LockOpen,
                onClick = {
                    state.zcryptDecrypt(listOf(entry.path), password, autoReencryptOnExit = autoReencrypt) { res ->
                        if (res != null && res.processed > 0) {
                            onClose()
                        }
                    }
                },
                accent = false,
                enabled = password.isNotEmpty() && !peekLoading && !state.zcryptBusy,
                loading = state.zcryptBusy,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

// ---- CODE / TEXT / MARKDOWN VIEWER & EDITOR ----

@Composable
private fun ColumnScope.CodeOrMarkdownPreviewBody(
    entry: FileEntry,
    pageIndex: Int,
    pageCount: Int,
    state: TguiState,
    isMarkdown: Boolean,
    onClose: () -> Unit,
    onNavigateDelta: (Int) -> Unit,
) {
    val isDark = LocalIsDarkTheme.current
    val scope = rememberCoroutineScope()
    var loading by remember(entry.path) { mutableStateOf(true) }
    var error by remember(entry.path) { mutableStateOf<String?>(null) }
    var originalText by remember(entry.path) { mutableStateOf("") }
    var editText by remember(entry.path) { mutableStateOf("") }
    var truncated by remember(entry.path) { mutableStateOf(false) }
    val writable = entry.writable
    var editMode by remember(entry.path) { mutableStateOf(false) }
    var renderMarkdown by remember(entry.path) { mutableStateOf(isMarkdown) }
    var wordWrap by remember(entry.path) { mutableStateOf(true) }
    var showSearch by remember(entry.path) { mutableStateOf(false) }
    var searchQuery by remember(entry.path) { mutableStateOf("") }
    var saving by remember(entry.path) { mutableStateOf(false) }

    LaunchedEffect(entry.path) {
        loading = true
        error = null
        val textResult = withContext(Dispatchers.IO) {
            val pfd = state.rpc.openFileFd(entry.path)
            if (pfd != null) {
                try {
                    FileInputStream(pfd.fileDescriptor).use { fis ->
                        val maxRead = 2 * 1024 * 1024
                        val buf = ByteArray(minOf(entry.size.coerceAtLeast(1024L), maxRead.toLong()).toInt())
                        var offset = 0
                        while (offset < buf.size) {
                            val n = fis.read(buf, offset, buf.size - offset)
                            if (n <= 0) break
                            offset += n
                        }
                        val isTrunc = entry.size > maxRead
                        Result.success(Pair(String(buf, 0, offset, Charsets.UTF_8), isTrunc))
                    }
                } catch (t: Throwable) {
                    Result.failure(t)
                } finally {
                    try { pfd.close() } catch (_: Throwable) {}
                }
            } else {
                state.rpc.readText(entry.path).map { Pair(it.content, it.truncated) }
            }
        }
        textResult.onSuccess { (txt, trunc) ->
            originalText = txt
            editText = txt
            truncated = trunc
        }.onFailure { err ->
            error = err.message ?: "Failed to read file"
        }
        loading = false
    }

    val dirty = editMode && editText != originalText
    val lines = remember(editText) { editText.split('\n') }

    PreviewTopBar(
        title = entry.name + if (dirty) " •" else "",
        subtitle = "${formatBytes(entry.size)} • ${lines.size} lines" + if (truncated) " (2MB)" else "",
        kind = if (isMarkdown) PreviewKind.MARKDOWN else PreviewKind.CODE,
        pageIndex = pageIndex,
        pageCount = pageCount,
        onClose = onClose,
        onNavigateDelta = onNavigateDelta,
        actions = {
            if (!editMode) {
                if (isMarkdown) {
                    IconButton(onClick = { renderMarkdown = !renderMarkdown }, modifier = Modifier.size(30.dp)) {
                        Icon(
                            if (renderMarkdown) Icons.Outlined.Code else Icons.Outlined.Visibility,
                            contentDescription = "Toggle Markdown",
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
                if (!renderMarkdown) {
                    IconButton(onClick = { showSearch = !showSearch }, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Outlined.Search, contentDescription = "Search", modifier = Modifier.size(17.dp))
                    }
                    IconButton(onClick = { wordWrap = !wordWrap }, modifier = Modifier.size(30.dp)) {
                        Icon(
                            Icons.AutoMirrored.Outlined.WrapText,
                            contentDescription = "Wrap",
                            modifier = Modifier.size(17.dp),
                            tint = if (wordWrap) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (writable && !truncated) {
                    IconButton(onClick = { editMode = true }, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Edit", modifier = Modifier.size(17.dp))
                    }
                }
            } else {
                IconButton(
                    onClick = {
                        editText = originalText
                        editMode = false
                    },
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Cancel", modifier = Modifier.size(17.dp))
                }
                IconButton(
                    enabled = !saving,
                    onClick = {
                        saving = true
                        scope.launch {
                            state.rpc.writeText(entry.path, editText).onSuccess {
                                originalText = editText
                                editMode = false
                                state.showToast("Saved ${entry.name}")
                                state.loadDir(state.currentDir)
                            }.onFailure { err ->
                                state.showToast(err.message ?: "Save failed")
                            }
                            saving = false
                        }
                    },
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(Icons.Outlined.Check, contentDescription = "Save", modifier = Modifier.size(17.dp), tint = MaterialTheme.colorScheme.secondary)
                }
            }
        },
    )

    if (showSearch && !editMode && !renderMarkdown) {
        val matchCount = remember(lines, searchQuery) {
            if (searchQuery.isBlank()) 0
            else lines.count { it.contains(searchQuery, ignoreCase = true) }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            BasicTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                singleLine = true,
                textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 12.5.sp),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.secondary),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    if (searchQuery.isEmpty()) Text("Find in file...", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    inner()
                },
            )
            if (searchQuery.isNotEmpty()) {
                Text("$matchCount lines", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
            }
        }
    }

    when {
        loading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.dp)
        }
        error != null -> Box(Modifier.weight(1f).fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
            Text(error ?: "Error", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        editMode -> {
            val vScroll = rememberScrollState()
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .verticalScroll(vScroll)
                    .padding(12.dp),
            ) {
                BasicTextField(
                    value = editText,
                    onValueChange = { editText = it },
                    textStyle = TextStyle(
                        fontFamily = JetBrainsMonoFont,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontFeatureSettings = "liga, calt",
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.secondary),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        renderMarkdown -> {
            MarkdownPreviewList(
                lines = lines,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        }
        else -> {
            val hScroll = rememberScrollState()
            val gutterWidth = (lines.size.toString().length.coerceAtLeast(2) * 8 + 14).dp
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background),
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                itemsIndexed(lines) { idx, rawLine ->
                    val isMatch = searchQuery.isNotBlank() && rawLine.contains(searchQuery, ignoreCase = true)
                    val highlighted = remember(rawLine, entry.ext, isDark) {
                        highlightCodeLine(rawLine, entry.ext, isDark)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (isMatch) MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f)
                                else Color.Transparent,
                            )
                            .padding(horizontal = 8.dp, vertical = 1.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = (idx + 1).toString(),
                            fontFamily = JetBrainsMonoFont,
                            fontSize = 11.sp,
                            lineHeight = 17.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.width(gutterWidth),
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .then(if (!wordWrap) Modifier.horizontalScroll(hScroll) else Modifier),
                        ) {
                            Text(
                                text = highlighted,
                                fontFamily = JetBrainsMonoFont,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                softWrap = wordWrap,
                                style = TextStyle(fontFeatureSettings = "liga, calt"),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkdownPreviewList(lines: List<String>, modifier: Modifier) {
    val blocks = remember(lines) { parseSimpleMarkdown(lines) }
    LazyColumn(
        modifier = modifier.padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        items(blocks) { block ->
            when (block) {
                is MdBlock.Heading -> Text(
                    text = block.text,
                    style = when (block.level) {
                        1 -> MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        2 -> MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        else -> MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    },
                    color = MaterialTheme.colorScheme.onBackground,
                )
                is MdBlock.Code -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                        .horizontalScroll(rememberScrollState())
                        .padding(10.dp),
                ) {
                    Text(
                        text = block.code,
                        fontFamily = JetBrainsMonoFont,
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = TextStyle(fontFeatureSettings = "liga, calt"),
                    )
                }
                is MdBlock.Quote -> Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                        .padding(8.dp),
                ) {
                    Box(Modifier.width(3.dp).height(18.dp).background(MaterialTheme.colorScheme.secondary, RoundedCornerShape(2.dp)))
                    Spacer(Modifier.width(8.dp))
                    Text(block.text, style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                is MdBlock.Bullet -> Row(modifier = Modifier.fillMaxWidth().padding(start = 4.dp)) {
                    Text("• ", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
                    Text(block.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
                }
                is MdBlock.Paragraph -> Text(
                    text = block.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }
    }
}

private sealed class MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock()
    data class Code(val code: String) : MdBlock()
    data class Quote(val text: String) : MdBlock()
    data class Bullet(val text: String) : MdBlock()
    data class Paragraph(val text: String) : MdBlock()
}

private fun parseSimpleMarkdown(lines: List<String>): List<MdBlock> {
    val out = mutableListOf<MdBlock>()
    var inCode = false
    val codeBuf = StringBuilder()
    for (line in lines) {
        val trimmed = line.trim()
        if (trimmed.startsWith("```")) {
            if (inCode) {
                out.add(MdBlock.Code(codeBuf.toString().trimEnd()))
                codeBuf.setLength(0)
                inCode = false
            } else {
                inCode = true
            }
            continue
        }
        if (inCode) {
            codeBuf.append(line).append('\n')
            continue
        }
        when {
            trimmed.isEmpty() -> Unit
            trimmed.startsWith("### ") -> out.add(MdBlock.Heading(3, trimmed.removePrefix("### ")))
            trimmed.startsWith("## ") -> out.add(MdBlock.Heading(2, trimmed.removePrefix("## ")))
            trimmed.startsWith("# ") -> out.add(MdBlock.Heading(1, trimmed.removePrefix("# ")))
            trimmed.startsWith("> ") -> out.add(MdBlock.Quote(trimmed.removePrefix("> ")))
            trimmed.startsWith("- ") || trimmed.startsWith("* ") -> out.add(MdBlock.Bullet(trimmed.substring(2)))
            else -> out.add(MdBlock.Paragraph(trimmed))
        }
    }
    if (inCode && codeBuf.isNotEmpty()) out.add(MdBlock.Code(codeBuf.toString().trimEnd()))
    return out
}

// ---- LIGHTWEIGHT SYNTAX HIGHLIGHTER ----

private val KEYWORDS = setOf(
    "fun", "val", "var", "class", "object", "interface", "enum", "sealed", "data", "return", "if", "else",
    "when", "for", "while", "do", "try", "catch", "finally", "import", "package", "private", "public",
    "protected", "internal", "override", "suspend", "true", "false", "null", "void", "int", "long",
    "boolean", "float", "double", "String", "def", "from", "as", "async", "await", "const", "let",
    "function", "export", "default", "struct", "impl", "fn", "pub", "mod", "use", "match", "static",
    "final", "new", "this", "super", "case", "switch", "break", "continue", "fi", "then", "elif", "done",
)

private fun highlightCodeLine(line: String, ext: String, dark: Boolean): AnnotatedString {
    val defaultColor = if (dark) Color(0xFFE6EDF3) else Color(0xFF1F2328)
    val kwColor = if (dark) Color(0xFFFF7B72) else Color(0xFFCF222E)
    val strColor = if (dark) Color(0xFFA5D6FF) else Color(0xFF0A3069)
    val commentColor = if (dark) Color(0xFF8B949E) else Color(0xFF6E7781)
    val numColor = if (dark) Color(0xFF79C0FF) else Color(0xFF0550AE)
    val annColor = if (dark) Color(0xFFD2A8FF) else Color(0xFF8250DF)

    return buildAnnotatedString {
        append(line)
        addStyle(SpanStyle(color = defaultColor), 0, line.length)
        val trimmed = line.trimStart()
        if (trimmed.startsWith("//") || trimmed.startsWith("#") || trimmed.startsWith("--") || trimmed.startsWith("/*") || trimmed.startsWith("*")) {
            addStyle(SpanStyle(color = commentColor, fontStyle = FontStyle.Italic), 0, line.length)
            return@buildAnnotatedString
        }
        var i = 0
        val n = line.length
        while (i < n) {
            val c = line[i]
            when {
                c == '"' || c == '\'' -> {
                    val start = i
                    val quote = c
                    i++
                    while (i < n && line[i] != quote) {
                        if (line[i] == '\\' && i + 1 < n) i++
                        i++
                    }
                    if (i < n) i++
                    addStyle(SpanStyle(color = strColor), start, i)
                }
                c == '/' && i + 1 < n && line[i + 1] == '/' -> {
                    addStyle(SpanStyle(color = commentColor, fontStyle = FontStyle.Italic), i, n)
                    break
                }
                c == '@' && i + 1 < n && line[i + 1].isLetter() -> {
                    val start = i++
                    while (i < n && (line[i].isLetterOrDigit() || line[i] == '_')) i++
                    addStyle(SpanStyle(color = annColor), start, i)
                }
                c.isDigit() && (i == 0 || !line[i - 1].isLetterOrDigit()) -> {
                    val start = i++
                    while (i < n && (line[i].isLetterOrDigit() || line[i] == '.' || line[i] == '_')) i++
                    addStyle(SpanStyle(color = numColor), start, i)
                }
                c.isLetter() || c == '_' -> {
                    val start = i++
                    while (i < n && (line[i].isLetterOrDigit() || line[i] == '_')) i++
                    val word = line.substring(start, i)
                    if (word in KEYWORDS) {
                        addStyle(SpanStyle(color = kwColor, fontWeight = FontWeight.Medium), start, i)
                    }
                }
                else -> i++
            }
        }
    }
}

// ---- IMAGE VIEWER (SMOOTH PAGER SWIPE PEEK + PINCH TO ZOOM + PAN + CHECKERBOARD) ----

@Composable
private fun ColumnScope.ImagePreviewBody(
    entry: FileEntry,
    pageIndex: Int,
    pageCount: Int,
    state: TguiState,
    onClose: () -> Unit,
    onNavigateDelta: (Int) -> Unit,
    onZoomedChanged: (Boolean) -> Unit,
    onLongPress: () -> Unit = {},
) {
    var bitmap by remember(entry.path) { mutableStateOf<Bitmap?>(null) }
    var loading by remember(entry.path) { mutableStateOf(true) }
    var scale by remember(entry.path) { mutableFloatStateOf(1f) }
    var offset by remember(entry.path) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(scale) {
        onZoomedChanged(scale > 1.02f)
    }

    LaunchedEffect(entry.path) {
        loading = true
        bitmap = withContext(Dispatchers.IO) {
            val pfd = state.rpc.openFileFd(entry.path)
            if (pfd != null) {
                try {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFileDescriptor(pfd.fileDescriptor, null, opts)
                    val maxDim = 2048
                    var sample = 1
                    while (opts.outWidth / sample > maxDim || opts.outHeight / sample > maxDim) sample *= 2
                    val dec = BitmapFactory.Options().apply { inSampleSize = sample }
                    BitmapFactory.decodeFileDescriptor(pfd.fileDescriptor, null, dec)
                } finally {
                    try { pfd.close() } catch (_: Throwable) {}
                }
            } else {
                val bytes = state.rpc.readBytes(entry.path, 4 * 1024 * 1024)
                if (bytes != null) BitmapFactory.decodeByteArray(bytes, 0, bytes.size) else null
            }
        }
        loading = false
    }

    var controlsVisible by remember(entry.path) { mutableStateOf(true) }
    LaunchedEffect(controlsVisible) {
        if (controlsVisible) {
            delay(3000)
            controlsVisible = false
        }
    }

    val dimText = bitmap?.let { "${it.width}×${it.height} • ${formatBytes(entry.size)}" } ?: formatBytes(entry.size)

    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .clipToBounds()
            .pointerInput(entry.path) {
                detectTapGestures(
                    onLongPress = { onLongPress() },
                    onTap = { controlsVisible = !controlsVisible },
                    onDoubleTap = {
                        if (kotlin.math.abs(scale - 1f) > 0.08f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    },
                )
            }
            .zoomPanWithinPager(
                key = entry.path,
                scaleProvider = { scale },
                onTransform = { zoom, pan ->
                    val nextScale = (scale * zoom).coerceIn(0.2f, 6f)
                    scale = nextScale
                    offset = if (nextScale > 1.02f) offset + pan else Offset.Zero
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        val c1 = MaterialTheme.colorScheme.surface
        val c2 = MaterialTheme.colorScheme.surfaceVariant
        Canvas(Modifier.fillMaxSize()) {
            val sq = 24f
            var y = 0f
            var row = 0
            while (y < size.height) {
                var x = 0f
                var col = row % 2
                while (x < size.width) {
                    drawRect(if (col % 2 == 0) c1 else c2, Offset(x, y), Size(sq, sq))
                    x += sq
                    col++
                }
                y += sq
                row++
            }
        }
        when {
            loading -> CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
            bitmap == null -> Text("Cannot decode image", color = MaterialTheme.colorScheme.error)
            else -> Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = entry.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y,
                    ),
            )
        }

        if (scale > 1.05f || scale < 0.95f) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 14.dp)
                    .clip(TguiCorner)
                    .background(Color.Black.copy(alpha = 0.80f))
                    .border(1.dp, LocalTguiPalette.current.accent, TguiCorner)
                    .clickable { scale = 1f; offset = Offset.Zero }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            ) {
                Text(
                    "${(scale * 100f).toInt()}%  •  TAP TO RESET",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                )
            }
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
        ) {
            PreviewTopBar(
                title = entry.name,
                subtitle = dimText,
                kind = PreviewKind.IMAGE,
                pageIndex = pageIndex,
                pageCount = pageCount,
                onClose = onClose,
                onNavigateDelta = onNavigateDelta,
            )
        }
    }
}

// ---- VIDEO PLAYER (TextureView + MediaPlayer: PAGER-SAFE, ZOOMABLE, PERSISTENT MUTE, FULL ERROR INFO) ----

@Composable
private fun ColumnScope.VideoPreviewBody(
    entry: FileEntry,
    pageIndex: Int,
    pageCount: Int,
    isActivePage: Boolean,
    state: TguiState,
    onClose: () -> Unit,
    onNavigateDelta: (Int) -> Unit,
    onZoomedChanged: (Boolean) -> Unit,
    onLongPress: () -> Unit = {},
) {
    val context = LocalContext.current
    var loading by remember(entry.path) { mutableStateOf(true) }
    var error by remember(entry.path) { mutableStateOf<String?>(null) }
    var playing by remember(entry.path) { mutableStateOf(false) }
    var positionMs by remember(entry.path) { mutableIntStateOf(0) }
    var durationMs by remember(entry.path) { mutableIntStateOf(1) }
    var videoWidth by remember(entry.path) { mutableIntStateOf(16) }
    var videoHeight by remember(entry.path) { mutableIntStateOf(9) }
    var prepared by remember(entry.path) { mutableStateOf(false) }

    var scale by remember(entry.path) { mutableFloatStateOf(1f) }
    var offset by remember(entry.path) { mutableStateOf(Offset.Zero) }

    var mediaPlayer by remember(entry.path) { mutableStateOf<MediaPlayer?>(null) }
    var pfdHolder by remember(entry.path) { mutableStateOf<ParcelFileDescriptor?>(null) }
    var cacheFile by remember(entry.path) { mutableStateOf<File?>(null) }
    var surfaceHolder by remember(entry.path) { mutableStateOf<Surface?>(null) }

    LaunchedEffect(scale) {
        onZoomedChanged(scale > 1.02f)
    }

    // Pause automatically when swiped away, auto-play when active & prepared
    LaunchedEffect(isActivePage, prepared, mediaPlayer) {
        val mp = mediaPlayer ?: return@LaunchedEffect
        if (!prepared) return@LaunchedEffect
        try {
            if (!isActivePage && mp.isPlaying) {
                mp.pause()
                playing = false
            } else if (isActivePage && !mp.isPlaying && positionMs == 0) {
                mp.start()
                playing = true
            }
        } catch (_: Throwable) {}
    }

    // Apply mute state live whenever toggled or prepared
    LaunchedEffect(state.videoMuted, prepared, mediaPlayer) {
        val vol = if (state.videoMuted) 0f else 1f
        try {
            mediaPlayer?.setVolume(vol, vol)
        } catch (_: Throwable) {}
    }

    // Poll playback position
    LaunchedEffect(playing, mediaPlayer) {
        while (playing) {
            try {
                positionMs = mediaPlayer?.currentPosition ?: positionMs
            } catch (_: Throwable) {}
            delay(250)
        }
    }

    // Prepare MediaPlayer off the main thread
    LaunchedEffect(entry.path) {
        loading = true
        error = null
        prepared = false
        playing = false

        val prep = withContext(Dispatchers.IO) {
            var fd: ParcelFileDescriptor? = null
            var temp: File? = null
            try {
                fd = state.rpc.openFileFd(entry.path)
                    ?: return@withContext Result.failure(RuntimeException("Cannot open video file descriptor"))
                val mp = MediaPlayer()
                try {
                    mp.setDataSource(fd.fileDescriptor)
                    mp.prepare()
                } catch (_: Throwable) {
                    mp.reset()
                    temp = File(context.cacheDir, "vid_preview_${entry.path.hashCode()}.${entry.ext.ifBlank { "mp4" }}")
                    FileInputStream(fd.fileDescriptor).use { inp ->
                        FileOutputStream(temp).use { fos -> inp.copyTo(fos, 65536) }
                    }
                    mp.setDataSource(temp.absolutePath)
                    mp.prepare()
                }
                Result.success(Triple(mp, fd, temp))
            } catch (t: Throwable) {
                try { fd?.close() } catch (_: Throwable) {}
                try { temp?.delete() } catch (_: Throwable) {}
                Result.failure(t)
            }
        }

        prep.onSuccess { (mp, fd, temp) ->
            mediaPlayer = mp
            pfdHolder = fd
            cacheFile = temp
            durationMs = mp.duration.coerceAtLeast(1)
            if (mp.videoWidth > 0 && mp.videoHeight > 0) {
                videoWidth = mp.videoWidth
                videoHeight = mp.videoHeight
            }
            val vol = if (state.videoMuted) 0f else 1f
            mp.setVolume(vol, vol)
            mp.isLooping = false
            mp.setOnVideoSizeChangedListener { _, w, h ->
                if (w > 0 && h > 0) {
                    videoWidth = w
                    videoHeight = h
                }
            }
            mp.setOnCompletionListener {
                playing = false
                positionMs = durationMs
            }
            mp.setOnErrorListener { _, what, extra ->
                playing = false
                error = describeMediaError(what, extra)
                true
            }
            surfaceHolder?.let { s ->
                try { mp.setSurface(s) } catch (_: Throwable) {}
            }
            prepared = true
            loading = false
            if (isActivePage) {
                try {
                    mp.start()
                    playing = true
                } catch (t: Throwable) {
                    error = t.message ?: "Playback failed to start"
                }
            }
        }.onFailure { err ->
            loading = false
            error = "Cannot play this video (${entry.ext.uppercase(Locale.ROOT)}): ${err.message ?: "unsupported codec or container"}"
        }
    }

    DisposableEffect(entry.path) {
        onDispose {
            try { mediaPlayer?.stop() } catch (_: Throwable) {}
            try { mediaPlayer?.setSurface(null) } catch (_: Throwable) {}
            try { mediaPlayer?.release() } catch (_: Throwable) {}
            try { surfaceHolder?.release() } catch (_: Throwable) {}
            try { pfdHolder?.close() } catch (_: Throwable) {}
            try { cacheFile?.delete() } catch (_: Throwable) {}
            mediaPlayer = null
            surfaceHolder = null
            pfdHolder = null
            cacheFile = null
        }
    }

    var controlsVisible by remember(entry.path) { mutableStateOf(true) }
    var lastInteractTick by remember(entry.path) { mutableIntStateOf(0) }

    LaunchedEffect(controlsVisible, playing, lastInteractTick, error) {
        if (controlsVisible && playing && error == null) {
            delay(3000)
            controlsVisible = false
        }
    }

    val resBadge = if (prepared && videoWidth > 16 && videoHeight > 9) "${videoWidth}×${videoHeight} • " else ""

    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .background(Color.Black)
            .clipToBounds()
            .pointerInput(entry.path) {
                detectTapGestures(
                    onDoubleTap = {
                        if (kotlin.math.abs(scale - 1f) > 0.08f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.2f
                        }
                    },
                    onTap = {
                        controlsVisible = !controlsVisible
                        lastInteractTick++
                    },
                )
            }
            .zoomPanWithinPager(
                key = entry.path,
                scaleProvider = { scale },
                onTransform = { zoom, pan ->
                    val nextScale = (scale * zoom).coerceIn(0.2f, 5f)
                    scale = nextScale
                    offset = if (nextScale > 1.02f) offset + pan else Offset.Zero
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        when {
            loading -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.dp, color = Color.White)
                Text("Loading video...", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.7f))
            }
            error != null -> Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Outlined.ErrorOutline, contentDescription = null, modifier = Modifier.size(44.dp), tint = MaterialTheme.colorScheme.error)
                Text("Playback Unavailable", style = MaterialTheme.typography.titleSmall, color = Color.White)
                Text(
                    error ?: "Unknown playback error",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center,
                )
            }
            else -> {
                val aspect = (videoWidth.toFloat() / videoHeight.coerceAtLeast(1).toFloat()).coerceIn(0.25f, 4f)
                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspect)
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offset.x,
                            translationY = offset.y,
                        ),
                    factory = { ctx ->
                        TextureView(ctx).apply {
                            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                    val s = Surface(st)
                                    surfaceHolder = s
                                    try { mediaPlayer?.setSurface(s) } catch (_: Throwable) {}
                                }
                                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
                                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                    try { mediaPlayer?.setSurface(null) } catch (_: Throwable) {}
                                    try { surfaceHolder?.release() } catch (_: Throwable) {}
                                    surfaceHolder = null
                                    return true
                                }
                                override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                            }
                        }
                    },
                    update = { tv ->
                        val st = tv.surfaceTexture
                        if (st != null && surfaceHolder == null) {
                            val s = Surface(st)
                            surfaceHolder = s
                            try { mediaPlayer?.setSurface(s) } catch (_: Throwable) {}
                        }
                    },
                )
            }
        }

        if (scale > 1.05f || scale < 0.95f) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = if (controlsVisible) 62.dp else 14.dp)
                    .clip(TguiCorner)
                    .background(Color.Black.copy(alpha = 0.80f))
                    .border(1.dp, LocalTguiPalette.current.accent, TguiCorner)
                    .clickable { scale = 1f; offset = Offset.Zero }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            ) {
                Text(
                    "${(scale * 100f).toInt()}%  •  TAP TO RESET",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                )
            }
        }

        // Auto-hiding Top HUD Bar
        androidx.compose.animation.AnimatedVisibility(
            visible = controlsVisible || error != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
        ) {
            PreviewTopBar(
                title = entry.name,
                subtitle = "$resBadge${formatBytes(entry.size)}",
                kind = PreviewKind.VIDEO,
                pageIndex = pageIndex,
                pageCount = pageCount,
                onClose = onClose,
                onNavigateDelta = onNavigateDelta,
                actions = {
                    IconButton(
                        onClick = {
                            state.toggleVideoMuted()
                            lastInteractTick++
                        },
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            if (state.videoMuted) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp,
                            contentDescription = if (state.videoMuted) "Unmute" else "Mute",
                            modifier = Modifier.size(18.dp),
                            tint = if (state.videoMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                },
            )
        }

        // Auto-hiding Bottom Video Controls HUD
        androidx.compose.animation.AnimatedVisibility(
            visible = controlsVisible && error == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))
                    .border(0.5.dp, MaterialTheme.colorScheme.outline)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Slider(
                    value = positionMs.toFloat().coerceIn(0f, durationMs.toFloat()),
                    onValueChange = {
                        positionMs = it.toInt()
                        lastInteractTick++
                        try { mediaPlayer?.seekTo(positionMs) } catch (_: Throwable) {}
                    },
                    valueRange = 0f..durationMs.toFloat(),
                    modifier = Modifier.fillMaxWidth().height(26.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        "${formatDuration(positionMs)} / ${formatDuration(durationMs)}",
                        fontFamily = JetBrainsMonoFont,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        IconButton(
                            enabled = prepared,
                            onClick = {
                                val target = (positionMs - 10_000).coerceAtLeast(0)
                                positionMs = target
                                lastInteractTick++
                                try { mediaPlayer?.seekTo(target) } catch (_: Throwable) {}
                            },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(Icons.Outlined.Replay10, contentDescription = "-10s", modifier = Modifier.size(20.dp))
                        }
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(TguiCorner)
                                .background(MaterialTheme.colorScheme.primary)
                                .clickable(enabled = prepared) {
                                    val mp = mediaPlayer ?: return@clickable
                                    lastInteractTick++
                                    if (mp.isPlaying) {
                                        mp.pause()
                                        playing = false
                                    } else {
                                        mp.start()
                                        playing = true
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                contentDescription = if (playing) "Pause" else "Play",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        IconButton(
                            enabled = prepared,
                            onClick = {
                                val target = (positionMs + 10_000).coerceAtMost(durationMs)
                                positionMs = target
                                lastInteractTick++
                                try { mediaPlayer?.seekTo(target) } catch (_: Throwable) {}
                            },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(Icons.Outlined.Forward10, contentDescription = "+10s", modifier = Modifier.size(20.dp))
                        }
                    }
                    IconButton(
                        onClick = {
                            state.toggleVideoMuted()
                            lastInteractTick++
                        },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            if (state.videoMuted) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp,
                            contentDescription = "Mute",
                            modifier = Modifier.size(19.dp),
                            tint = if (state.videoMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

private fun describeMediaError(what: Int, extra: Int): String {
    val w = when (what) {
        MediaPlayer.MEDIA_ERROR_SERVER_DIED -> "Media server died"
        MediaPlayer.MEDIA_ERROR_UNKNOWN -> "Playback error"
        else -> "Error ($what)"
    }
    val e = when (extra) {
        MediaPlayer.MEDIA_ERROR_IO -> "I/O read failure"
        MediaPlayer.MEDIA_ERROR_MALFORMED -> "Malformed bitstream or container"
        MediaPlayer.MEDIA_ERROR_UNSUPPORTED -> "Unsupported video/audio codec"
        MediaPlayer.MEDIA_ERROR_TIMED_OUT -> "Decoder timed out"
        else -> "code $extra"
    }
    return "$w: $e"
}

// ---- NATIVE PDF VIEWER ----

@Composable
private fun ColumnScope.PdfPreviewBody(
    entry: FileEntry,
    pageIndex: Int,
    pageCount: Int,
    state: TguiState,
    onClose: () -> Unit,
    onNavigateDelta: (Int) -> Unit,
) {
    var pfd by remember(entry.path) { mutableStateOf<ParcelFileDescriptor?>(null) }
    var renderer by remember(entry.path) { mutableStateOf<PdfRenderer?>(null) }
    var pdfPageCount by remember(entry.path) { mutableIntStateOf(0) }
    var error by remember(entry.path) { mutableStateOf<String?>(null) }
    var loading by remember(entry.path) { mutableStateOf(true) }

    LaunchedEffect(entry.path) {
        loading = true
        val res = withContext(Dispatchers.IO) {
            try {
                val fd = state.rpc.openFileFd(entry.path) ?: return@withContext Result.failure(RuntimeException("Cannot open PDF"))
                val r = PdfRenderer(fd)
                Result.success(Pair(fd, r))
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }
        res.onSuccess { (fd, r) ->
            pfd = fd
            renderer = r
            pdfPageCount = r.pageCount
        }.onFailure { err ->
            error = err.message ?: "Failed to open PDF"
        }
        loading = false
    }

    DisposableEffect(entry.path) {
        onDispose {
            try { renderer?.close() } catch (_: Throwable) {}
            try { pfd?.close() } catch (_: Throwable) {}
        }
    }

    PreviewTopBar(
        title = entry.name,
        subtitle = if (pdfPageCount > 0) "$pdfPageCount pages • ${formatBytes(entry.size)}" else formatBytes(entry.size),
        kind = PreviewKind.PDF,
        pageIndex = pageIndex,
        pageCount = pageCount,
        onClose = onClose,
        onNavigateDelta = onNavigateDelta,
    )

    when {
        loading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
        }
        error != null -> Box(Modifier.weight(1f).fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
            Text(error ?: "Error", color = MaterialTheme.colorScheme.error)
        }
        else -> {
            val r = renderer ?: return
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp),
                contentPadding = PaddingValues(vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(pdfPageCount) { idx ->
                    PdfPageCard(renderer = r, pageIndex = idx, total = pdfPageCount)
                }
            }
        }
    }
}

@Composable
private fun PdfPageCard(renderer: PdfRenderer, pageIndex: Int, total: Int) {
    var bmp by remember(pageIndex) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(pageIndex) {
        bmp = withContext(Dispatchers.IO) {
            synchronized(renderer) {
                try {
                    val page = renderer.openPage(pageIndex)
                    val targetW = 1080
                    val targetH = (targetW.toFloat() * page.height / page.width.coerceAtLeast(1)).toInt().coerceIn(200, 3000)
                    val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    out.eraseColor(android.graphics.Color.WHITE)
                    page.render(out, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()
                    out
                } catch (_: Throwable) {
                    null
                }
            }
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White)
            .border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp)),
    ) {
        val b = bmp
        if (b != null) {
            Image(
                bitmap = b.asImageBitmap(),
                contentDescription = "Page ${pageIndex + 1}",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier.fillMaxWidth().aspectRatio(b.width.toFloat() / b.height.coerceAtLeast(1)),
            )
        } else {
            Box(Modifier.fillMaxWidth().height(320.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            }
        }
        Text(
            text = "Page ${pageIndex + 1} / $total",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF555555),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

// ---- AUDIO PLAYER ----

@Composable
private fun ColumnScope.AudioPreviewBody(
    entry: FileEntry,
    pageIndex: Int,
    pageCount: Int,
    isActivePage: Boolean,
    state: TguiState,
    onClose: () -> Unit,
    onNavigateDelta: (Int) -> Unit,
) {
    var player by remember(entry.path) { mutableStateOf<MediaPlayer?>(null) }
    var pfd by remember(entry.path) { mutableStateOf<ParcelFileDescriptor?>(null) }
    var playing by remember(entry.path) { mutableStateOf(false) }
    var positionMs by remember(entry.path) { mutableIntStateOf(0) }
    var durationMs by remember(entry.path) { mutableIntStateOf(1) }
    var error by remember(entry.path) { mutableStateOf<String?>(null) }

    LaunchedEffect(isActivePage) {
        if (!isActivePage && playing) {
            try { player?.pause() } catch (_: Throwable) {}
            playing = false
        }
    }

    LaunchedEffect(entry.path) {
        val res = withContext(Dispatchers.IO) {
            try {
                val fd = state.rpc.openFileFd(entry.path) ?: return@withContext Result.failure(RuntimeException("Cannot open audio"))
                val mp = MediaPlayer().apply {
                    setDataSource(fd.fileDescriptor)
                    prepare()
                }
                Result.success(Pair(fd, mp))
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }
        res.onSuccess { (fd, mp) ->
            pfd = fd
            player = mp
            durationMs = mp.duration.coerceAtLeast(1)
            mp.setOnCompletionListener { playing = false }
        }.onFailure { err ->
            error = err.message ?: "Unsupported audio"
        }
    }

    LaunchedEffect(playing) {
        while (playing) {
            positionMs = player?.currentPosition ?: 0
            delay(250)
        }
    }

    DisposableEffect(entry.path) {
        onDispose {
            try { player?.release() } catch (_: Throwable) {}
            try { pfd?.close() } catch (_: Throwable) {}
        }
    }

    PreviewTopBar(
        title = entry.name,
        subtitle = formatBytes(entry.size),
        kind = PreviewKind.AUDIO,
        pageIndex = pageIndex,
        pageCount = pageCount,
        onClose = onClose,
        onNavigateDelta = onNavigateDelta,
    )

    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (error != null) {
            Text(error ?: "Error", color = MaterialTheme.colorScheme.error)
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                    .padding(22.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(PreviewKind.AUDIO.color.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.AudioFile, contentDescription = null, modifier = Modifier.size(36.dp), tint = PreviewKind.AUDIO.color)
                }
                Text(entry.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                Slider(
                    value = positionMs.toFloat().coerceIn(0f, durationMs.toFloat()),
                    onValueChange = {
                        positionMs = it.toInt()
                        player?.seekTo(positionMs)
                    },
                    valueRange = 0f..durationMs.toFloat(),
                )
                Text(
                    "${formatDuration(positionMs)} / ${formatDuration(durationMs)}",
                    fontFamily = JetBrainsMonoFont,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    IconButton(onClick = {
                        val t = (positionMs - 10_000).coerceAtLeast(0)
                        positionMs = t
                        player?.seekTo(t)
                    }) {
                        Icon(Icons.Outlined.Replay10, contentDescription = "-10s")
                    }
                    TguiButton(
                        text = if (playing) "Pause" else "Play",
                        icon = if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        onClick = {
                            val mp = player ?: return@TguiButton
                            if (mp.isPlaying) {
                                mp.pause()
                                playing = false
                            } else {
                                mp.start()
                                playing = true
                            }
                        },
                        accent = true,
                    )
                    IconButton(onClick = {
                        val t = (positionMs + 10_000).coerceAtMost(durationMs)
                        positionMs = t
                        player?.seekTo(t)
                    }) {
                        Icon(Icons.Outlined.Forward10, contentDescription = "+10s")
                    }
                }
            }
        }
    }
}

// ---- ARCHIVE INSPECTOR (.zip, .tar, .tar.gz, .apk, .jar) ----

@Composable
private fun ColumnScope.ArchivePreviewBody(
    entry: FileEntry,
    pageIndex: Int,
    pageCount: Int,
    state: TguiState,
    onClose: () -> Unit,
    onNavigateDelta: (Int) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var entries by remember(entry.path) { mutableStateOf<List<ArchiveEntry>>(emptyList()) }
    var loading by remember(entry.path) { mutableStateOf(true) }
    var extracting by remember(entry.path) { mutableStateOf(false) }
    var error by remember(entry.path) { mutableStateOf<String?>(null) }

    LaunchedEffect(entry.path) {
        loading = true
        state.rpc.listArchive(entry.path)
            .onSuccess { entries = it }
            .onFailure { error = it.message ?: "Cannot read archive" }
        loading = false
    }

    PreviewTopBar(
        title = entry.name,
        subtitle = "${entries.size} entries • ${formatBytes(entry.size)}",
        kind = PreviewKind.ARCHIVE,
        pageIndex = pageIndex,
        pageCount = pageCount,
        onClose = onClose,
        onNavigateDelta = onNavigateDelta,
        actions = {
            IconButton(
                enabled = !extracting,
                onClick = {
                    extracting = true
                    scope.launch {
                        state.rpc.extractArchive(entry.path).onSuccess { dest ->
                            state.showToast("Extracted to $dest")
                            state.loadDir(state.currentDir)
                        }.onFailure { err ->
                            state.showToast(err.message ?: "Extract failed")
                        }
                        extracting = false
                    }
                },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(Icons.Outlined.Unarchive, contentDescription = "Extract here", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.secondary)
            }
        },
    )

    when {
        loading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.dp)
        }
        error != null -> Box(Modifier.weight(1f).fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
            Text(error ?: "Error", color = MaterialTheme.colorScheme.error)
        }
        else -> LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(entries) { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(7.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(7.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        if (item.isDir) Icons.Outlined.Folder else Icons.Outlined.Description,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = if (item.isDir) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        item.name,
                        fontFamily = JetBrainsMonoFont,
                        fontSize = 11.5.sp,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!item.isDir) {
                        Text(formatBytes(item.size), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

// ---- BINARY HEX + ASCII VIEWER ----

@Composable
private fun ColumnScope.BinaryPreviewBody(
    entry: FileEntry,
    pageIndex: Int,
    pageCount: Int,
    state: TguiState,
    onClose: () -> Unit,
    onNavigateDelta: (Int) -> Unit,
) {
    var offset by remember(entry.path) { mutableLongStateOf(0L) }
    var slice by remember(entry.path) { mutableStateOf<HexSlice?>(null) }
    var stat by remember(entry.path) { mutableStateOf<FileStat?>(null) }
    var loading by remember(entry.path) { mutableStateOf(true) }
    var openAsText by remember(entry.path) { mutableStateOf(false) }

    if (openAsText) {
        CodeOrMarkdownPreviewBody(entry, pageIndex, pageCount, state, isMarkdown = false, onClose = onClose, onNavigateDelta = onNavigateDelta)
        return
    }

    LaunchedEffect(entry.path, offset) {
        loading = true
        if (stat == null) state.rpc.statPath(entry.path).onSuccess { stat = it }
        state.rpc.readHex(entry.path, offset, 4096).onSuccess { slice = it }
        loading = false
    }

    PreviewTopBar(
        title = entry.name,
        subtitle = "Binary • ${formatBytes(entry.size)}" + (stat?.permissions?.let { " • $it" } ?: ""),
        kind = PreviewKind.BINARY,
        pageIndex = pageIndex,
        pageCount = pageCount,
        onClose = onClose,
        onNavigateDelta = onNavigateDelta,
        actions = {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { openAsText = true }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text("As Text", style = MaterialTheme.typography.labelSmall)
            }
        },
    )

    val s = slice
    if (loading && s == null) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.dp)
        }
    } else if (s != null) {
        val rowCount = (s.bytes.size + 15) / 16
        val addrColor = MaterialTheme.colorScheme.secondary
        val asciiColor = MaterialTheme.colorScheme.onSurfaceVariant
        val hexColor = MaterialTheme.colorScheme.onBackground

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp),
            contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            items(rowCount) { rowIdx ->
                val base = rowIdx * 16
                val addr = s.offset + base
                val hexSb = StringBuilder(48)
                val ascSb = StringBuilder(16)
                for (j in 0 until 16) {
                    if (base + j < s.bytes.size) {
                        val b = s.bytes[base + j].toInt() and 0xFF
                        hexSb.append(String.format(Locale.ROOT, "%02x ", b))
                        ascSb.append(if (b in 32..126) b.toChar() else '.')
                    } else {
                        hexSb.append("   ")
                        ascSb.append(' ')
                    }
                    if (j == 7) hexSb.append(' ')
                }
                val styled = buildAnnotatedString {
                    val aStr = String.format(Locale.ROOT, "%08x  ", addr)
                    append(aStr)
                    addStyle(SpanStyle(color = addrColor), 0, aStr.length)
                    val hStart = length
                    append(hexSb.toString())
                    addStyle(SpanStyle(color = hexColor), hStart, length)
                    val cStart = length
                    append(" |${ascSb}|")
                    addStyle(SpanStyle(color = asciiColor), cStart, length)
                }
                Text(
                    text = styled,
                    fontFamily = JetBrainsMonoFont,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                )
            }
        }

        // Paging bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .border(0.5.dp, MaterialTheme.colorScheme.outline)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Offset ${s.offset}..${s.offset + s.length} / ${s.totalSize}",
                fontFamily = JetBrainsMonoFont,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable(enabled = offset >= 4096) { offset = (offset - 4096).coerceAtLeast(0L) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) { Text("Prev 4K", style = MaterialTheme.typography.labelSmall) }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable(enabled = offset + 4096 < s.totalSize) { offset += 4096 }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) { Text("Next 4K", style = MaterialTheme.typography.labelSmall) }
            }
        }
    }
}

private fun formatDuration(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val min = totalSec / 60
    val sec = totalSec % 60
    return String.format(Locale.ROOT, "%d:%02d", min, sec)
}

internal fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.ROOT, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.ROOT, "%.1f MB", mb)
    return String.format(Locale.ROOT, "%.2f GB", mb / 1024.0)
}
