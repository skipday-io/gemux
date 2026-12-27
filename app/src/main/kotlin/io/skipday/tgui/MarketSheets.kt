package io.skipday.tgui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

@Composable
internal fun MarketPackageDetailSheet(
    pkg: MarketPackage,
    state: TguiState,
    onDismiss: () -> Unit,
) {
    val p = LocalTguiPalette.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val matchingDesktopApp = remember(pkg.name, state.apps) {
        state.findDesktopAppForPackage(pkg.name)
    }
    val jobRunning = state.activePkgJob?.running == true
    val hasHomepage = pkg.homepage.startsWith("http://") || pkg.homepage.startsWith("https://")
    val homepageHost = remember(pkg.homepage) {
        if (hasHomepage) runCatching { Uri.parse(pkg.homepage).host }.getOrNull().orEmpty() else ""
    }
    val homepageLabel = remember(homepageHost) {
        val h = homepageHost.lowercase(Locale.ROOT)
        when {
            h.contains("github.com") -> "GitHub Repo"
            h.contains("gitlab.") -> "GitLab Repo"
            h.contains("codeberg.org") || h.contains("bitbucket.org") || h.contains("sr.ht") -> "Source Repo"
            else -> "Homepage"
        }
    }
    val termuxRecipeUrl = remember(pkg.name, pkg.repo) {
        val dir = when (pkg.repo) {
            "x11" -> "x11-packages"
            "root" -> "root-packages"
            else -> "packages"
        }
        "https://github.com/termux/termux-packages/tree/master/$dir/${pkg.name}"
    }
    val isOfficialVerified = pkg.sha256.isNotEmpty() && pkg.repo in setOf("main", "x11", "root")

    fun openUrl(url: String) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    TguiActionSheet(
        title = pkg.name,
        subtitle = buildString {
            append(pkg.repo.uppercase(Locale.ROOT))
            if (pkg.section.isNotEmpty()) append(" · ${pkg.section}")
            append(" · v${pkg.version}")
        },
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MarketPackageIcon(pkg = pkg, state = state, size = 48.dp)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = if (pkg.summary.isNotEmpty()) pkg.summary else pkg.name,
                        fontFamily = OutfitFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.5.sp,
                        color = p.ink,
                    )
                    if (homepageHost.isNotEmpty()) {
                        Text(
                            text = homepageHost,
                            fontFamily = JetBrainsMonoFont,
                            fontSize = 10.sp,
                            color = p.inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Verification / Provenance strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(TguiCorner)
                    .background(if (isOfficialVerified) p.live.copy(alpha = 0.10f) else p.surfaceSubtle)
                    .border(
                        1.dp,
                        if (isOfficialVerified) p.live.copy(alpha = 0.45f) else p.border,
                        TguiCorner,
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.VerifiedUser,
                    contentDescription = null,
                    tint = if (isOfficialVerified) p.live else p.inkMuted,
                    modifier = Modifier.size(16.dp),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = if (isOfficialVerified) {
                            "OFFICIAL TERMUX REPO (${pkg.repo.uppercase(Locale.ROOT)})"
                        } else {
                            "LOCAL / UNINDEXED PACKAGE"
                        },
                        fontFamily = JetBrainsMonoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.5.sp,
                        color = if (isOfficialVerified) p.live else p.ink,
                    )
                    Text(
                        text = if (isOfficialVerified) {
                            "GPG-signed index · SHA-256 verified by APT before install"
                        } else {
                            "No repo SHA-256 index entry — inspect source before trusting"
                        },
                        fontFamily = OutfitFont,
                        fontSize = 11.sp,
                        color = p.inkMuted,
                    )
                }
            }

            if (pkg.description.isNotEmpty()) {
                Text(
                    text = pkg.description,
                    fontFamily = OutfitFont,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = p.inkMuted,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(TguiCorner)
                    .background(p.surfaceSubtle)
                    .border(1.dp, p.border, TguiCorner)
                    .padding(10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                PkgMetaCell(
                    label = "STATUS",
                    value = when {
                        pkg.upgradable -> "UPGRADE"
                        pkg.installed -> "INSTALLED"
                        else -> "AVAILABLE"
                    },
                )
                PkgMetaCell("DOWNLOAD", formatPkgSize(pkg.downloadSizeBytes))
                PkgMetaCell("DISK", formatPkgSize(pkg.installedSizeKb * 1024L))
                PkgMetaCell("DEPS", pkg.dependsCount.toString())
            }

            if (pkg.upgradable && pkg.installedVersion.isNotEmpty()) {
                Text(
                    text = "Installed: ${pkg.installedVersion}  →  Available: ${pkg.version}",
                    fontFamily = JetBrainsMonoFont,
                    fontSize = 10.5.sp,
                    color = p.accent,
                )
            }

            // Detailed Metadata card
            if (
                pkg.maintainer.isNotEmpty() ||
                pkg.architecture.isNotEmpty() ||
                pkg.sha256.isNotEmpty() ||
                pkg.dependsList.isNotEmpty() ||
                hasHomepage
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(TguiCorner)
                        .background(p.surfaceSubtle)
                        .border(1.dp, p.border, TguiCorner)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    if (pkg.maintainer.isNotEmpty()) {
                        PkgDetailRow("MAINTAINER", pkg.maintainer)
                    }
                    if (pkg.architecture.isNotEmpty()) {
                        PkgDetailRow("ARCH", pkg.architecture)
                    }
                    if (hasHomepage) {
                        PkgDetailRow(homepageLabel.uppercase(Locale.ROOT), pkg.homepage)
                    }
                    if (pkg.sha256.isNotEmpty()) {
                        val shortSha = if (pkg.sha256.length > 20) {
                            "${pkg.sha256.take(12)}…${pkg.sha256.takeLast(8)}"
                        } else {
                            pkg.sha256
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    clipboard.setText(AnnotatedString(pkg.sha256))
                                    state.showToast("SHA-256 copied")
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    text = "SHA-256",
                                    fontFamily = JetBrainsMonoFont,
                                    fontSize = 8.5.sp,
                                    color = p.inkMuted,
                                )
                                Text(
                                    text = shortSha,
                                    fontFamily = JetBrainsMonoFont,
                                    fontSize = 11.sp,
                                    color = p.ink,
                                )
                            }
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = "Copy SHA-256",
                                tint = p.inkMuted,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                    if (pkg.dependsList.isNotEmpty()) {
                        PkgDetailRow("DEPENDS", pkg.dependsList)
                    }
                }
            }

            // Primary package actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (pkg.upgradable) {
                    TguiButton(
                        text = "Update",
                        icon = Icons.Outlined.SystemUpdateAlt,
                        accent = true,
                        enabled = !jobRunning,
                        onClick = {
                            onDismiss()
                            state.runPackageAction("upgrade", listOf(pkg.name))
                        },
                        modifier = Modifier.weight(1f),
                    )
                } else if (!pkg.installed) {
                    TguiButton(
                        text = "Install",
                        icon = Icons.Outlined.Download,
                        accent = true,
                        enabled = !jobRunning,
                        onClick = {
                            onDismiss()
                            state.runPackageAction("install", listOf(pkg.name))
                        },
                        modifier = Modifier.weight(1f),
                    )
                } else if (matchingDesktopApp != null) {
                    TguiButton(
                        text = "Launch",
                        icon = Icons.Outlined.PlayArrow,
                        accent = true,
                        onClick = {
                            onDismiss()
                            state.launchApp(matchingDesktopApp)
                        },
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    TguiButton(
                        text = "Open in Terminal",
                        icon = Icons.Outlined.Terminal,
                        accent = true,
                        onClick = {
                            onDismiss()
                            state.launchMarketPackage(pkg)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }

                if (pkg.installed) {
                    TguiButton(
                        text = "Uninstall",
                        icon = Icons.Outlined.DeleteOutline,
                        accent = false,
                        danger = true,
                        enabled = !jobRunning,
                        onClick = {
                            onDismiss()
                            state.runPackageAction("uninstall", listOf(pkg.name))
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Source & Homepage links
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (hasHomepage) {
                    TguiButton(
                        text = homepageLabel,
                        icon = Icons.Outlined.OpenInNew,
                        accent = false,
                        onClick = { openUrl(pkg.homepage) },
                        modifier = Modifier.weight(1f),
                    )
                }
                TguiButton(
                    text = "Build Recipe",
                    icon = Icons.Outlined.Code,
                    accent = false,
                    onClick = { openUrl(termuxRecipeUrl) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun PkgDetailRow(label: String, value: String) {
    val p = LocalTguiPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFont,
            fontSize = 8.5.sp,
            color = p.inkMuted,
        )
        Text(
            text = value,
            fontFamily = JetBrainsMonoFont,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = p.ink,
        )
    }
}

@Composable
internal fun MarketJobLogSheet(
    job: PackageJobState,
    lines: List<String>,
    onCancel: () -> Unit,
    onDismissJob: () -> Unit,
    onHide: () -> Unit,
) {
    val p = LocalTguiPalette.current
    val logScroll = rememberScrollState()
    LaunchedEffect(lines.size) {
        logScroll.scrollTo(logScroll.maxValue)
    }

    TguiActionSheet(
        title = "APT · ${job.label}",
        subtitle = when {
            job.running -> "Running non-interactive apt-get..."
            job.exitCode == 0 -> "Completed successfully"
            else -> "Exited with code ${job.exitCode}"
        },
        onDismiss = onHide,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 340.dp)
                    .clip(TguiCorner)
                    .background(p.bg)
                    .border(1.dp, p.border, TguiCorner)
                    .verticalScroll(logScroll)
                    .padding(10.dp),
            ) {
                Text(
                    text = lines.joinToString("\n").ifEmpty { "Starting..." },
                    fontFamily = JetBrainsMonoFont,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = p.ink,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (job.running) {
                    TguiButton(
                        text = "Cancel",
                        danger = true,
                        onClick = onCancel,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    TguiButton(
                        text = "Dismiss",
                        accent = false,
                        onClick = onDismissJob,
                        modifier = Modifier.weight(1f),
                    )
                }
                TguiButton(
                    text = "Hide",
                    accent = !job.running,
                    onClick = onHide,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
internal fun MarketJobStatusBar(
    job: PackageJobState,
    lastLine: String,
    onExpand: () -> Unit,
    onCancelOrDismiss: () -> Unit,
) {
    val p = LocalTguiPalette.current
    val statusColor = when {
        job.running -> p.accent
        job.exitCode == 0 -> p.live
        else -> p.danger
    }
    Column(modifier = Modifier.fillMaxWidth().background(p.surfaceElevated)) {
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(statusColor))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onExpand)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (job.running) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = statusColor,
                )
            } else {
                Icon(
                    Icons.Outlined.Terminal,
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(15.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${job.label.uppercase(Locale.ROOT)} · ${if (job.running) "RUNNING" else if (job.exitCode == 0) "DONE" else "FAILED"}",
                    fontFamily = JetBrainsMonoFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.5.sp,
                    color = statusColor,
                    maxLines = 1,
                )
                if (lastLine.isNotEmpty()) {
                    Text(
                        text = lastLine,
                        fontFamily = JetBrainsMonoFont,
                        fontSize = 10.sp,
                        color = p.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            TguiIconKey(
                icon = Icons.Outlined.Close,
                contentDescription = if (job.running) "Cancel" else "Dismiss",
                size = 26.dp,
                onClick = onCancelOrDismiss,
            )
        }
    }
}

@Composable
private fun PkgMetaCell(label: String, value: String) {
    val p = LocalTguiPalette.current
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFont,
            fontSize = 8.5.sp,
            letterSpacing = 0.6.sp,
            color = p.inkMuted,
        )
        Text(
            text = value,
            fontFamily = JetBrainsMonoFont,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            color = p.ink,
        )
    }
}

internal fun formatPkgSize(bytes: Long): String = when {
    bytes <= 0L -> "—"
    bytes < 1024L -> "${bytes}B"
    bytes < 1024L * 1024L -> "${bytes / 1024L}K"
    else -> String.format(Locale.US, "%.1fM", bytes / (1024.0 * 1024.0))
}
