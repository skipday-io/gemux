package io.skipday.tgui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import kotlinx.coroutines.flow.drop
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.key
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class FileSortField(val label: String) {
    NAME("Name"),
    MODIFIED("Modified"),
    SIZE("Size"),
    TYPE("Type"),
}

private data class ZcryptDialogRequest(
    val encrypt: Boolean,
    val paths: List<String>,
    val label: String,
)

@OptIn(ExperimentalCoroutinesApi::class)
internal object ThumbCache {
    val lru = object : LruCache<String, Bitmap>(28 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }
    val thumbDispatcher = Dispatchers.IO.limitedParallelism(4)

    fun cacheKey(entry: FileEntry): String = "${entry.path}|${entry.modified}|${entry.size}"

    fun diskFile(context: Context, key: String): File {
        val dir = File(context.cacheDir, "thumbs")
        if (!dir.exists()) dir.mkdirs()
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        val hex = digest.take(16).joinToString("") { "%02x".format(it) }
        return File(dir, "$hex.jpg")
    }

    fun clearAll(context: Context) {
        lru.evictAll()
        runCatching {
            val dir = File(context.cacheDir, "thumbs")
            if (dir.exists()) {
                dir.listFiles()?.forEach { it.delete() }
            }
        }
    }
}

@Composable
fun FileManagerTab(state: TguiState) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    val gridMode = state.fmGridMode
    val sortField = FileSortField.entries.firstOrNull { it.name == state.fmSortField } ?: FileSortField.NAME
    val sortAsc = state.fmSortAsc
    val zoomLevel = state.fmZoomLevel
    var showSortMenu by remember { mutableStateOf(false) }

    var searchQuery by remember { mutableStateOf("") }
    var deepSearchMode by remember { mutableStateOf(false) }
    var deepResults by remember { mutableStateOf<List<FileEntry>?>(null) }
    var searchingDeep by remember { mutableStateOf(false) }

    var selectedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var clipboardPaths by remember { mutableStateOf<List<String>>(emptyList()) }
    var clipboardIsMove by remember { mutableStateOf(false) }

    var showMkdirDialog by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<FileEntry?>(null) }
    var deleteTargets by remember { mutableStateOf<List<FileEntry>>(emptyList()) }
    var infoTarget by remember { mutableStateOf<FileEntry?>(null) }
    var infoStat by remember { mutableStateOf<FileStat?>(null) }
    var zcryptRequest by remember { mutableStateOf<ZcryptDialogRequest?>(null) }

    // Intercept system Back button inside File Manager
    val handleBack = selectedPaths.isNotEmpty() || deepResults != null || searchQuery.isNotBlank() || state.canNavigateUp()
    BackHandler(enabled = handleBack) {
        when {
            selectedPaths.isNotEmpty() -> selectedPaths = emptySet()
            deepResults != null || searchQuery.isNotBlank() -> {
                searchQuery = ""
                deepResults = null
                deepSearchMode = false
            }
            state.canNavigateUp() -> state.navigateUp()
        }
    }

    LaunchedEffect(state.connected) {
        if (state.connected && state.dirEntries.isEmpty() && !state.loadingDir) {
            state.loadDir(state.currentDir.ifEmpty { state.status.home })
        }
    }

    LaunchedEffect(infoTarget) {
        val t = infoTarget
        infoStat = null
        if (t != null) {
            state.rpc.statPath(t.path).onSuccess { infoStat = it }
        }
    }

    val baseList = deepResults ?: state.dirEntries
    val displayedEntries = remember(baseList, searchQuery, deepResults, sortField, sortAsc) {
        val filtered = if (deepResults == null && searchQuery.isNotBlank()) {
            baseList.filter { it.name.contains(searchQuery, ignoreCase = true) }
        } else {
            baseList
        }
        val cmp = Comparator<FileEntry> { a, b ->
            if (a.isDir != b.isDir) return@Comparator if (a.isDir) -1 else 1
            val r = when (sortField) {
                FileSortField.NAME -> a.name.lowercase(Locale.ROOT).compareTo(b.name.lowercase(Locale.ROOT))
                FileSortField.MODIFIED -> a.modified.compareTo(b.modified)
                FileSortField.SIZE -> a.size.compareTo(b.size)
                FileSortField.TYPE -> a.ext.compareTo(b.ext)
            }
            if (sortAsc) r else -r
        }
        filtered.sortedWith(cmp)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Quick roots bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val home = state.status.home
            val roots = listOf(
                "~" to home,
                "projects" to "$home/projects",
                "\$PREFIX" to state.status.prefix,
                "sdcard" to "/sdcard",
            )
            roots.forEach { (label, path) ->
                val active = state.currentDir == path
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(3.dp))
                        .background(
                            if (active) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant,
                        )
                        .clickable {
                            deepResults = null
                            deepSearchMode = false
                            selectedPaths = emptySet()
                            state.loadDir(path)
                        }
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (active) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        // Clickable Breadcrumb bar
        BreadcrumbBar(
            currentDir = state.currentDir.ifEmpty { state.status.home },
            homeDir = state.status.home,
            onNavigate = { target ->
                deepResults = null
                deepSearchMode = false
                selectedPaths = emptySet()
                state.loadDir(target)
            },
        )

        // Search + Compact Action Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(3.dp))
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                BasicTextField(
                    value = searchQuery,
                    onValueChange = {
                        searchQuery = it
                        if (it.isBlank()) {
                            deepResults = null
                            deepSearchMode = false
                        }
                    },
                    singleLine = true,
                    textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 12.5.sp),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.secondary),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (searchQuery.isEmpty()) Text("Filter or search...", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        inner()
                    },
                )
                if (searchQuery.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (deepSearchMode) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant)
                            .clickable {
                                deepSearchMode = true
                                searchingDeep = true
                                scope.launch {
                                    state.rpc.searchFiles(state.currentDir, searchQuery, state.showHidden)
                                        .onSuccess { deepResults = it }
                                        .onFailure { state.showToast(it.message ?: "Search failed") }
                                    searchingDeep = false
                                }
                            }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            "Deep",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (deepSearchMode) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Icon(
                        Icons.Outlined.Close,
                        contentDescription = "Clear",
                        modifier = Modifier.size(15.dp).clickable {
                            searchQuery = ""
                            deepResults = null
                            deepSearchMode = false
                        },
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Sort button (opens Braun action sheet)
            ToolbarIconBtn(Icons.AutoMirrored.Outlined.Sort, "Sort") { showSortMenu = true }

            ToolbarIconBtn(
                if (gridMode) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView,
                "View mode",
            ) { state.updateFmGridMode(!gridMode) }

            ToolbarIconBtn(
                Icons.Outlined.ZoomOut,
                "Zoom out",
                highlighted = false,
            ) { state.updateFmZoomLevel(zoomLevel - 1) }

            ToolbarIconBtn(
                Icons.Outlined.ZoomIn,
                "Zoom in",
                highlighted = zoomLevel > 1,
            ) { state.updateFmZoomLevel(zoomLevel + 1) }

            ToolbarIconBtn(
                if (state.showHidden) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                "Hidden files",
                highlighted = state.showHidden,
            ) { state.toggleShowHidden() }
        }

        // Secondary quick-actions strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiniActionChip(Icons.Outlined.NoteAdd, "File") { showNewFileDialog = true }
            MiniActionChip(Icons.Outlined.CreateNewFolder, "Folder") { showMkdirDialog = true }
            MiniActionChip(Icons.Outlined.Terminal, "Terminal here") {
                state.openBuiltInTerminalAt(state.currentDir.ifEmpty { state.status.home })
            }
            MiniActionChip(Icons.Outlined.FolderOpen, "Thunar") { state.openCurrentDirInThunar() }
            if (clipboardPaths.isNotEmpty()) {
                MiniActionChip(
                    Icons.Outlined.ContentPaste,
                    (if (clipboardIsMove) "Move " else "Paste ") + "(${clipboardPaths.size})",
                    accent = true,
                ) {
                    val dst = state.currentDir
                    val srcList = clipboardPaths
                    val move = clipboardIsMove
                    scope.launch {
                        var ok = 0
                        srcList.forEach { src ->
                            val r = if (move) state.rpc.movePath(src, dst) else state.rpc.copyPath(src, dst)
                            if (r.isSuccess) ok++
                        }
                        if (move) clipboardPaths = emptyList()
                        state.showToast("${if (move) "Moved" else "Copied"} $ok item(s)")
                        state.loadDir(dst)
                    }
                }
            }
        }

        // Multi-select batch bar (scrollable for small screens)
        if (selectedPaths.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("${selectedPaths.size}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MiniActionChip(Icons.Outlined.Lock, "Encrypt") {
                        zcryptRequest = ZcryptDialogRequest(
                            encrypt = true,
                            paths = selectedPaths.toList(),
                            label = "${selectedPaths.size} selected item(s)",
                        )
                    }
                    MiniActionChip(Icons.Outlined.LockOpen, "Decrypt") {
                        zcryptRequest = ZcryptDialogRequest(
                            encrypt = false,
                            paths = selectedPaths.toList(),
                            label = "${selectedPaths.size} selected item(s)",
                        )
                    }
                    MiniActionChip(Icons.Outlined.ContentCopy, "Copy") {
                        clipboardPaths = selectedPaths.toList()
                        clipboardIsMove = false
                        selectedPaths = emptySet()
                        state.showToast("Copied ${clipboardPaths.size} item(s)")
                    }
                    MiniActionChip(Icons.Outlined.ContentCut, "Move") {
                        clipboardPaths = selectedPaths.toList()
                        clipboardIsMove = true
                        selectedPaths = emptySet()
                        state.showToast("Ready to move ${clipboardPaths.size} item(s)")
                    }
                    MiniActionChip(Icons.Outlined.Archive, "Zip") {
                        val paths = selectedPaths.toList()
                        val outZip = "${state.currentDir}/archive_${System.currentTimeMillis() / 1000}.zip"
                        scope.launch {
                            state.rpc.compressZip(paths, outZip).onSuccess {
                                selectedPaths = emptySet()
                                state.showToast("Created zip")
                                state.loadDir(state.currentDir)
                            }.onFailure { state.showToast(it.message ?: "Zip failed") }
                        }
                    }
                    MiniActionChip(Icons.Outlined.Delete, "Delete") {
                        deleteTargets = displayedEntries.filter { it.path in selectedPaths }
                    }
                }
                IconButton(onClick = { selectedPaths = emptySet() }, modifier = Modifier.size(26.dp)) {
                    Icon(Icons.Outlined.Close, contentDescription = "Cancel", modifier = Modifier.size(16.dp))
                }
            }
        }

        // zcrypt progress indicator banner
        if (state.zcryptBusy) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.secondary)
                Text("Running zcrypt...", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
            }
        }

        // File list / grid
        when {
            !state.connected -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Connect Termux session to browse files", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            (state.loadingDir && displayedEntries.isEmpty()) || searchingDeep -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
            }
            displayedEntries.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Empty directory", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            else -> {
                val dirKey = if (deepSearchMode) "__deep_search__" else state.currentDir
                val savedPos = state.dirScrollPositions[dirKey] ?: (0 to 0)
                val listState = key(dirKey) {
                    rememberLazyListState(
                        initialFirstVisibleItemIndex = savedPos.first,
                        initialFirstVisibleItemScrollOffset = savedPos.second,
                    )
                }
                val gridState = key(dirKey) {
                    rememberLazyGridState(
                        initialFirstVisibleItemIndex = savedPos.first,
                        initialFirstVisibleItemScrollOffset = savedPos.second,
                    )
                }

                // Restore saved scroll position once entries for this directory are present
                LaunchedEffect(dirKey, displayedEntries.isNotEmpty(), gridMode) {
                    if (displayedEntries.isNotEmpty()) {
                        val saved = state.dirScrollPositions[dirKey]
                        if (saved != null && (saved.first > 0 || saved.second > 0)) {
                            val curIdx = if (gridMode) gridState.firstVisibleItemIndex else listState.firstVisibleItemIndex
                            val curOff = if (gridMode) gridState.firstVisibleItemScrollOffset else listState.firstVisibleItemScrollOffset
                            if (curIdx == 0 && curOff == 0) {
                                val safeIdx = saved.first.coerceIn(0, (displayedEntries.size - 1).coerceAtLeast(0))
                                if (gridMode) {
                                    gridState.scrollToItem(safeIdx, saved.second)
                                } else {
                                    listState.scrollToItem(safeIdx, saved.second)
                                }
                            }
                        }
                    }
                }

                // Persist scroll position as user scrolls (drop(1) avoids clobbering saved pos on initial load)
                LaunchedEffect(dirKey, gridMode, listState, gridState) {
                    snapshotFlow {
                        if (gridMode) {
                            gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset
                        } else {
                            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                        }
                    }.drop(1).collect { pos ->
                        if (displayedEntries.isNotEmpty()) {
                            state.dirScrollPositions[dirKey] = pos
                        }
                    }
                }

                if (gridMode) {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(
                    when (zoomLevel) {
                        0 -> 5
                        1 -> 4
                        2 -> 3
                        else -> 2
                    },
                ),
                contentPadding = PaddingValues(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(displayedEntries, key = { it.path }) { entry ->
                    FileGridCard(
                        entry = entry,
                        state = state,
                        selected = entry.path in selectedPaths,
                        onClick = {
                            if (selectedPaths.isNotEmpty()) {
                                selectedPaths = if (entry.path in selectedPaths) selectedPaths - entry.path else selectedPaths + entry.path
                            } else if (entry.isDir) {
                                deepResults = null
                                deepSearchMode = false
                                state.loadDir(entry.path)
                            } else {
                                state.openPreview(entry, displayedEntries)
                            }
                        },
                        onLongClick = {
                            selectedPaths = if (entry.path in selectedPaths) selectedPaths - entry.path else selectedPaths + entry.path
                        },
                    )
                }
            }
                } else {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                items(displayedEntries, key = { it.path }) { entry ->
                    FileListRow(
                        entry = entry,
                        state = state,
                        zoomLevel = zoomLevel,
                        selected = entry.path in selectedPaths,
                        selectionActive = selectedPaths.isNotEmpty(),
                        onClick = {
                            if (selectedPaths.isNotEmpty()) {
                                selectedPaths = if (entry.path in selectedPaths) selectedPaths - entry.path else selectedPaths + entry.path
                            } else if (entry.isDir) {
                                deepResults = null
                                deepSearchMode = false
                                state.loadDir(entry.path)
                            } else {
                                state.openPreview(entry, displayedEntries)
                            }
                        },
                        onLongClick = {
                            selectedPaths = if (entry.path in selectedPaths) selectedPaths - entry.path else selectedPaths + entry.path
                        },
                        onRename = { renameTarget = entry },
                        onDelete = { deleteTargets = listOf(entry) },
                        onInfo = { infoTarget = entry },
                        onCopy = {
                            clipboardPaths = listOf(entry.path)
                            clipboardIsMove = false
                            state.showToast("Copied ${entry.name}")
                        },
                        onMove = {
                            clipboardPaths = listOf(entry.path)
                            clipboardIsMove = true
                            state.showToast("Ready to move ${entry.name}")
                        },
                        onEncrypt = {
                            zcryptRequest = ZcryptDialogRequest(
                                encrypt = true,
                                paths = listOf(entry.path),
                                label = entry.name,
                            )
                        },
                        onDecrypt = {
                            zcryptRequest = ZcryptDialogRequest(
                                encrypt = false,
                                paths = listOf(entry.path),
                                label = entry.name,
                            )
                        },
                    )
                        }
                    }
                }
            }
        }
    }

    // Dialogs
    if (showMkdirDialog) {
        NameInputDialog(
            title = "New folder",
            initial = "",
            placeholder = "folder-name",
            confirmLabel = "Create",
            onDismiss = { showMkdirDialog = false },
            onConfirm = { name ->
                showMkdirDialog = false
                if (name.isNotBlank()) state.createFolder(name.trim())
            },
        )
    }

    if (showNewFileDialog) {
        NameInputDialog(
            title = "New file",
            initial = "",
            placeholder = "notes.md",
            confirmLabel = "Create",
            onDismiss = { showNewFileDialog = false },
            onConfirm = { name ->
                showNewFileDialog = false
                if (name.isNotBlank()) {
                    val path = "${state.currentDir.trimEnd('/')}/${name.trim()}"
                    scope.launch {
                        state.rpc.writeText(path, "").onSuccess {
                            state.loadDir(state.currentDir)
                            state.showToast("Created ${name.trim()}")
                        }.onFailure { state.showToast(it.message ?: "Create failed") }
                    }
                }
            },
        )
    }

    renameTarget?.let { target ->
        NameInputDialog(
            title = "Rename",
            initial = target.name,
            placeholder = target.name,
            confirmLabel = "Rename",
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                renameTarget = null
                if (newName.isNotBlank() && newName != target.name) {
                    state.renameEntry(target, newName.trim())
                }
            },
        )
    }

    zcryptRequest?.let { req ->
        ZcryptPasswordDialog(
            encrypt = req.encrypt,
            targetLabel = req.label,
            onDismiss = { zcryptRequest = null },
            onConfirm = { password, autoReencrypt ->
                zcryptRequest = null
                selectedPaths = emptySet()
                if (req.encrypt) {
                    state.zcryptEncrypt(req.paths, password)
                } else {
                    state.zcryptDecrypt(req.paths, password, autoReencryptOnExit = autoReencrypt)
                }
            },
        )
    }

    if (showSortMenu) {
        TguiActionSheet(
            title = "Sort Files",
            subtitle = "Active: ${sortField.label} (${if (sortAsc) "Ascending" else "Descending"})",
            onDismiss = { showSortMenu = false },
        ) {
            FileSortField.entries.forEach { f ->
                val active = sortField == f
                TguiActionRow(
                    icon = Icons.AutoMirrored.Outlined.Sort,
                    label = f.label,
                    accent = active,
                    trailing = if (active) (if (sortAsc) "ASC ↑" else "DESC ↓") else null,
                    onClick = {
                        if (sortField == f) state.updateFmSort(f.name, !sortAsc)
                        else state.updateFmSort(f.name, true)
                        showSortMenu = false
                    },
                )
            }
        }
    }

    if (deleteTargets.isNotEmpty()) {
        val count = deleteTargets.size
        TguiDialog(
            title = if (count == 1) "Delete ${deleteTargets.first().name}" else "Delete $count Items",
            onDismiss = { deleteTargets = emptyList() },
            confirmText = "Delete",
            danger = true,
            onConfirm = {
                val list = deleteTargets
                deleteTargets = emptyList()
                selectedPaths = emptySet()
                list.forEach { state.deleteEntry(it) }
            },
        ) {
            Text(
                text = "This permanently deletes the selected item(s) from Termux.",
                fontFamily = OutfitFont,
                fontSize = 13.sp,
                color = LocalTguiPalette.current.inkMuted,
            )
        }
    }

    infoTarget?.let { target ->
        val st = infoStat
        val p = LocalTguiPalette.current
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
                Text("PATH", fontFamily = JetBrainsMonoFont, fontSize = 9.5.sp, color = p.inkMuted)
                Text(target.path, fontFamily = JetBrainsMonoFont, fontSize = 11.sp, color = p.ink)
                Text("TYPE · ${if (target.isDir) "DIRECTORY" else classifyFile(target).name}", fontFamily = JetBrainsMonoFont, fontSize = 10.5.sp, color = p.inkMuted)
                if (target.isZcrypt) {
                    Text("ZCRYPT V1 · SCRYPT + AES-256-GCM", fontFamily = JetBrainsMonoFont, fontSize = 10.5.sp, color = p.accent)
                }
                if (target.isDir) {
                    if (st == null) {
                        Text("SIZE · CALCULATING…", fontFamily = JetBrainsMonoFont, fontSize = 10.5.sp, color = p.accent)
                    } else {
                        val approx = if (st.sizeTruncated) "+" else ""
                        Text(
                            "SIZE · ${formatBytes(st.size)}$approx (${st.size} B)",
                            fontFamily = JetBrainsMonoFont,
                            fontSize = 10.5.sp,
                            color = p.ink,
                        )
                        Text(
                            "CONTENTS · ${st.fileCount}$approx files, ${st.dirCount}$approx folders",
                            fontFamily = JetBrainsMonoFont,
                            fontSize = 10.5.sp,
                            color = p.inkMuted,
                        )
                    }
                } else {
                    Text(
                        "SIZE · ${formatBytes(target.size)} (${target.size} B)",
                        fontFamily = JetBrainsMonoFont,
                        fontSize = 10.5.sp,
                        color = p.ink,
                    )
                }
                Text("MODIFIED · ${df.format(Date(target.modified))}", fontFamily = JetBrainsMonoFont, fontSize = 10.5.sp, color = p.inkMuted)
                if (st != null) {
                    Text("PERMS · ${st.permissions}", fontFamily = JetBrainsMonoFont, fontSize = 10.5.sp, color = p.inkMuted)
                    if (st.isSymlink) {
                        Text("SYMLINK → ${st.symlinkTarget}", fontFamily = JetBrainsMonoFont, fontSize = 10.5.sp, color = p.ink)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ZcryptPasswordDialog(
    encrypt: Boolean,
    targetLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (password: String, autoReencryptOnExit: Boolean) -> Unit,
) {
    val p = LocalTguiPalette.current
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var autoReencrypt by remember { mutableStateOf(true) }
    val mismatch = encrypt && confirm.isNotEmpty() && password != confirm
    val canSubmit = password.isNotEmpty() && (!encrypt || password == confirm)

    TguiDialog(
        title = if (encrypt) "Encrypt with zcrypt" else "Decrypt with zcrypt",
        onDismiss = onDismiss,
        confirmText = if (encrypt) "Encrypt" else "Decrypt",
        confirmEnabled = canSubmit,
        onConfirm = { if (canSubmit) onConfirm(password, autoReencrypt) },
    ) {
        Text(
            text = if (encrypt) "Encrypt $targetLabel (folders are processed recursively; filenames encrypted)."
            else "Decrypt $targetLabel in place and restore original filename(s).",
            fontFamily = OutfitFont,
            fontSize = 12.5.sp,
            color = p.inkMuted,
        )
        TguiTextField(
            value = password,
            onValueChange = { password = it },
            label = "Password",
            placeholder = "Enter passphrase",
            isPassword = true,
            onImeAction = { if (canSubmit) onConfirm(password, autoReencrypt) },
        )
        if (encrypt) {
            TguiTextField(
                value = confirm,
                onValueChange = { confirm = it },
                label = "Confirm Password",
                placeholder = "Re-enter passphrase",
                isPassword = true,
                onImeAction = { if (canSubmit) onConfirm(password, autoReencrypt) },
            )
            if (mismatch) {
                Text(
                    text = "PASSWORDS DO NOT MATCH",
                    fontFamily = JetBrainsMonoFont,
                    fontSize = 10.sp,
                    color = p.danger,
                )
            }
        } else {
            TguiCheckbox(
                checked = autoReencrypt,
                onCheckedChange = { autoReencrypt = it },
                label = "Auto-re-encrypt on exit",
                subtitle = "Re-encrypts on background or screen lock · key stays in RAM only",
            )
        }
    }
}

@Composable
private fun BreadcrumbBar(
    currentDir: String,
    homeDir: String,
    onNavigate: (String) -> Unit,
) {
    val segments = remember(currentDir, homeDir) {
        val list = mutableListOf<Pair<String, String>>()
        if (currentDir.startsWith(homeDir)) {
            list.add("~" to homeDir)
            val rel = currentDir.removePrefix(homeDir).trimStart('/')
            var acc = homeDir
            if (rel.isNotEmpty()) {
                rel.split('/').forEach { part ->
                    acc = "$acc/$part"
                    list.add(part to acc)
                }
            }
        } else {
            list.add("/" to "/")
            var acc = ""
            currentDir.trimStart('/').split('/').filter { it.isNotEmpty() }.forEach { part ->
                acc = "$acc/$part"
                list.add(part to acc)
            }
        }
        list
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        segments.forEachIndexed { idx, (label, path) ->
            if (idx > 0) {
                Text(" / ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (idx == segments.lastIndex) FontWeight.SemiBold else FontWeight.Normal,
                color = if (idx == segments.lastIndex) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable { onNavigate(path) }
                    .padding(horizontal = 3.dp, vertical = 2.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileListRow(
    entry: FileEntry,
    state: TguiState,
    zoomLevel: Int = 1,
    selected: Boolean,
    selectionActive: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onInfo: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onEncrypt: () -> Unit,
    onDecrypt: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val thumb = rememberFileThumbnail(entry, state)
    val isVideo = !entry.isDir && classifyFile(entry) == PreviewKind.VIDEO
    val df = remember { SimpleDateFormat("MMM d, HH:mm", Locale.ENGLISH) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f)
                else MaterialTheme.colorScheme.surface,
            )
            .border(
                0.5.dp,
                if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline,
                RoundedCornerShape(9.dp),
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(
                horizontal = 10.dp,
                vertical = when (zoomLevel) {
                    0 -> 4.dp
                    1 -> 8.dp
                    2 -> 10.dp
                    else -> 12.dp
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (selectionActive) {
            Icon(
                if (selected) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        val thumbDp = when (zoomLevel) {
            0 -> 30.dp
            1 -> 38.dp
            2 -> 52.dp
            else -> 68.dp
        }
        Box(
            modifier = Modifier
                .size(thumbDp)
                .clip(RoundedCornerShape(3.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (thumb != null) {
                Image(
                    bitmap = thumb.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                if (isVideo) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.62f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Outlined.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = Color.White,
                        )
                    }
                }
            } else {
                Icon(
                    fileIconFor(entry),
                    contentDescription = null,
                    modifier = Modifier.size(19.dp),
                    tint = fileTintFor(entry),
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = LocalTguiPalette.current.ink,
                    fontWeight = if (entry.isDir) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (entry.isZcrypt) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFFF59E0B).copy(alpha = 0.18f))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    ) {
                        Text(
                            "ZCRYPT",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
                            color = Color(0xFFF59E0B),
                        )
                    }
                }
            }
            Text(
                text = if (entry.isDir) df.format(Date(entry.modified))
                else "${formatBytes(entry.size)} • ${df.format(Date(entry.modified))}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        TguiIconKey(
            icon = Icons.Outlined.MoreVert,
            contentDescription = "More",
            onClick = { menuOpen = true },
            size = 28.dp,
        )
        if (menuOpen) {
            TguiActionSheet(
                title = entry.name,
                subtitle = entry.path,
                onDismiss = { menuOpen = false },
            ) {
                TguiActionRow(Icons.Outlined.Info, "Properties & Info", onClick = { menuOpen = false; onInfo() })
                if (entry.isDir || !entry.isZcrypt) {
                    TguiActionRow(Icons.Outlined.Lock, "Encrypt (zcrypt)", accent = true, onClick = { menuOpen = false; onEncrypt() })
                }
                if (entry.isDir || entry.isZcrypt) {
                    TguiActionRow(Icons.Outlined.LockOpen, "Decrypt (zcrypt)", accent = true, onClick = { menuOpen = false; onDecrypt() })
                }
                TguiActionRow(Icons.Outlined.ContentCopy, "Copy", onClick = { menuOpen = false; onCopy() })
                TguiActionRow(Icons.Outlined.ContentCut, "Move", onClick = { menuOpen = false; onMove() })
                TguiActionRow(Icons.Outlined.DriveFileRenameOutline, "Rename", onClick = { menuOpen = false; onRename() })
                TguiActionRow(Icons.Outlined.Delete, "Delete", danger = true, onClick = { menuOpen = false; onDelete() })
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileGridCard(
    entry: FileEntry,
    state: TguiState,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val thumb = rememberFileThumbnail(entry, state)
    val isVideo = !entry.isDir && classifyFile(entry) == PreviewKind.VIDEO
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(3.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f)
                else MaterialTheme.colorScheme.surface,
            )
            .border(
                0.5.dp,
                if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline,
                RoundedCornerShape(3.dp),
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.25f)
                .clip(RoundedCornerShape(3.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (thumb != null) {
                Image(
                    bitmap = thumb.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                if (isVideo) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.62f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Outlined.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = Color.White,
                        )
                    }
                }
            } else {
                Icon(fileIconFor(entry), contentDescription = null, modifier = Modifier.size(28.dp), tint = fileTintFor(entry))
            }
            if (entry.isZcrypt) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFFF59E0B).copy(alpha = 0.9f))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                ) {
                    Text("ZC", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                }
            }
        }
        Text(
            text = entry.name,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun rememberFileThumbnail(entry: FileEntry, state: TguiState): Bitmap? {
    val context = LocalContext.current
    val kind = remember(entry.path, entry.isZcrypt) { if (entry.isDir) null else classifyFile(entry) }
    // Privacy rule: never cache or thumbnail zcrypt-encrypted files
    val supportsThumb = !entry.isZcrypt && (kind == PreviewKind.IMAGE || kind == PreviewKind.VIDEO)
    val key = remember(entry.path, entry.modified, entry.size) { ThumbCache.cacheKey(entry) }
    var bmp by remember(key) { mutableStateOf(if (supportsThumb) ThumbCache.lru.get(key) else null) }

    LaunchedEffect(key) {
        if (!supportsThumb || bmp != null) return@LaunchedEffect
        val loaded = withContext(ThumbCache.thumbDispatcher) {
            val db = MediaCacheDb.getInstance(context)
            // 1. Check SQLite media index + disk cache first (instant on revisit)
            val cached = db.get(entry.path, entry.modified, entry.size)
            if (cached != null) {
                val decoded = BitmapFactory.decodeFile(cached.thumbFile)
                if (decoded != null) return@withContext decoded
            }
            val disk = ThumbCache.diskFile(context, key)
            if (disk.exists() && disk.length() > 0) {
                val decoded = BitmapFactory.decodeFile(disk.absolutePath)
                if (decoded != null) {
                    db.put(entry, decoded.width, decoded.height, 0L, disk.absolutePath)
                    return@withContext decoded
                }
            }

            // 2. Decode from Termux ParcelFileDescriptor
            val fd = state.rpc.openFileFd(entry.path) ?: return@withContext null
            try {
                var metaW = 0
                var metaH = 0
                var durationMs = 0L
                val extracted: Bitmap? = if (kind == PreviewKind.VIDEO) {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(fd.fileDescriptor)
                        durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                        metaW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                        metaH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                            retriever.getScaledFrameAtTime(
                                -1L,
                                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                                320,
                                320,
                            ) ?: retriever.getFrameAtTime()
                        } else {
                            retriever.getFrameAtTime()
                        }
                    } catch (_: Throwable) {
                        null
                    } finally {
                        try { retriever.release() } catch (_: Throwable) {}
                    }
                } else {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFileDescriptor(fd.fileDescriptor, null, opts)
                    metaW = opts.outWidth
                    metaH = opts.outHeight
                    var sample = 1
                    while (opts.outWidth / sample > 280 || opts.outHeight / sample > 280) sample *= 2
                    val dec = BitmapFactory.Options().apply { inSampleSize = sample }
                    BitmapFactory.decodeFileDescriptor(fd.fileDescriptor, null, dec)
                }

                // 3. Persist compressed JPEG + SQLite index (only for unencrypted media)
                if (extracted != null) {
                    try {
                        FileOutputStream(disk).use { fos ->
                            extracted.compress(Bitmap.CompressFormat.JPEG, 80, fos)
                        }
                        db.put(entry, metaW, metaH, durationMs, disk.absolutePath)
                    } catch (_: Throwable) {}
                }
                extracted
            } catch (_: Throwable) {
                null
            } finally {
                try { fd.close() } catch (_: Throwable) {}
            }
        }
        if (loaded != null) {
            ThumbCache.lru.put(key, loaded)
            bmp = loaded
        }
    }
    return bmp
}

@Composable
private fun ToolbarIconBtn(
    icon: ImageVector,
    desc: String,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(if (highlighted) MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surface)
            .border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(3.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = desc,
            modifier = Modifier.size(16.dp),
            tint = if (highlighted) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun MiniActionChip(
    icon: ImageVector,
    label: String,
    accent: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(3.dp))
            .background(if (accent) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(13.dp),
            tint = if (accent) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurface,
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = if (accent) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
internal fun NameInputDialog(
    title: String,
    initial: String,
    placeholder: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    TguiDialog(
        title = title,
        onDismiss = onDismiss,
        confirmText = confirmLabel,
        confirmEnabled = value.isNotBlank(),
        onConfirm = { if (value.isNotBlank()) onConfirm(value) },
    ) {
        TguiTextField(
            value = value,
            onValueChange = { value = it },
            label = "Name",
            placeholder = placeholder,
            onImeAction = { if (value.isNotBlank()) onConfirm(value) },
        )
    }
}

private fun fileIconFor(entry: FileEntry): ImageVector {
    if (entry.isDir) return Icons.Outlined.Folder
    return when (classifyFile(entry)) {
        PreviewKind.ZCRYPT -> Icons.Outlined.Lock
        PreviewKind.IMAGE -> Icons.Outlined.Image
        PreviewKind.PDF -> Icons.Outlined.PictureAsPdf
        PreviewKind.AUDIO -> Icons.Outlined.AudioFile
        PreviewKind.VIDEO -> Icons.Outlined.VideoFile
        PreviewKind.ARCHIVE -> Icons.Outlined.Archive
        PreviewKind.MARKDOWN -> Icons.Outlined.Description
        PreviewKind.CODE -> Icons.Outlined.Code
        PreviewKind.BINARY -> Icons.AutoMirrored.Outlined.InsertDriveFile
    }
}

@Composable
private fun fileTintFor(entry: FileEntry): Color {
    if (entry.isDir) return MaterialTheme.colorScheme.secondary
    return when (classifyFile(entry)) {
        PreviewKind.ZCRYPT -> Color(0xFFF59E0B)
        PreviewKind.IMAGE -> Color(0xFF38BDF8)
        PreviewKind.PDF -> Color(0xFFF87171)
        PreviewKind.AUDIO -> Color(0xFFC084FC)
        PreviewKind.VIDEO -> Color(0xFFFB923C)
        PreviewKind.ARCHIVE -> Color(0xFFFACC15)
        PreviewKind.MARKDOWN, PreviewKind.CODE -> MaterialTheme.colorScheme.onSurface
        PreviewKind.BINARY -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}
