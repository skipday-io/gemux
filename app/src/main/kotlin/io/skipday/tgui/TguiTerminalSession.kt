package io.skipday.tgui

import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.Log
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalOutput
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class TguiTerminalSession(
    val id: String,
    val pid: Int,
    val shellName: String,
    val initialCwd: String,
    private val pfd: ParcelFileDescriptor,
    private val rpc: TermuxRpcClient,
    cols: Int,
    rows: Int,
    private val onDirty: () -> Unit,
    private val onTitleChanged: (String) -> Unit,
    private val onExited: () -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val writeExecutor = Executors.newSingleThreadExecutor()
    private val closed = AtomicBoolean(false)
    private val dirtyScheduled = AtomicBoolean(false)
    val lock = Any()

    @Volatile
    var title: String = shellName
        private set

    @Volatile
    var alive: Boolean = true
        private set

    private val outputStream = FileOutputStream(pfd.fileDescriptor)
    private val inputStream = FileInputStream(pfd.fileDescriptor)

    private val terminalOutput = object : TerminalOutput() {
        override fun write(data: ByteArray, offset: Int, count: Int) {
            if (closed.get() || count <= 0) return
            val copy = data.copyOfRange(offset, offset + count)
            writeExecutor.execute {
                try {
                    outputStream.write(copy)
                    outputStream.flush()
                } catch (_: Throwable) {
                }
            }
        }

        override fun titleChanged(oldTitle: String?, newTitle: String?) {
            val t = newTitle?.trim().takeIf { !it.isNullOrEmpty() } ?: shellName
            title = t
            mainHandler.post { onTitleChanged(t) }
        }

        override fun onCopyTextToClipboard(text: String?) {}
        override fun onPasteTextFromClipboard() {}
        override fun onBell() {}
        override fun onColorsChanged() {
            scheduleDirty()
        }
    }

    private val dummyClient = object : TerminalSessionClient {
        override fun onTextChanged(changedSession: TerminalSession) = scheduleDirty()
        override fun onTitleChanged(changedSession: TerminalSession) {}
        override fun onSessionFinished(finishedSession: TerminalSession) {}
        override fun onCopyTextToClipboard(session: TerminalSession, text: String?) {}
        override fun onPasteTextFromClipboard(session: TerminalSession?) {}
        override fun onBell(session: TerminalSession) {}
        override fun onColorsChanged(session: TerminalSession) = scheduleDirty()
        override fun onTerminalCursorStateChange(state: Boolean) = scheduleDirty()
        override fun setTerminalShellPid(session: TerminalSession, pid: Int) {}
        override fun getTerminalCursorStyle(): Int = TerminalEmulator.DEFAULT_TERMINAL_CURSOR_STYLE
        override fun logError(tag: String?, message: String?) { Log.e(tag ?: "TguiTerm", message ?: "") }
        override fun logWarn(tag: String?, message: String?) { Log.w(tag ?: "TguiTerm", message ?: "") }
        override fun logInfo(tag: String?, message: String?) {}
        override fun logDebug(tag: String?, message: String?) {}
        override fun logVerbose(tag: String?, message: String?) {}
        override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) {}
        override fun logStackTrace(tag: String?, e: Exception?) {}
        override fun hasLogLevelDebug(): Boolean = false
        override fun hasLogLevelVerbose(): Boolean = false
    }

    val emulator: TerminalEmulator = TerminalEmulator(
        terminalOutput,
        cols.coerceAtLeast(20),
        rows.coerceAtLeast(6),
        16,
        32,
        2000,
        dummyClient,
    )

    private val readerThread = Thread({
        val buf = ByteArray(8192)
        try {
            while (!closed.get()) {
                val n = inputStream.read(buf)
                if (n <= 0) break
                synchronized(lock) {
                    emulator.append(buf, n)
                }
                scheduleDirty()
            }
        } catch (_: Throwable) {
        } finally {
            alive = false
            synchronized(lock) {
                val msg = "\r\n\u001b[2m[Process exited]\u001b[0m\r\n".toByteArray(StandardCharsets.UTF_8)
                emulator.append(msg, msg.size)
            }
            scheduleDirty()
            mainHandler.post { onExited() }
        }
    }, "tgui-pty-$pid")

    init {
        readerThread.isDaemon = true
        readerThread.start()
    }

    private fun scheduleDirty() {
        if (dirtyScheduled.compareAndSet(false, true)) {
            mainHandler.post {
                dirtyScheduled.set(false)
                onDirty()
            }
        }
    }

    fun sendText(text: String) {
        if (text.isEmpty() || closed.get()) return
        terminalOutput.write(text)
    }

    fun sendBytes(bytes: ByteArray) {
        if (bytes.isEmpty() || closed.get()) return
        terminalOutput.write(bytes, 0, bytes.size)
    }

    fun resize(cols: Int, rows: Int, cellW: Int, cellH: Int) {
        val c = cols.coerceIn(20, 400)
        val r = rows.coerceIn(6, 200)
        synchronized(lock) {
            if (emulator.mColumns == c && emulator.mRows == r) return
            emulator.resize(c, r, cellW.coerceAtLeast(4), cellH.coerceAtLeast(8))
        }
        if (alive) {
            writeExecutor.execute {
                rpc.resizeTerminal(pid, c, r)
            }
        }
        scheduleDirty()
    }

    fun getVisibleText(): String {
        return synchronized(lock) {
            val cols = (emulator.mColumns - 1).coerceAtLeast(0)
            val rows = (emulator.mRows - 1).coerceAtLeast(0)
            emulator.screen.getSelectedText(0, 0, cols, rows)?.trimEnd() ?: ""
        }
    }

    fun resetTerminal() {
        synchronized(lock) {
            emulator.reset()
        }
        scheduleDirty()
    }

    fun close() {
        if (!closed.compareAndSet(false, true)) return
        alive = false
        try { rpc.closeTerminal(pid) } catch (_: Throwable) {}
        try { inputStream.close() } catch (_: Throwable) {}
        try { outputStream.close() } catch (_: Throwable) {}
        try { pfd.close() } catch (_: Throwable) {}
        writeExecutor.shutdownNow()
    }

    companion object {
        private val seq = AtomicInteger(1)
        fun nextId(): String = "term-${seq.getAndIncrement()}"
    }
}
