package io.skipday.tgui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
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

enum class AppsSection(val label: String) {
    INSTALLED("Installed"),
    MARKET("Market"),
}

enum class MarketFilter(val label: String) {
    FEATURED("Featured"),
    X11("X11 GUI"),
    ALL("All"),
    INSTALLED("Installed"),
    UPGRADABLE("Updates"),
}

private val FEATURED_ORDER: Map<String, Int> = listOf(
    "firefox", "chromium", "geany", "thunar", "vlc", "gimp", "inkscape",
    "mousepad", "xfce4-terminal", "alacritty", "gpicview", "mpv",
    "neovim", "tmux", "git", "nodejs", "python", "rust", "golang",
    "ripgrep", "fd", "fzf", "btop", "htop", "openssh", "curl", "jq",
).withIndex().associate { it.value to it.index }

@Composable
fun MarketContent(state: TguiState) {
    val p = LocalTguiPalette.current
    var selectedPkg by remember { mutableStateOf<MarketPackage?>(null) }

    LaunchedEffect(state.connected) {
        if (state.connected && state.marketPackages.isEmpty() && !state.marketLoading) {
            state.loadMarketPackages()
        }
    }

    val filtered = remember(state.marketPackages, state.marketFilter, state.marketQuery) {
        val q = state.marketQuery.trim().lowercase(Locale.ROOT)
        val base = when (state.marketFilter) {
            MarketFilter.FEATURED -> state.marketPackages
                .filter { it.name in FEATURED_ORDER }
                .sortedBy { FEATURED_ORDER[it.name] ?: Int.MAX_VALUE }
            MarketFilter.X11 -> state.marketPackages.filter { it.repo == "x11" }
            MarketFilter.ALL -> state.marketPackages
            MarketFilter.INSTALLED -> state.marketPackages.filter { it.installed }
            MarketFilter.UPGRADABLE -> state.marketPackages.filter { it.upgradable }
        }
        if (q.isEmpty()) {
            base
        } else {
            base.filter { pkg ->
                pkg.name.lowercase(Locale.ROOT).contains(q) ||
                    pkg.summary.lowercase(Locale.ROOT).contains(q)
            }.sortedWith(
                compareBy<MarketPackage>(
                    { !it.name.equals(q, ignoreCase = true) },
                    { !it.name.startsWith(q, ignoreCase = true) },
                    { !it.installed },
                    { it.name },
                ),
            )
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(state.marketFilter, state.marketQuery) {
        listState.scrollToItem(0)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CompactSearchBar(
                value = state.marketQuery,
                onValueChange = { state.marketQuery = it },
                placeholder = "Search ${state.marketPackages.size} Termux packages...",
                modifier = Modifier.weight(1f),
            )
            TguiIconKey(
                icon = Icons.Outlined.Refresh,
                contentDescription = "Sync repositories",
                size = 38.dp,
                active = state.activePkgJob?.let { it.running && it.action == "update" } == true,
                onClick = {
                    if (state.activePkgJob?.running == true) {
                        state.pkgJobSheetExpanded = true
                    } else {
                        state.runPackageAction("update")
                    }
                },
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MarketFilter.entries.forEach { filter ->
                val selected = state.marketFilter == filter
                val chipLabel = when (filter) {
                    MarketFilter.INSTALLED -> "${filter.label} (${state.marketInstalledCount})"
                    MarketFilter.UPGRADABLE -> if (state.marketUpgradableCount > 0) {
                        "${filter.label} (${state.marketUpgradableCount})"
                    } else filter.label
                    else -> filter.label
                }
                Box(
                    modifier = Modifier
                        .clip(TguiCornerTight)
                        .background(if (selected) p.ink else p.surface)
                        .border(1.dp, if (selected) p.ink else p.border, TguiCornerTight)
                        .clickable { state.marketFilter = filter }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = chipLabel.uppercase(),
                        fontFamily = JetBrainsMonoFont,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        fontSize = 10.sp,
                        letterSpacing = 0.6.sp,
                        color = if (selected) p.bg else p.inkMuted,
                    )
                }
            }
        }

        if (state.marketFilter == MarketFilter.UPGRADABLE && state.marketUpgradableCount > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .clip(TguiCorner)
                    .background(p.surface)
                    .border(1.dp, p.accent, TguiCorner)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${state.marketUpgradableCount} PACKAGES UPGRADABLE",
                        fontFamily = JetBrainsMonoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = p.accent,
                    )
                    Text(
                        text = "Runs apt-get update && apt-get upgrade non-interactively",
                        fontFamily = OutfitFont,
                        fontSize = 11.sp,
                        color = p.inkMuted,
                    )
                }
                TguiButton(
                    text = "Upgrade All",
                    accent = true,
                    enabled = state.activePkgJob?.running != true,
                    onClick = { state.runPackageAction("upgradeAll") },
                )
            }
        }

        if (state.marketFilter == MarketFilter.X11 && !state.x11RepoEnabled && !state.marketLoading) {
            Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                TguiSectionCard(title = "X11 Repository Not Enabled") {
                    Text(
                        text = "Install Termux's x11-repo to browse desktop GUI apps (Firefox, Chromium, GIMP, VLC, Geany, Thunar).",
                        style = MaterialTheme.typography.bodySmall,
                        color = p.inkMuted,
                    )
                    TguiButton(
                        text = "Enable x11-repo",
                        icon = Icons.Outlined.Download,
                        accent = true,
                        enabled = state.activePkgJob?.running != true,
                        onClick = { state.runPackageAction("enableX11") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.marketLoading && state.marketPackages.isEmpty() -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp,
                            color = p.accent,
                        )
                        Text(
                            text = "INDEXING TERMUX CATALOG...",
                            fontFamily = JetBrainsMonoFont,
                            fontSize = 10.sp,
                            color = p.inkMuted,
                        )
                    }
                }
                state.marketError != null && state.marketPackages.isEmpty() -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = if (state.bridgeStale) {
                                "Termux bridge is running an older APK. Restart X11 to reload."
                            } else {
                                state.marketError ?: "Failed to load catalog"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = p.danger,
                        )
                        TguiButton(
                            text = if (state.bridgeStale) "Restart X11" else "Retry",
                            accent = true,
                            onClick = {
                                if (state.bridgeStale) {
                                    state.startTermuxSession()
                                } else {
                                    state.loadMarketPackages(forceRefresh = true)
                                }
                            },
                        )
                    }
                }
                filtered.isEmpty() -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = if (state.marketFilter == MarketFilter.UPGRADABLE) {
                                "All packages are up to date"
                            } else {
                                "No matching packages"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = p.ink,
                        )
                        if (state.marketPackages.isEmpty()) {
                            TguiButton(
                                text = "Sync Repositories",
                                icon = Icons.Outlined.Refresh,
                                accent = true,
                                enabled = state.activePkgJob?.running != true,
                                onClick = { state.runPackageAction("update") },
                            )
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(filtered, key = { it.name }) { pkg ->
                            MarketPackageRow(
                                pkg = pkg,
                                state = state,
                                busy = state.activePkgJob?.let { it.running && pkg.name in it.packages } == true,
                                anyJobRunning = state.activePkgJob?.running == true,
                                onClick = { selectedPkg = pkg },
                                onQuickAction = {
                                    val action = when {
                                        pkg.upgradable -> "upgrade"
                                        !pkg.installed -> "install"
                                        else -> null
                                    }
                                    if (action != null) {
                                        state.runPackageAction(action, listOf(pkg.name))
                                    } else {
                                        selectedPkg = pkg
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        state.activePkgJob?.let { job ->
            MarketJobStatusBar(
                job = job,
                lastLine = state.pkgJobLogLines.lastOrNull().orEmpty(),
                onExpand = { state.pkgJobSheetExpanded = true },
                onCancelOrDismiss = {
                    if (job.running) state.cancelActivePackageJob() else state.dismissPackageJob()
                },
            )
        }
    }

    selectedPkg?.let { pkg ->
        MarketPackageDetailSheet(
            pkg = pkg,
            state = state,
            onDismiss = { selectedPkg = null },
        )
    }

    if (state.pkgJobSheetExpanded) {
        state.activePkgJob?.let { job ->
            MarketJobLogSheet(
                job = job,
                lines = state.pkgJobLogLines,
                onCancel = { state.cancelActivePackageJob() },
                onDismissJob = { state.dismissPackageJob() },
                onHide = { state.pkgJobSheetExpanded = false },
            )
        }
    }
}

@Composable
private fun MarketPackageRow(
    pkg: MarketPackage,
    state: TguiState,
    busy: Boolean,
    anyJobRunning: Boolean,
    onClick: () -> Unit,
    onQuickAction: () -> Unit,
) {
    val p = LocalTguiPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(TguiCorner)
            .background(p.surface)
            .border(1.dp, if (pkg.upgradable) p.accent.copy(alpha = 0.65f) else p.border, TguiCorner)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        MarketPackageIcon(pkg = pkg, state = state, size = 40.dp)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = pkg.name,
                    fontFamily = JetBrainsMonoFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                    color = p.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Box(
                    modifier = Modifier
                        .clip(TguiCornerTight)
                        .background(if (pkg.repo == "x11") p.accent.copy(alpha = 0.16f) else p.surfaceSubtle)
                        .border(0.5.dp, if (pkg.repo == "x11") p.accent else p.border, TguiCornerTight)
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = pkg.repo.uppercase(Locale.ROOT),
                        fontFamily = JetBrainsMonoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 8.5.sp,
                        color = if (pkg.repo == "x11") p.accent else p.inkMuted,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                if (pkg.installedSizeKb > 0) {
                    Text(
                        text = formatPkgSize(pkg.installedSizeKb * 1024L),
                        fontFamily = JetBrainsMonoFont,
                        fontSize = 9.5.sp,
                        color = p.inkMuted,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            Text(
                text = pkg.summary.ifEmpty { "v${pkg.version}" },
                fontFamily = OutfitFont,
                fontSize = 11.5.sp,
                color = p.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        val pillText = when {
            busy -> "..."
            pkg.upgradable -> "UPDATE"
            pkg.installed -> "INSTALLED"
            else -> "GET"
        }
        val pillBg = when {
            pkg.upgradable -> p.accent
            pkg.installed -> p.surfaceSubtle
            else -> p.ink
        }
        val pillFg = when {
            pkg.upgradable -> p.onAccent
            pkg.installed -> p.live
            else -> p.bg
        }
        Box(
            modifier = Modifier
                .clip(TguiCornerTight)
                .background(pillBg)
                .border(1.dp, if (pkg.installed && !pkg.upgradable) p.border else pillBg, TguiCornerTight)
                .clickable(enabled = !anyJobRunning || pkg.installed) { onQuickAction() }
                .padding(horizontal = 8.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 1.5.dp,
                    color = pillFg,
                )
            } else {
                Text(
                    text = pillText,
                    fontFamily = JetBrainsMonoFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.5.sp,
                    letterSpacing = 0.5.sp,
                    color = pillFg,
                )
            }
        }
    }
}
