package io.skipday.tgui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

fun formatStorageBytes(bytes: Long): String = when {
    bytes <= 0L -> "0 B"
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
}

@Composable
fun StorageManagerCard(state: TguiState) {
    val p = LocalTguiPalette.current
    val scan = state.storageScan
    val reclaimable = scan?.reclaimableBytes ?: state.getCacheSizeBytes()
    val termuxTotal = scan?.termuxTotalBytes ?: 0L

    TguiSectionCard(
        title = "Storage Manager",
        trailing = {
            if (state.storageScanning) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(12.dp),
                        strokeWidth = 1.8.dp,
                        color = p.accent,
                    )
                    Text(
                        text = "SCANNING",
                        fontFamily = JetBrainsMonoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.5.sp,
                        color = p.accent,
                    )
                }
            } else {
                Text(
                    text = if (scan != null) "${formatStorageBytes(reclaimable)} CLEANABLE" else formatStorageBytes(reclaimable),
                    fontFamily = JetBrainsMonoFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    color = if (reclaimable > 0L) p.accent else p.inkMuted,
                )
            }
        },
    ) {
        if (scan != null && termuxTotal > 0L) {
            val reclaimRatio = (reclaimable.toFloat() / termuxTotal.toFloat()).coerceIn(0f, 1f)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Termux: ${formatStorageBytes(termuxTotal)}",
                    fontFamily = JetBrainsMonoFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    color = p.ink,
                )
                if (scan.deviceFreeBytes > 0L) {
                    Text(
                        text = "${formatStorageBytes(scan.deviceFreeBytes)} free on phone",
                        fontFamily = JetBrainsMonoFont,
                        fontSize = 10.sp,
                        color = p.inkMuted,
                    )
                }
            }
            // Braun horizontal bar showing reclaimable share of Termux storage
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(TguiCorner)
                    .background(p.surfaceSubtle)
                    .border(1.dp, p.border, TguiCorner),
            ) {
                if (reclaimRatio > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(reclaimRatio.coerceAtLeast(0.03f))
                            .fillMaxHeight()
                            .background(p.accent),
                    )
                }
            }
        } else {
            Text(
                text = "Scan & clean Gradle, pnpm, npm, pip, APT, browser, temp & GEMUX caches.",
                style = MaterialTheme.typography.bodySmall,
                color = p.inkMuted,
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TguiButton(
                text = if (scan == null) "Scan & Clean" else "Manage (${scan.items.size})",
                icon = Icons.Outlined.CleaningServices,
                accent = true,
                onClick = {
                    state.showStorageSheet = true
                    if (state.storageScan == null && !state.storageScanning) {
                        state.scanStorage()
                    }
                },
                modifier = Modifier.weight(1f),
            )
            if (scan != null) {
                TguiButton(
                    text = "Rescan",
                    icon = Icons.Outlined.Refresh,
                    accent = false,
                    enabled = !state.storageScanning,
                    onClick = { state.scanStorage() },
                )
            }
        }
    }
}

@Composable
fun StorageManagerSheet(
    state: TguiState,
    onDismiss: () -> Unit,
) {
    val p = LocalTguiPalette.current
    val scan = state.storageScan
    val items = scan?.items.orEmpty()

    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmingClean by remember { mutableStateOf(false) }

    // Keep selection in sync when items refresh after cleaning
    LaunchedEffect(items) {
        val valid = items.map { it.id }.toSet()
        selectedIds = selectedIds.intersect(valid)
        if (selectedIds.isEmpty()) confirmingClean = false
    }

    val selectedItems = items.filter { it.id in selectedIds }
    val selectedBytes = selectedItems.sumOf { it.bytes }
    val allSelected = items.isNotEmpty() && selectedIds.size == items.size

    TguiActionSheet(
        title = "Storage Manager",
        subtitle = buildString {
            if (scan != null && scan.termuxTotalBytes > 0L) {
                append("Termux ${formatStorageBytes(scan.termuxTotalBytes)}")
                append(" · ")
            }
            append("${formatStorageBytes(scan?.reclaimableBytes ?: 0L)} cleanable")
        },
        onDismiss = {
            if (!state.storageCleaning) onDismiss()
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
        // Summary KPI strip
        if (scan != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StorageStatBox(
                    label = "TERMUX",
                    value = if (scan.termuxTotalBytes > 0L) formatStorageBytes(scan.termuxTotalBytes) else "--",
                    modifier = Modifier.weight(1f),
                )
                StorageStatBox(
                    label = "CLEANABLE",
                    value = formatStorageBytes(scan.reclaimableBytes),
                    highlight = scan.reclaimableBytes > 0L,
                    modifier = Modifier.weight(1f),
                )
                StorageStatBox(
                    label = "PHONE FREE",
                    value = if (scan.deviceFreeBytes > 0L) formatStorageBytes(scan.deviceFreeBytes) else "--",
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (!state.connected) {
            Text(
                text = "Termux bridge offline — showing GEMUX app caches only. Start X11 to scan Termux caches.",
                style = MaterialTheme.typography.bodySmall,
                color = p.accent,
            )
        }

        if (state.storageError != null) {
            Text(
                text = state.storageError!!,
                style = MaterialTheme.typography.bodySmall,
                color = p.danger,
            )
        }

        // Toolbar: Select All / Clear + Rescan
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .clip(TguiCorner)
                        .background(p.surfaceSubtle)
                        .border(1.dp, p.border, TguiCorner)
                        .clickable(enabled = items.isNotEmpty() && !state.storageCleaning) {
                            confirmingClean = false
                            selectedIds = if (allSelected) emptySet() else items.map { it.id }.toSet()
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = if (allSelected) "DESELECT ALL" else "SELECT ALL (${items.size})",
                        fontFamily = JetBrainsMonoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        letterSpacing = 0.6.sp,
                        color = p.ink,
                    )
                }
                if (selectedIds.isNotEmpty()) {
                    Text(
                        text = "${selectedIds.size} selected · ${formatStorageBytes(selectedBytes)}",
                        fontFamily = JetBrainsMonoFont,
                        fontSize = 10.5.sp,
                        color = p.accent,
                    )
                }
            }
            TguiIconKey(
                icon = Icons.Outlined.Refresh,
                contentDescription = "Rescan",
                onClick = {
                    if (!state.storageScanning && !state.storageCleaning) {
                        confirmingClean = false
                        state.scanStorage()
                    }
                },
                size = 28.dp,
            )
        }

        // Main content: loading / empty / multi-select list
        when {
            state.storageScanning && scan == null -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = p.accent,
                    )
                    Spacer(Modifier.size(10.dp))
                    Text(
                        text = "Scanning Termux & GEMUX caches...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = p.inkMuted,
                    )
                }
            }

            items.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        Icons.Outlined.Storage,
                        contentDescription = null,
                        tint = p.inkMuted,
                        modifier = Modifier.size(26.dp),
                    )
                    Text(
                        text = "No prunable caches found",
                        style = MaterialTheme.typography.titleSmall,
                        color = p.ink,
                    )
                    Text(
                        text = "Your Termux & GEMUX cache directories are clean.",
                        style = MaterialTheme.typography.bodySmall,
                        color = p.inkMuted,
                    )
                }
            }

            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items.forEach { item ->
                        val checked = item.id in selectedIds
                        StorageItemRow(
                            item = item,
                            checked = checked,
                            enabled = !state.storageCleaning,
                            onToggle = {
                                confirmingClean = false
                                selectedIds = if (checked) selectedIds - item.id else selectedIds + item.id
                            },
                        )
                    }
                }
            }
        }

        // Bottom clean action bar with two-step confirm
        if (confirmingClean && selectedIds.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(TguiCorner)
                    .background(p.surfaceSubtle)
                    .border(1.dp, p.accent.copy(alpha = 0.6f), TguiCorner)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Delete ${selectedIds.size} selected cache(s) (${formatStorageBytes(selectedBytes)})? Build/package caches will re-download automatically next time they're needed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = p.ink,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TguiButton(
                        text = "Cancel",
                        accent = false,
                        enabled = !state.storageCleaning,
                        onClick = { confirmingClean = false },
                        modifier = Modifier.weight(1f),
                    )
                    TguiButton(
                        text = if (state.storageCleaning) "Cleaning..." else "Confirm Clean",
                        icon = Icons.Outlined.DeleteOutline,
                        accent = true,
                        enabled = !state.storageCleaning,
                        onClick = {
                            val toClean = selectedIds
                            confirmingClean = false
                            state.cleanStorage(toClean) {
                                selectedIds = emptySet()
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        } else {
            TguiButton(
                text = when {
                    state.storageCleaning -> "Cleaning selected..."
                    selectedIds.isEmpty() -> "Select items to clean"
                    else -> "Clean Selected (${formatStorageBytes(selectedBytes)})"
                },
                icon = Icons.Outlined.CleaningServices,
                accent = selectedIds.isNotEmpty() && !state.storageCleaning,
                enabled = selectedIds.isNotEmpty() && !state.storageCleaning,
                onClick = { confirmingClean = true },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        }
    }
}

@Composable
private fun StorageStatBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
) {
    val p = LocalTguiPalette.current
    Column(
        modifier = modifier
            .clip(TguiCorner)
            .background(p.surfaceSubtle)
            .border(1.dp, p.border, TguiCorner)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFont,
            fontWeight = FontWeight.Bold,
            fontSize = 8.5.sp,
            letterSpacing = 0.7.sp,
            color = p.inkMuted,
            maxLines = 1,
            softWrap = false,
        )
        Text(
            text = value,
            fontFamily = JetBrainsMonoFont,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            color = if (highlight) p.accent else p.ink,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun StorageItemRow(
    item: StorageItem,
    checked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    val p = LocalTguiPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TguiCorner)
            .background(if (checked) p.accent.copy(alpha = 0.10f) else p.surfaceSubtle)
            .border(
                1.dp,
                if (checked) p.accent.copy(alpha = 0.7f) else p.border,
                TguiCorner,
            )
            .clickable(enabled = enabled, onClick = onToggle)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Braun square checkbox
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(TguiCorner)
                .background(if (checked) p.accent else p.surface)
                .border(1.dp, if (checked) p.accent else p.borderStrong, TguiCorner),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(
                    Icons.Outlined.Check,
                    contentDescription = null,
                    tint = p.onAccent,
                    modifier = Modifier.size(13.dp),
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = item.name,
                    fontFamily = OutfitFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = p.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Box(
                    modifier = Modifier
                        .clip(TguiCorner)
                        .background(p.surface)
                        .border(1.dp, p.border, TguiCorner)
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = item.category,
                        fontFamily = JetBrainsMonoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 8.5.sp,
                        letterSpacing = 0.5.sp,
                        color = p.inkMuted,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            Text(
                text = item.description,
                style = MaterialTheme.typography.bodySmall,
                color = p.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.path,
                fontFamily = JetBrainsMonoFont,
                fontSize = 9.5.sp,
                color = p.inkMuted.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Text(
            text = formatStorageBytes(item.bytes),
            fontFamily = JetBrainsMonoFont,
            fontWeight = FontWeight.Bold,
            fontSize = 11.5.sp,
            color = if (checked) p.accent else p.ink,
            maxLines = 1,
            softWrap = false,
        )
    }
}
