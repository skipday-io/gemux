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
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val w = arr.getJSONObject(i)
                add(
                    XWindowInfo(
                        id = w.optString("id"),
                        desktop = w.optInt("desktop"),
                        pid = w.optInt("pid"),
                        title = w.optString("title", "Untitled"),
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
