package io.skipday.tgui

import android.content.Context
import android.content.Intent
import android.os.ParcelFileDescriptor
import com.termux.x11.ICmdEntryInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class TermuxStatus(
    val home: String = "/data/data/com.termux/files/home",
    val prefix: String = "/data/data/com.termux/files/usr",
    val display: String = ":0",
    val openboxRunning: Boolean = false,
    val matchboxRunning: Boolean = false,
    val wmctrlAvailable: Boolean = false,
    val tmuxAvailable: Boolean = false,
    val terminalAvailable: Boolean = false,
    val thunarAvailable: Boolean = false,
    val memUsedMb: Long = 0,
    val memTotalMb: Long = 0,
    val termuxDrawOverApps: Boolean = false,
    val bridgeApkPath: String = "",
)

data class DesktopApp(
    val id: String,
    val name: String,
    val comment: String,
    val exec: String,
    val iconPath: String,
    val category: String,
    val terminal: Boolean,
)

data class XWindowInfo(
    val id: String,
    val desktop: Int,
    val pid: Int,
    val title: String,
    val isActive: Boolean = false,
)

data class TmuxSession(
    val name: String,
    val windows: String,
    val attached: Boolean,
)

data class FileEntry(
    val name: String,
    val path: String,
    val isDir: Boolean,
    val size: Long,
    val modified: Long,
    val readable: Boolean,
    val writable: Boolean,
    val ext: String,
    val isZcrypt: Boolean = false,
)

data class DirListing(
    val path: String,
    val parent: String,
    val home: String,
    val prefix: String,
    val entries: List<FileEntry>,
    val dirMtime: Long = 0L,
    val unchanged: Boolean = false,
)

data class TextFileContent(
    val path: String,
    val name: String,
    val size: Long,
    val truncated: Boolean,
    val writable: Boolean,
    val content: String,
)

data class OpenedTerminal(
    val pfd: ParcelFileDescriptor,
    val pid: Int,
    val shell: String,
    val shellPath: String,
    val cwd: String,
)

data class FileStat(
    val name: String,
    val path: String,
    val isDir: Boolean,
    val size: Long,
    val mtime: Long,
    val permissions: String,
    val isSymlink: Boolean,
    val symlinkTarget: String,
    val canRead: Boolean,
    val canWrite: Boolean,
    val canExecute: Boolean,
    val fileCount: Long = 0L,
    val dirCount: Long = 0L,
    val sizeTruncated: Boolean = false,
)

data class ArchiveEntry(
    val name: String,
    val size: Long,
    val compressedSize: Long,
    val isDir: Boolean,
)

data class HexSlice(
    val totalSize: Long,
    val offset: Long,
    val length: Int,
    val bytes: ByteArray,
)

data class ZcryptResult(
    val processed: Int,
    val skipped: Int,
    val failed: Int,
    val errors: List<String>,
    val outputPaths: List<String> = emptyList(),
)

data class ZcryptPeekResult(
    val peekPath: String,
    val originalName: String,
    val size: Long,
)

data class MarketPackage(
    val name: String,
    val version: String,
    val installedVersion: String = "",
    val repo: String = "main",
    val section: String = "",
    val summary: String = "",
    val description: String = "",
    val homepage: String = "",
    val maintainer: String = "",
    val architecture: String = "",
    val dependsList: String = "",
    val sha256: String = "",
    val filename: String = "",
    val downloadSizeBytes: Long = 0L,
    val installedSizeKb: Long = 0L,
    val dependsCount: Int = 0,
    val installed: Boolean = false,
    val upgradable: Boolean = false,
)

data class PackageCatalogResult(
    val x11RepoEnabled: Boolean,
    val installedCount: Int,
    val upgradableCount: Int,
    val packages: List<MarketPackage>,
)

data class PackageJobState(
    val id: String,
    val action: String,
    val packages: List<String>,
    val label: String,
    val running: Boolean = true,
    val exitCode: Int = -1,
)

data class PackageJobPollResult(
    val running: Boolean,
    val exitCode: Int,
    val totalLines: Int,
    val lines: List<String>,
)

data class StorageItem(
    val id: String,
    val name: String,
    val category: String,
    val path: String,
    val description: String,
    val bytes: Long,
    val isAppCache: Boolean = false,
)

data class StorageScanResult(
    val homeBytes: Long,
    val prefixBytes: Long,
    val deviceTotalBytes: Long,
    val deviceFreeBytes: Long,
    val items: List<StorageItem>,
) {
    val termuxTotalBytes: Long get() = homeBytes + prefixBytes
    val reclaimableBytes: Long get() = items.sumOf { it.bytes }
}

data class StorageCleanResult(
    val freedBytes: Long,
    val cleanedIds: List<String>,
    val errors: List<String>,
)

class TermuxRpcClient(private val serviceProvider: () -> ICmdEntryInterface?) {

    private suspend fun call(action: String, payload: JSONObject = JSONObject()): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            val svc = serviceProvider()
            if (svc == null || !svc.asBinder().isBinderAlive) {
                return@withContext Result.failure(IllegalStateException("Termux X11 session is not connected"))
            }
            try {
                val raw = svc.runShellRpc(action, payload.toString())
                val obj = JSONObject(raw)
                if (!obj.optBoolean("ok", false)) {
                    Result.failure(RuntimeException(obj.optString("error", "RPC failed")))
                } else {
                    Result.success(obj)
                }
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }

    suspend fun readBytes(path: String, maxBytes: Int = 1024 * 1024): ByteArray? =
        withContext(Dispatchers.IO) {
            val svc = serviceProvider() ?: return@withContext null
            if (!svc.asBinder().isBinderAlive) return@withContext null
            try {
                svc.readFileBytes(path, maxBytes)
            } catch (_: Throwable) {
                null
            }
        }

    suspend fun getStatus(): Result<TermuxStatus> = call("status").map { o ->
        TermuxStatus(
            home = o.optString("home", "/data/data/com.termux/files/home"),
            prefix = o.optString("prefix", "/data/data/com.termux/files/usr"),
            display = o.optString("display", ":0"),
            openboxRunning = o.optBoolean("openboxRunning"),
            matchboxRunning = o.optBoolean("matchboxRunning"),
            wmctrlAvailable = o.optBoolean("wmctrlAvailable"),
            tmuxAvailable = o.optBoolean("tmuxAvailable"),
            terminalAvailable = o.optBoolean("terminalAvailable"),
            thunarAvailable = o.optBoolean("thunarAvailable"),
            memUsedMb = o.optLong("memUsedMb"),
            memTotalMb = o.optLong("memTotalMb"),
            termuxDrawOverApps = o.optBoolean("termuxDrawOverApps", false),
            bridgeApkPath = o.optString("bridgeApkPath", ""),
        )
    }

    suspend fun listApps(): Result<List<DesktopApp>> = call("listApps").map { o ->
        val arr = o.optJSONArray("apps") ?: return@map emptyList()
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val a = arr.getJSONObject(i)
                add(
                    DesktopApp(
                        id = a.optString("id"),
                        name = a.optString("name"),
                        comment = a.optString("comment"),
                        exec = a.optString("exec"),
                        iconPath = a.optString("iconPath"),
                        category = a.optString("category", "Other"),
                        terminal = a.optBoolean("terminal"),
                    )
                )
            }
        }
    }

    suspend fun launchApp(id: String): Result<String> =
        call("launchApp", JSONObject().put("id", id)).map { it.optString("launched", id) }

    suspend fun listWindows(): Result<List<XWindowInfo>> = call("listWindows").map { o ->
        val arr = o.optJSONArray("windows") ?: return@map emptyList()
        val activeNorm = o.optString("activeId", "")
            .lowercase(java.util.Locale.ROOT)
            .removePrefix("0x")
            .trimStart('0')
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val w = arr.getJSONObject(i)
                val wid = w.optString("id")
                val norm = wid.lowercase(java.util.Locale.ROOT).removePrefix("0x").trimStart('0')
                add(
                    XWindowInfo(
                        id = wid,
                        desktop = w.optInt("desktop"),
                        pid = w.optInt("pid"),
                        title = w.optString("title", "Untitled"),
                        isActive = activeNorm.isNotEmpty() && norm == activeNorm,
                    )
                )
            }
        }
    }

    suspend fun focusWindow(id: String): Result<Unit> =
        call("focusWindow", JSONObject().put("id", id)).map { }

    suspend fun closeWindow(id: String): Result<Unit> =
        call("closeWindow", JSONObject().put("id", id)).map { }

    suspend fun listTmux(): Result<List<TmuxSession>> = call("listTmux").map { o ->
        val arr = o.optJSONArray("sessions") ?: return@map emptyList()
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val s = arr.getJSONObject(i)
                add(
                    TmuxSession(
                        name = s.optString("name"),
                        windows = s.optString("windows", "1"),
                        attached = s.optBoolean("attached"),
                    )
                )
            }
        }
    }

    suspend fun listDir(path: String, showHidden: Boolean, cachedMtime: Long = -1L): Result<DirListing> =
        call(
            "listDir",
            JSONObject()
                .put("path", path)
                .put("showHidden", showHidden)
                .put("cachedMtime", cachedMtime),
        ).map { o ->
            val arr = o.optJSONArray("entries")
            val entries = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val e = arr.getJSONObject(i)
                        add(
                            FileEntry(
                                name = e.optString("name"),
                                path = e.optString("path"),
                                isDir = e.optBoolean("isDir"),
                                size = e.optLong("size"),
                                modified = e.optLong("modified"),
                                readable = e.optBoolean("readable"),
                                writable = e.optBoolean("writable"),
                                ext = e.optString("ext"),
                                isZcrypt = e.optBoolean("isZcrypt", false),
                            )
                        )
                    }
                }
            }
            DirListing(
                path = o.optString("path", path),
                parent = o.optString("parent", ""),
                home = o.optString("home", "/data/data/com.termux/files/home"),
                prefix = o.optString("prefix", "/data/data/com.termux/files/usr"),
                entries = entries,
                dirMtime = o.optLong("dirMtime", 0L),
                unchanged = o.optBoolean("unchanged", false),
            )
        }

    suspend fun readText(path: String): Result<TextFileContent> =
        call("readText", JSONObject().put("path", path)).map { o ->
            TextFileContent(
                path = o.optString("path", path),
                name = o.optString("name"),
                size = o.optLong("size"),
                truncated = o.optBoolean("truncated"),
                writable = o.optBoolean("writable"),
                content = o.optString("content"),
            )
        }

    suspend fun writeText(path: String, content: String): Result<Unit> =
        call("writeText", JSONObject().put("path", path).put("content", content)).map { }

    suspend fun mkdir(path: String): Result<Unit> =
        call("mkdir", JSONObject().put("path", path)).map { }

    suspend fun rename(from: String, to: String): Result<Unit> =
        call("rename", JSONObject().put("from", from).put("to", to)).map { }

    suspend fun delete(path: String): Result<Unit> =
        call("delete", JSONObject().put("path", path)).map { }

    suspend fun openInTerminal(path: String, tmuxSession: String = ""): Result<Unit> =
        call("openInTerminal", JSONObject().put("path", path).put("tmuxSession", tmuxSession)).map { }

    suspend fun openInThunar(path: String): Result<Unit> =
        call("openInThunar", JSONObject().put("path", path)).map { }

    suspend fun openFileFd(path: String): ParcelFileDescriptor? = withContext(Dispatchers.IO) {
        val svc = serviceProvider() ?: return@withContext null
        if (!svc.asBinder().isBinderAlive) return@withContext null
        try { svc.openFileFd(path) } catch (_: Throwable) { null }
    }

    suspend fun openTerminal(cwd: String, cols: Int, rows: Int): Result<OpenedTerminal> =
        withContext(Dispatchers.IO) {
            val svc = serviceProvider()
            if (svc == null || !svc.asBinder().isBinderAlive) {
                return@withContext Result.failure(IllegalStateException("Termux session not connected"))
            }
            try {
                val b = svc.openTerminal(cwd, cols, rows)
                val err = b?.getString("error")
                if (!err.isNullOrEmpty()) return@withContext Result.failure(RuntimeException(err))
                @Suppress("DEPRECATION")
                val pfd = b?.getParcelable<ParcelFileDescriptor>("fd")
                    ?: return@withContext Result.failure(RuntimeException("No PTY descriptor returned"))
                val pid = b.getInt("pid", -1)
                val shell = b.getString("shell") ?: "sh"
                val shellPath = b.getString("shellPath") ?: shell
                val resolvedCwd = b.getString("cwd") ?: cwd
                Result.success(OpenedTerminal(pfd, pid, shell, shellPath, resolvedCwd))
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }

    fun resizeTerminal(pid: Int, cols: Int, rows: Int) {
        val svc = serviceProvider() ?: return
        if (!svc.asBinder().isBinderAlive) return
        try { svc.resizeTerminal(pid, cols, rows) } catch (_: Throwable) {}
    }

    fun closeTerminal(pid: Int) {
        val svc = serviceProvider() ?: return
        if (!svc.asBinder().isBinderAlive) return
        try { svc.closeTerminal(pid) } catch (_: Throwable) {}
    }

    suspend fun statPath(path: String): Result<FileStat> =
        call("statPath", JSONObject().put("path", path)).map { obj ->
            FileStat(
                name = obj.optString("name"),
                path = obj.optString("path"),
                isDir = obj.optBoolean("isDir"),
                size = obj.optLong("size"),
                mtime = obj.optLong("mtime"),
                permissions = obj.optString("permissions"),
                isSymlink = obj.optBoolean("isSymlink"),
                symlinkTarget = obj.optString("symlinkTarget"),
                canRead = obj.optBoolean("canRead"),
                canWrite = obj.optBoolean("canWrite"),
                canExecute = obj.optBoolean("canExecute"),
                fileCount = obj.optLong("fileCount", 0L),
                dirCount = obj.optLong("dirCount", 0L),
                sizeTruncated = obj.optBoolean("sizeTruncated", false),
            )
        }

    suspend fun copyPath(src: String, dstDir: String): Result<String> =
        call("copyPath", JSONObject().put("src", src).put("dstDir", dstDir)).map { it.optString("path") }

    suspend fun movePath(src: String, dstDir: String): Result<String> =
        call("movePath", JSONObject().put("src", src).put("dstDir", dstDir)).map { it.optString("path") }

    suspend fun listArchive(path: String): Result<List<ArchiveEntry>> =
        call("listArchive", JSONObject().put("path", path)).map { obj ->
            val arr = obj.optJSONArray("entries") ?: return@map emptyList()
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        ArchiveEntry(
                            name = o.optString("name"),
                            size = o.optLong("size"),
                            compressedSize = o.optLong("compressedSize"),
                            isDir = o.optBoolean("isDir"),
                        )
                    )
                }
            }
        }

    suspend fun extractArchive(path: String, destDir: String = ""): Result<String> =
        call("extractArchive", JSONObject().put("path", path).put("destDir", destDir)).map { it.optString("destDir") }

    suspend fun compressZip(paths: List<String>, outPath: String): Result<String> =
        call("compressZip", JSONObject().put("paths", JSONArray(paths)).put("outPath", outPath)).map { it.optString("path") }

    suspend fun searchFiles(path: String, query: String, showHidden: Boolean): Result<List<FileEntry>> =
        call("searchFiles", JSONObject().put("path", path).put("query", query).put("showHidden", showHidden)).map { obj ->
            val arr = obj.optJSONArray("entries") ?: return@map emptyList()
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val name = o.optString("name")
                    val dot = name.lastIndexOf('.')
                    val ext = if (!o.optBoolean("isDir") && dot > 0 && dot < name.length - 1) name.substring(dot + 1).lowercase() else ""
                    add(
                        FileEntry(
                            name = name,
                            path = o.optString("path"),
                            isDir = o.optBoolean("isDir"),
                            size = o.optLong("size"),
                            modified = o.optLong("mtime"),
                            readable = true,
                            writable = true,
                            ext = ext,
                            isZcrypt = o.optBoolean("isZcrypt", false),
                        )
                    )
                }
            }
        }

    suspend fun readHex(path: String, offset: Long = 0L, length: Int = 4096): Result<HexSlice> =
        call("readHex", JSONObject().put("path", path).put("offset", offset).put("length", length)).map { obj ->
            val hex = obj.optString("hex")
            val len = hex.length / 2
            val out = ByteArray(len)
            for (i in 0 until len) {
                out[i] = ((Character.digit(hex[i * 2], 16) shl 4) + Character.digit(hex[i * 2 + 1], 16)).toByte()
            }
            HexSlice(
                totalSize = obj.optLong("totalSize"),
                offset = obj.optLong("offset"),
                length = obj.optInt("length"),
                bytes = out,
            )
        }

    suspend fun zcryptEncrypt(paths: List<String>, password: String): Result<ZcryptResult> =
        call(
            "zcryptEncrypt",
            JSONObject().put("paths", JSONArray(paths)).put("password", password),
        ).map { parseZcryptResult(it) }

    suspend fun setX11Theme(dark: Boolean): Result<Unit> =
        call("setX11Theme", JSONObject().put("dark", dark)).map { }

    suspend fun setMobileMode(enabled: Boolean): Result<Unit> =
        call("setMobileMode", JSONObject().put("enabled", enabled)).map { }

    suspend fun zcryptDecrypt(paths: List<String>, password: String): Result<ZcryptResult> =
        call(
            "zcryptDecrypt",
            JSONObject().put("paths", JSONArray(paths)).put("password", password),
        ).map { parseZcryptResult(it) }

    suspend fun zcryptPeek(path: String, password: String): Result<ZcryptPeekResult> =
        call(
            "zcryptPeek",
            JSONObject().put("path", path).put("password", password),
        ).map { obj ->
            ZcryptPeekResult(
                peekPath = obj.optString("peekPath", ""),
                originalName = obj.optString("originalName", ""),
                size = obj.optLong("size", 0L),
            )
        }

    suspend fun zcryptWipePeek(path: String = ""): Result<Int> =
        call(
            "zcryptWipePeek",
            JSONObject().put("path", path),
        ).map { it.optInt("wiped", 0) }

    suspend fun loadPackageCatalog(force: Boolean = false): Result<PackageCatalogResult> =
        call("pkgCatalog", JSONObject().put("force", force)).mapCatching { meta ->
            val path = meta.optString("path", "")
            val x11Enabled = meta.optBoolean("x11RepoEnabled", false)
            val instCount = meta.optInt("installedCount", 0)
            val upgCount = meta.optInt("upgradableCount", 0)
            val list = ArrayList<MarketPackage>(meta.optInt("totalCount", 512).coerceAtLeast(16))
            if (path.isNotEmpty()) {
                val pfd = openFileFd(path)
                    ?: throw RuntimeException("Could not open package catalog stream")
                pfd.use { fd ->
                    java.io.BufferedReader(
                        java.io.InputStreamReader(java.io.FileInputStream(fd.fileDescriptor), Charsets.UTF_8),
                        32768,
                    ).use { br ->
                        var line = br.readLine()
                        while (line != null) {
                            if (line.isNotEmpty()) {
                                val o = JSONObject(line)
                                list.add(
                                    MarketPackage(
                                        name = o.optString("n"),
                                        version = o.optString("v"),
                                        installedVersion = o.optString("iv"),
                                        repo = o.optString("r", "main"),
                                        section = o.optString("sc"),
                                        summary = o.optString("s"),
                                        description = o.optString("d"),
                                        homepage = o.optString("h"),
                                        maintainer = o.optString("m"),
                                        architecture = o.optString("a"),
                                        dependsList = o.optString("dpl"),
                                        sha256 = o.optString("sha"),
                                        filename = o.optString("fn"),
                                        downloadSizeBytes = o.optLong("dl", 0L),
                                        installedSizeKb = o.optLong("is", 0L),
                                        dependsCount = o.optInt("dp", 0),
                                        installed = o.optBoolean("in", false),
                                        upgradable = o.optBoolean("up", false),
                                    ),
                                )
                            }
                            line = br.readLine()
                        }
                    }
                }
            }
            PackageCatalogResult(
                x11RepoEnabled = x11Enabled,
                installedCount = instCount,
                upgradableCount = upgCount,
                packages = list,
            )
        }

    suspend fun startPackageJob(action: String, packages: List<String> = emptyList()): Result<String> =
        call(
            "pkgJobStart",
            JSONObject().put("action", action).put("packages", JSONArray(packages)),
        ).map { it.optString("jobId") }

    suspend fun pollPackageJob(jobId: String, since: Int): Result<PackageJobPollResult> =
        call(
            "pkgJobPoll",
            JSONObject().put("jobId", jobId).put("since", since),
        ).map { o ->
            val arr = o.optJSONArray("lines")
            val lines = buildList(arr?.length() ?: 0) {
                if (arr != null) {
                    for (i in 0 until arr.length()) add(arr.optString(i))
                }
            }
            PackageJobPollResult(
                running = o.optBoolean("running", false),
                exitCode = o.optInt("exitCode", -1),
                totalLines = o.optInt("totalLines", since),
                lines = lines,
            )
        }

    suspend fun cancelPackageJob(jobId: String): Result<Unit> =
        call("pkgJobCancel", JSONObject().put("jobId", jobId)).map { }

    suspend fun resolvePackageBinary(name: String): Result<String> =
        call("pkgBinary", JSONObject().put("name", name)).map { it.optString("binary", name) }

    suspend fun scanStorage(): Result<StorageScanResult> =
        call("storageScan").map { obj ->
            val arr = obj.optJSONArray("items")
            val list = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        add(
                            StorageItem(
                                id = o.optString("id"),
                                name = o.optString("name"),
                                category = o.optString("category"),
                                path = o.optString("path"),
                                description = o.optString("description"),
                                bytes = o.optLong("bytes", 0L),
                                isAppCache = false,
                            )
                        )
                    }
                }
            }
            StorageScanResult(
                homeBytes = obj.optLong("homeBytes", 0L),
                prefixBytes = obj.optLong("prefixBytes", 0L),
                deviceTotalBytes = obj.optLong("deviceTotalBytes", 0L),
                deviceFreeBytes = obj.optLong("deviceFreeBytes", 0L),
                items = list,
            )
        }

    suspend fun cleanStorage(ids: List<String>): Result<StorageCleanResult> {
        val arr = JSONArray()
        ids.forEach { arr.put(it) }
        return call("storageClean", JSONObject().put("ids", arr)).map { obj ->
            val cleanedArr = obj.optJSONArray("cleaned")
            val errArr = obj.optJSONArray("errors")
            StorageCleanResult(
                freedBytes = obj.optLong("freedBytes", 0L),
                cleanedIds = buildList {
                    if (cleanedArr != null) {
                        for (i in 0 until cleanedArr.length()) add(cleanedArr.optString(i))
                    }
                },
                errors = buildList {
                    if (errArr != null) {
                        for (i in 0 until errArr.length()) add(errArr.optString(i))
                    }
                },
            )
        }
    }

    private fun parseZcryptResult(obj: JSONObject): ZcryptResult {
        val errArr = obj.optJSONArray("errors")
        val errs = buildList {
            if (errArr != null) {
                for (i in 0 until errArr.length()) add(errArr.optString(i))
            }
        }
        val outArr = obj.optJSONArray("outputPaths")
        val outs = buildList {
            if (outArr != null) {
                for (i in 0 until outArr.length()) {
                    val s = outArr.optString(i)
                    if (s.isNotEmpty()) add(s)
                }
            }
        }
        val processed = if (obj.has("count")) obj.optInt("count", 0) else obj.optInt("processed", 0)
        val failed = if (obj.has("failed")) obj.optInt("failed", 0) else errs.size
        return ZcryptResult(
            processed = processed,
            skipped = obj.optInt("skipped", 0),
            failed = failed,
            errors = errs,
            outputPaths = outs,
        )
    }
}

object TermuxSessionStarter {
    const val MANUAL_COMMAND =
        "APK=\$(pm path io.skipday.tgui | head -n 1 | cut -d: -f2); " +
            "CLASSPATH=\"\$APK\" /system/bin/app_process / com.termux.x11.CmdEntryPoint :0 &"

    fun startViaRunCommand(context: Context): Result<Unit> {
        return try {
            val script = """
                for p in $(pgrep -f '[a]pp_process / com.termux.x11.CmdEntryPoint' 2>/dev/null); do [ "${'$'}p" != "${'$'}${'$'}" ] && kill "${'$'}p" 2>/dev/null || true; done
                pkill -f '[t]ermux-x11 com.termux.x11' 2>/dev/null || true
                APK=$(pm path io.skipday.tgui | head -n 1 | cut -d: -f2)
                if [ -z "${'$'}APK" ]; then exit 1; fi
                nohup env DISPLAY=:0 CLASSPATH="${'$'}APK" /system/bin/app_process / com.termux.x11.CmdEntryPoint :0 </dev/null >/data/data/com.termux/files/usr/tmp/tgui-x11.log 2>&1 &
            """.trimIndent()

            val intent = Intent("com.termux.RUN_COMMAND").apply {
                setClassName("com.termux", "com.termux.app.RunCommandService")
                putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/bash")
                putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-lc", script))
                putExtra("com.termux.RUN_COMMAND_WORKDIR", "/data/data/com.termux/files/home")
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
            }
            context.startService(intent)
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}
