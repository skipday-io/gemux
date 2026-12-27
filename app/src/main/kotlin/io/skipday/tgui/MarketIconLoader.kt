package io.skipday.tgui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Multi-layer icon resolver for Termux Market packages:
 * 1. Local installed desktop icon (via GEMUX iconCache / TermuxBridge)
 * 2. Curated official PNGs (Flathub 128x128 AppStream icons & Dashboard Icons CDN)
 * 3. Homepage domain favicon (filtering out generic code forges like github.com)
 * 4. Braun-minimalist monogram tile fallback
 */
object MarketIconLoader {
    private const val FLATHUB_ICON_BASE =
        "https://dl.flathub.org/repo/appstream/x86_64/icons/128x128/"
    private const val DASHBOARD_ICON_BASE =
        "https://cdn.jsdelivr.net/gh/homarr-labs/dashboard-icons/png/"
    private const val MISS_TTL_MS = 7L * 24L * 60L * 60L * 1000L
    private const val MAX_DOWNLOAD_BYTES = 512 * 1024

    private val memCache = LruCache<String, Bitmap>(180)
    private val memMisses = ConcurrentHashMap<String, Long>()
    private val netSemaphore = Semaphore(6)

    private val FLATHUB_ICONS: Map<String, String> = mapOf(
        "firefox" to "org.mozilla.firefox",
        "chromium" to "org.chromium.Chromium",
        "vlc" to "org.videolan.VLC",
        "vlc-qt" to "org.videolan.VLC",
        "gimp" to "org.gimp.GIMP",
        "inkscape" to "org.inkscape.Inkscape",
        "geany" to "org.geany.Geany",
        "mpv" to "io.mpv.Mpv",
        "mpv-x" to "io.mpv.Mpv",
        "mousepad" to "org.xfce.mousepad",
        "abiword" to "com.abisource.AbiWord",
        "audacity" to "org.audacityteam.Audacity",
        "blender" to "org.blender.Blender",
        "krita" to "org.kde.krita",
        "kdenlive" to "org.kde.kdenlive",
        "kate" to "org.kde.kate",
        "konsole" to "org.kde.konsole",
        "dolphin" to "org.kde.dolphin",
        "okular" to "org.kde.okular",
        "gwenview" to "org.kde.gwenview",
        "libreoffice" to "org.libreoffice.LibreOffice",
        "filezilla" to "org.filezillaproject.Filezilla",
        "transmission-gtk" to "com.transmissionbt.Transmission",
        "qbittorrent" to "org.qbittorrent.qBittorrent",
        "keepassxc" to "org.keepassxc.KeePassXC",
        "hexchat" to "io.github.Hexchat",
        "pidgin" to "im.pidgin.Pidgin",
        "meld" to "org.gnome.meld",
        "gnumeric" to "org.gnumeric.Gnumeric",
        "evince" to "org.gnome.Evince",
        "eog" to "org.gnome.eog",
        "ristretto" to "org.xfce.ristretto",
        "galculator" to "io.github.galculator.galculator",
        "stellarium" to "org.stellarium.Stellarium",
        "dosbox" to "com.dosbox.DOSBox",
        "dosbox-staging" to "io.github.dosbox-staging",
        "scummvm" to "org.scummvm.ScummVM",
        "xonotic" to "org.xonotic.Xonotic",
        "supertuxkart" to "net.supertuxkart.SuperTuxKart",
        "openttd" to "org.openttd.OpenTTD",
        "retroarch" to "org.libretro.RetroArch",
        "remmina" to "org.remmina.Remmina",
        "wireshark-gtk" to "org.wireshark.Wireshark",
        "wireshark-qt" to "org.wireshark.Wireshark",
        "xournalpp" to "com.github.xournalpp.xournalpp",
        "zathura" to "org.pwmt.zathura",
        "rhythmbox" to "org.gnome.Rhythmbox3",
        "strawberry" to "org.strawberrymusicplayer.strawberry",
        "deadbeef" to "music.deadbeef.DeaDBeeF",
        "gpicview" to "org.lxde.GPicView",
        "emacs-x" to "org.gnu.emacs",
        "emacs" to "org.gnu.emacs",
        "octave" to "org.octave.Octave",
        "obs-studio" to "com.obsproject.Studio",
    )

    private val DASHBOARD_ICONS: Map<String, String> = mapOf(
        "neovim" to "neovim",
        "vim" to "vim",
        "git" to "git",
        "gh" to "github",
        "nodejs" to "nodejs",
        "nodejs-lts" to "nodejs",
        "python" to "python",
        "python2" to "python",
        "rust" to "rust",
        "golang" to "go",
        "ruby" to "ruby",
        "php" to "php",
        "perl" to "perl",
        "lua" to "lua",
        "lua53" to "lua",
        "lua54" to "lua",
        "openjdk-17" to "java",
        "openjdk-21" to "java",
        "kotlin" to "kotlin",
        "zig" to "zig",
        "cmake" to "cmake",
        "nginx" to "nginx",
        "apache2" to "apache",
        "caddy" to "caddy",
        "redis" to "redis",
        "postgresql" to "postgres",
        "mariadb" to "mariadb",
        "sqlite" to "sqlite",
        "openssh" to "openssh",
        "wireguard-tools" to "wireguard",
        "tailscale" to "tailscale",
        "cloudflared" to "cloudflare",
        "tor" to "tor",
        "syncthing" to "syncthing",
        "rclone" to "rclone",
        "ffmpeg" to "ffmpeg",
        "imagemagick" to "imagemagick",
        "alacritty" to "alacritty",
        "kitty" to "kitty",
        "zsh" to "zsh",
        "fish" to "fish",
        "ansible" to "ansible",
        "terraform" to "terraform",
        "kubectl" to "kubernetes",
        "helm" to "helm",
        "hugo" to "hugo",
        "grafana" to "grafana",
        "prometheus" to "prometheus",
        "ollama" to "ollama",
        "code-oss" to "vscode",
        "code-server" to "vscode",
        "jupyter" to "jupyter",
        "docker" to "docker",
        "podman" to "podman",
        "aria2" to "aria2",
        "mosquitto" to "mosquitto",
        "haproxy" to "haproxy",
        "influxdb" to "influxdb",
        "memcached" to "memcached",
        "elasticsearch" to "elasticsearch",
    )

    private val GENERIC_HOSTS: Set<String> = setOf(
        "github.com",
        "gitlab.com",
        "bitbucket.org",
        "codeberg.org",
        "sr.ht",
        "git.sr.ht",
        "sourceforge.net",
        "savannah.gnu.org",
        "savannah.nongnu.org",
        "invent.kde.org",
        "gitlab.gnome.org",
        "gitlab.freedesktop.org",
        "cgit.freedesktop.org",
        "freedesktop.org",
        "gnu.org",
        "ftp.gnu.org",
        "nongnu.org",
        "debian.org",
        "packages.debian.org",
        "archlinux.org",
        "launchpad.net",
        "pypi.org",
        "npmjs.com",
        "crates.io",
        "pkg.go.dev",
        "cpan.org",
        "metacpan.org",
        "rubygems.org",
        "packagist.org",
        "wikipedia.org",
        "en.wikipedia.org",
        "x.org",
        "kernel.org",
        "apache.org",
        "termux.dev",
        "termux.com",
    )

    fun peek(pkg: MarketPackage, state: TguiState): Bitmap? {
        memCache.get(pkg.name)?.let { return it }
        val localApp = findLocalApp(pkg.name, state.apps)
        if (localApp != null && localApp.iconPath.isNotEmpty()) {
            state.iconCache[localApp.iconPath]?.let { bmp ->
                memCache.put(pkg.name, bmp)
                return bmp
            }
        }
        return null
    }

    suspend fun load(context: Context, pkg: MarketPackage, state: TguiState): Bitmap? {
        peek(pkg, state)?.let { return it }

        // Layer 1: Local installed desktop icon via TermuxBridge
        val localApp = findLocalApp(pkg.name, state.apps)
        if (localApp != null && localApp.iconPath.isNotEmpty()) {
            val cached = state.iconCache[localApp.iconPath]
            if (cached != null) {
                memCache.put(pkg.name, cached)
                return cached
            }
            val bytes = state.rpc.readBytes(localApp.iconPath, 256 * 1024)
            if (bytes != null) {
                val bmp = withContext(Dispatchers.Default) {
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }
                if (bmp != null) {
                    state.iconCache[localApp.iconPath] = bmp
                    memCache.put(pkg.name, bmp)
                    return bmp
                }
            }
        }

        // Check in-memory negative cache
        val now = System.currentTimeMillis()
        memMisses[pkg.name]?.let { ts ->
            if (now - ts < MISS_TTL_MS) return null
        }

        return withContext(Dispatchers.IO) {
            val cacheDir = File(context.cacheDir, "market_icons").apply { mkdirs() }
            val safeKey = pkg.name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val pngFile = File(cacheDir, "$safeKey.png")
            val missFile = File(cacheDir, "$safeKey.miss")

            // Disk cache hit
            if (pngFile.isFile && pngFile.length() > 0L) {
                val decoded = runCatching { BitmapFactory.decodeFile(pngFile.absolutePath) }.getOrNull()
                if (decoded != null) {
                    memCache.put(pkg.name, decoded)
                    return@withContext decoded
                }
            }

            // Disk negative cache hit
            if (missFile.isFile && (now - missFile.lastModified()) < MISS_TTL_MS) {
                memMisses[pkg.name] = missFile.lastModified()
                return@withContext null
            }

            val candidates = buildCandidateUrls(pkg)
            if (candidates.isEmpty()) {
                memMisses[pkg.name] = now
                return@withContext null
            }

            var sawHttpResponse = false
            netSemaphore.withPermit {
                for (url in candidates) {
                    val outcome = fetchBitmap(url)
                    if (outcome.sawHttp) sawHttpResponse = true
                    val bmp = outcome.bitmap
                    if (bmp != null) {
                        val scaled = downscaleIfNeeded(bmp, 128)
                        savePng(pngFile, scaled)
                        if (missFile.exists()) missFile.delete()
                        memCache.put(pkg.name, scaled)
                        return@withPermit scaled
                    }
                }
                if (sawHttpResponse) {
                    memMisses[pkg.name] = now
                    runCatching { missFile.writeText("0") }
                }
                null
            }
        }
    }

    private fun findLocalApp(pkgName: String, apps: List<DesktopApp>): DesktopApp? {
        if (apps.isEmpty()) return null
        val lower = pkgName.lowercase(Locale.ROOT)
        return apps.firstOrNull { app ->
            app.iconPath.isNotEmpty() && (
                app.id.equals(lower, ignoreCase = true) ||
                    app.name.equals(lower, ignoreCase = true) ||
                    app.exec.substringBefore(' ').substringAfterLast('/').equals(lower, ignoreCase = true)
                )
        }
    }

    private fun buildCandidateUrls(pkg: MarketPackage): List<String> {
        val urls = ArrayList<String>(3)
        val lower = pkg.name.lowercase(Locale.ROOT)

        // Layer 2a: Curated Flathub 128x128 official PNG
        FLATHUB_ICONS[lower]?.let { appId ->
            urls.add("$FLATHUB_ICON_BASE$appId.png")
        }

        // Layer 2b: Curated Dashboard Icons PNG
        DASHBOARD_ICONS[lower]?.let { slug ->
            urls.add("$DASHBOARD_ICON_BASE$slug.png")
        }

        // Layer 3: Homepage domain favicon (excluding generic forges)
        extractFaviconHost(pkg.homepage)?.let { host ->
            val encoded = runCatching { URLEncoder.encode(host, "UTF-8") }.getOrDefault(host)
            urls.add("https://www.google.com/s2/favicons?domain=$encoded&sz=128")
        }

        return urls
    }

    private fun extractFaviconHost(homepage: String): String? {
        if (!homepage.startsWith("http://") && !homepage.startsWith("https://")) return null
        val rawHost = runCatching { Uri.parse(homepage).host }.getOrNull()?.lowercase(Locale.ROOT)
            ?: return null
        if (rawHost.isBlank() || !rawHost.contains('.')) return null
        val bare = rawHost.removePrefix("www.")
        if (bare in GENERIC_HOSTS) return null
        if (bare.endsWith(".sourceforge.net") || bare.endsWith(".sourceforge.io")) return null
        return rawHost
    }

    private data class FetchOutcome(val bitmap: Bitmap?, val sawHttp: Boolean)

    private fun fetchBitmap(urlStr: String): FetchOutcome {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000
                readTimeout = 5000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "GEMUX/1.0 (Android)")
                setRequestProperty("Accept", "image/png,image/webp,image/*,*/*;q=0.8")
            }
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                return FetchOutcome(null, sawHttp = true)
            }
            val bytes = conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > MAX_DOWNLOAD_BYTES) return FetchOutcome(null, sawHttp = true)
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
            if (bytes.isEmpty()) return FetchOutcome(null, sawHttp = true)
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            if (bmp == null || bmp.width < 24 || bmp.height < 24) {
                return FetchOutcome(null, sawHttp = true)
            }
            FetchOutcome(bmp, sawHttp = true)
        } catch (_: Throwable) {
            FetchOutcome(null, sawHttp = false)
        } finally {
            conn?.disconnect()
        }
    }

    private fun downscaleIfNeeded(bmp: Bitmap, maxDim: Int): Bitmap {
        val w = bmp.width
        val h = bmp.height
        if (w <= maxDim && h <= maxDim) return bmp
        val scale = maxDim.toFloat() / maxOf(w, h).toFloat()
        return Bitmap.createScaledBitmap(
            bmp,
            (w * scale).toInt().coerceAtLeast(1),
            (h * scale).toInt().coerceAtLeast(1),
            true,
        )
    }

    private fun savePng(file: File, bmp: Bitmap) {
        runCatching {
            val tmp = File(file.parentFile, "${file.name}.tmp")
            FileOutputStream(tmp).use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
            }
            if (!tmp.renameTo(file)) tmp.delete()
        }
    }
}

@Composable
internal fun MarketPackageIcon(
    pkg: MarketPackage,
    state: TguiState,
    size: Dp = 40.dp,
) {
    val p = LocalTguiPalette.current
    val context = LocalContext.current
    var bitmap by remember(pkg.name, state.apps.size) {
        mutableStateOf(MarketIconLoader.peek(pkg, state))
    }

    LaunchedEffect(pkg.name, pkg.installed, state.apps.size) {
        if (bitmap == null) {
            bitmap = MarketIconLoader.load(context, pkg, state)
        }
    }

    val isX11 = pkg.repo == "x11"
    Box(
        modifier = Modifier
            .size(size)
            .clip(TguiCorner)
            .background(if (bitmap != null) p.surfaceSubtle else if (isX11) p.accent.copy(alpha = 0.12f) else p.surfaceSubtle)
            .border(
                1.dp,
                if (bitmap != null) p.border else if (isX11) p.accent.copy(alpha = 0.45f) else p.border,
                TguiCorner,
            ),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = pkg.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(5.dp),
            )
        } else {
            val monogram = remember(pkg.name) {
                val clean = pkg.name.removePrefix("lib").ifEmpty { pkg.name }
                val parts = clean.split('-', '_', '.').filter { it.isNotEmpty() }
                when {
                    parts.size >= 2 -> "${parts[0].first()}${parts[1].first()}"
                    clean.length >= 2 -> clean.substring(0, 2)
                    else -> clean
                }.uppercase(Locale.ROOT)
            }
            Text(
                text = monogram,
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = if (size >= 46.dp) 15.sp else 12.sp,
                color = if (isX11) p.accent else p.inkMuted,
            )
        }
    }
}
