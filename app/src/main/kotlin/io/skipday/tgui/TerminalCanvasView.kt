package io.skipday.tgui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Typeface
import android.text.InputType
import android.util.TypedValue
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.content.ClipData
import android.content.ClipboardManager
import android.view.ViewConfiguration
import android.widget.OverScroller
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.core.content.res.ResourcesCompat
import com.termux.terminal.KeyHandler
import com.termux.terminal.TerminalBuffer
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TextStyle
import com.termux.terminal.WcWidth
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class TerminalContextMenuAnchor(
    val hasSelection: Boolean,
    val selectedText: String,
    val leftPx: Float,
    val topPx: Float,
    val rightPx: Float,
    val bottomPx: Float,
    val viewWidthPx: Int,
    val viewHeightPx: Int,
)

class TerminalCanvasView(context: Context) : View(context) {

    private data class CellPos(val col: Int, val row: Int) : Comparable<CellPos> {
        override fun compareTo(other: CellPos): Int =
            if (row != other.row) row.compareTo(other.row) else col.compareTo(other.col)
    }

    private enum class DragMode {
        NONE,
        LONG_PRESS_SWEEP,
        HANDLE_START,
        HANDLE_END,
    }

    var session: TguiTerminalSession? = null
        set(value) {
            if (field !== value) {
                field = value
                stopFling()
                topRow = 0
                reportScrolledUpIfChanged()
                clearSelection()
                updateSizeIfReady()
                invalidate()
            }
        }

    var darkTheme: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var paneFocused: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var fontSizeSp: Float = 13f
        set(value) {
            val clamped = value.coerceIn(9f, 24f)
            if (field != clamped) {
                field = clamped
                updatePaintMetrics()
                updateSizeIfReady()
                invalidate()
                if (selectionActive || emptyMenuPoint != null) {
                    post { notifyContextMenu(hide = false) }
                }
            }
        }

    var ctrlArmed: Boolean = false
    var altArmed: Boolean = false
    var ctrlLocked: Boolean = false
    var altLocked: Boolean = false
    var onModifierConsumed: (() -> Unit)? = null
    var onFontSizeChanged: ((Float) -> Unit)? = null
    var onTapFocus: (() -> Unit)? = null
    var onContextMenuChanged: ((TerminalContextMenuAnchor?) -> Unit)? = null
    var onSelectionActiveChanged: ((Boolean) -> Unit)? = null
    var onScrolledUpRowsChanged: ((Int) -> Unit)? = null

    private var topRow: Int = 0
    private var lastReportedScrolledUp: Int = 0
    private var scrollRemainder: Float = 0f
    private val scroller = OverScroller(context)
    private var lastFlingY: Int = 0
    private var flingRunning: Boolean = false

    private fun reportScrolledUpIfChanged() {
        val rowsUp = (-topRow).coerceAtLeast(0)
        if (rowsUp != lastReportedScrolledUp) {
            lastReportedScrolledUp = rowsUp
            onScrolledUpRowsChanged?.invoke(rowsUp)
        }
    }

    private fun stopFling() {
        if (flingRunning || !scroller.isFinished) {
            scroller.forceFinished(true)
            flingRunning = false
            removeCallbacks(flingRunnable)
        }
    }

    private val flingRunnable = object : Runnable {
        override fun run() {
            val s = session ?: run {
                flingRunning = false
                return
            }
            if (!scroller.computeScrollOffset()) {
                flingRunning = false
                return
            }
            val curY = scroller.currY
            val dy = curY - lastFlingY
            lastFlingY = curY
            if (dy != 0) {
                val maxTranscript = synchronized(s.lock) { s.emulator.screen.activeTranscriptRows }
                val nextTop = (topRow + dy).coerceIn(-maxTranscript, 0)
                if (nextTop != topRow) {
                    topRow = nextTop
                    reportScrolledUpIfChanged()
                    invalidate()
                    if (selectionActive) notifyContextMenu(hide = false)
                } else {
                    scroller.forceFinished(true)
                    flingRunning = false
                    return
                }
            }
            if (!scroller.isFinished) {
                postOnAnimation(this)
            } else {
                flingRunning = false
            }
        }
    }

    fun scrollToBottom() {
        stopFling()
        if (topRow != 0) {
            topRow = 0
            reportScrolledUpIfChanged()
            invalidate()
            if (selectionActive) notifyContextMenu(hide = false)
        }
    }

    fun toggleSoftKeyboard() {
        requestFocus()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        @Suppress("DEPRECATION")
        imm.toggleSoftInput(InputMethodManager.SHOW_IMPLICIT, 0)
    }

    // Text selection & context menu state
    private var selectionActive: Boolean = false
    private var selStart: CellPos = CellPos(0, 0)
    private var selEnd: CellPos = CellPos(0, 0)
    private var emptyMenuPoint: PointF? = null

    private var dragMode: DragMode = DragMode.NONE
    private var handlePivot: CellPos = CellPos(0, 0)
    private var handleTouchOffsetX: Float = 0f
    private var handleTouchOffsetY: Float = 0f
    private var sweepAnchorStart: CellPos = CellPos(0, 0)
    private var sweepAnchorEnd: CellPos = CellPos(0, 0)
    private var sweepOriginX: Float = 0f
    private var sweepOriginY: Float = 0f
    private var sweepMoved: Boolean = false
    private var lastTouchX: Float = 0f
    private var lastTouchY: Float = 0f

    // Drawn handle centers for accurate hit-testing
    private var startHandleVisible: Boolean = false
    private var endHandleVisible: Boolean = false
    private val startHandleCenter = PointF()
    private val endHandleCenter = PointF()

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val density = resources.displayMetrics.density
    private fun dp(value: Float): Float = value * density

    private val regularTypeface: Typeface =
        ResourcesCompat.getFont(context, R.font.jetbrains_mono_nf_regular) ?: Typeface.MONOSPACE
    private val boldTypeface: Typeface =
        ResourcesCompat.getFont(context, R.font.jetbrains_mono_nf_bold) ?: Typeface.create(regularTypeface, Typeface.BOLD)
    private val italicTypeface: Typeface = Typeface.create(regularTypeface, Typeface.ITALIC)
    private val boldItalicTypeface: Typeface = Typeface.create(boldTypeface, Typeface.BOLD_ITALIC)

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = regularTypeface
        fontFeatureSettings = "liga, calt, dlig"
    }
    private val bgPaint = Paint()
    private val cursorPaint = Paint()
    private val cursorOutlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val decoPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val selectionFillPaint = Paint()
    private val handleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val handleStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val handlePath = Path()
    private val handleRect = RectF()
    private val startHandleRadii = FloatArray(8)
    private val endHandleRadii = FloatArray(8)

    private var cellWidth: Float = 18f
    private var cellHeight: Float = 36f
    private var fontAscent: Float = 28f

    // Crisp Dark palette (inspired by Tokyo Night / Braun dark)
    private val darkAnsi16 = intArrayOf(
        0xFF1A1D24.toInt(), 0xFFF87171.toInt(), 0xFF4ADE80.toInt(), 0xFFFACC15.toInt(),
        0xFF60A5FA.toInt(), 0xFFC084FC.toInt(), 0xFF22D3EE.toInt(), 0xFFE5E7EB.toInt(),
        0xFF4B5563.toInt(), 0xFFFCA5A5.toInt(), 0xFF86EFAC.toInt(), 0xFFFDE047.toInt(),
        0xFF93C5FD.toInt(), 0xFFD8B4FE.toInt(), 0xFF67E8F9.toInt(), 0xFFFFFFFF.toInt(),
    )

    // Crisp Light palette (high contrast on pure light surface)
    private val lightAnsi16 = intArrayOf(
        0xFF1F2328.toInt(), 0xFFCF222E.toInt(), 0xFF116329.toInt(), 0xFF9A6700.toInt(),
        0xFF0969DA.toInt(), 0xFF8250DF.toInt(), 0xFF1B7C83.toInt(), 0xFF57606A.toInt(),
        0xFF6E7781.toInt(), 0xFFA40E26.toInt(), 0xFF1A7F37.toInt(), 0xFFBF8700.toInt(),
        0xFF218BFF.toInt(), 0xFFA475F9.toInt(), 0xFF3192AA.toInt(), 0xFF24292F.toInt(),
    )

    // Auto-scroll while dragging a selection handle or sweeping near top/bottom edge
    private var autoScrollDirection: Int = 0
    private val autoScrollRunnable = object : Runnable {
        override fun run() {
            if (dragMode == DragMode.NONE || autoScrollDirection == 0) return
            val s = session ?: return
            val maxTranscript = synchronized(s.lock) { s.emulator.screen.activeTranscriptRows }
            val nextTop = (topRow + autoScrollDirection).coerceIn(-maxTranscript, 0)
            if (nextTop != topRow) {
                topRow = nextTop
                reportScrolledUpIfChanged()
                applyDragPosition(lastTouchX, lastTouchY)
                invalidate()
                postDelayed(this, 45L)
            } else {
                autoScrollDirection = 0
            }
        }
    }

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            if (selectionActive || emptyMenuPoint != null) {
                clearSelection()
                return true
            }
            onTapFocus?.invoke()
            requestFocus()
            val s = session
            if (s != null) {
                synchronized(s.lock) {
                    val emu = s.emulator
                    if (emu.isMouseTrackingActive) {
                        val col = floor((e.x - paddingLeft) / cellWidth).toInt().coerceIn(0, emu.mColumns - 1) + 1
                        val row = floor((e.y - paddingTop) / cellHeight).toInt().coerceIn(0, emu.mRows - 1) + 1
                        emu.sendMouseEvent(TerminalEmulator.MOUSE_LEFT_BUTTON, col, row, true)
                        emu.sendMouseEvent(TerminalEmulator.MOUSE_LEFT_BUTTON, col, row, false)
                    }
                }
            }
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(this@TerminalCanvasView, InputMethodManager.SHOW_IMPLICIT)
            return true
        }

        override fun onLongPress(e: MotionEvent) {
            onTapFocus?.invoke()
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            val s = session ?: return
            val bounds = synchronized(s.lock) {
                val emu = s.emulator
                val cell = pixelToCell(e.x, e.y, emu)
                findWordBoundsAt(emu, cell.col, cell.row)
            }
            if (bounds != null) {
                selectionActive = true
                emptyMenuPoint = null
                selStart = bounds.first
                selEnd = bounds.second
                sweepAnchorStart = bounds.first
                sweepAnchorEnd = bounds.second
                sweepOriginX = e.x
                sweepOriginY = e.y
                sweepMoved = false
                dragMode = DragMode.LONG_PRESS_SWEEP
                parent?.requestDisallowInterceptTouchEvent(true)
                onSelectionActiveChanged?.invoke(true)
                invalidate()
                notifyContextMenu(hide = false)
            } else {
                selectionActive = false
                dragMode = DragMode.NONE
                emptyMenuPoint = PointF(e.x, e.y)
                onSelectionActiveChanged?.invoke(true)
                invalidate()
                notifyContextMenu(hide = false)
            }
        }

        override fun onScroll(
            e1: MotionEvent?,
            e2: MotionEvent,
            distanceX: Float,
            distanceY: Float,
        ): Boolean {
            val s = session ?: return false
            stopFling()
            if (emptyMenuPoint != null) {
                emptyMenuPoint = null
                onSelectionActiveChanged?.invoke(false)
                notifyContextMenu(hide = true)
            }
            scrollRemainder += distanceY
            val rowDelta = (scrollRemainder / cellHeight).toInt()
            if (rowDelta != 0) {
                scrollRemainder -= rowDelta * cellHeight
                var handledByApp = false
                synchronized(s.lock) {
                    val emu = s.emulator
                    if (emu.isMouseTrackingActive) {
                        val col = floor((e2.x - paddingLeft) / cellWidth).toInt().coerceIn(0, emu.mColumns - 1) + 1
                        val row = floor((e2.y - paddingTop) / cellHeight).toInt().coerceIn(0, emu.mRows - 1) + 1
                        val btn = if (rowDelta > 0) TerminalEmulator.MOUSE_WHEELDOWN_BUTTON else TerminalEmulator.MOUSE_WHEELUP_BUTTON
                        repeat(abs(rowDelta).coerceAtMost(8)) {
                            emu.sendMouseEvent(btn, col, row, true)
                        }
                        handledByApp = true
                    } else if (emu.isAlternateBufferActive) {
                        val keyCode = if (rowDelta > 0) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_UP
                        val code = KeyHandler.getCode(keyCode, 0, emu.isCursorKeysApplicationMode, emu.isKeypadApplicationMode)
                        if (code != null) {
                            repeat(abs(rowDelta).coerceAtMost(8)) {
                                s.sendText(code)
                            }
                        }
                        handledByApp = true
                    } else {
                        val maxTranscript = emu.screen.activeTranscriptRows
                        topRow = (topRow + rowDelta).coerceIn(-maxTranscript, 0)
                    }
                }
                if (!handledByApp) {
                    reportScrolledUpIfChanged()
                    invalidate()
                    if (selectionActive) {
                        notifyContextMenu(hide = false)
                    }
                }
            }
            return true
        }

        override fun onFling(
            e1: MotionEvent?,
            e2: MotionEvent,
            velocityX: Float,
            velocityY: Float,
        ): Boolean {
            val s = session ?: return false
            if (selectionActive) return false
            val maxTranscript = synchronized(s.lock) {
                val emu = s.emulator
                if (emu.isMouseTrackingActive || emu.isAlternateBufferActive) return false
                emu.screen.activeTranscriptRows
            }
            if (maxTranscript <= 0) return false
            val rowsPerSec = (-velocityY / max(12f, cellHeight)).roundToInt()
            if (abs(rowsPerSec) < 3) return false
            stopFling()
            lastFlingY = topRow
            scroller.fling(
                0,
                topRow,
                0,
                rowsPerSec,
                0,
                0,
                -maxTranscript,
                0,
            )
            flingRunning = true
            postOnAnimation(flingRunnable)
            return true
        }
    })

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val next = (fontSizeSp * detector.scaleFactor).coerceIn(9f, 24f)
            if (abs(next - fontSizeSp) >= 0.25f) {
                if (emptyMenuPoint != null) {
                    emptyMenuPoint = null
                    if (!selectionActive) onSelectionActiveChanged?.invoke(false)
                    notifyContextMenu(hide = true)
                }
                fontSizeSp = next
                onFontSizeChanged?.invoke(next)
            }
            return true
        }
    })

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        updatePaintMetrics()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        stopAutoScroll()
        stopFling()
    }

    fun clearSelection() {
        val hadAny = selectionActive || emptyMenuPoint != null || dragMode != DragMode.NONE
        stopAutoScroll()
        selectionActive = false
        emptyMenuPoint = null
        dragMode = DragMode.NONE
        startHandleVisible = false
        endHandleVisible = false
        parent?.requestDisallowInterceptTouchEvent(false)
        if (hadAny) {
            onSelectionActiveChanged?.invoke(false)
            onContextMenuChanged?.invoke(null)
            invalidate()
        }
    }

    fun getSelectedText(): String {
        if (!selectionActive) return ""
        val s = session ?: return ""
        return synchronized(s.lock) {
            val emu = s.emulator
            val screen = emu.screen
            val minRow = -screen.activeTranscriptRows
            val maxRow = emu.mRows - 1
            val y1 = selStart.row.coerceIn(minRow, maxRow)
            val y2 = selEnd.row.coerceIn(minRow, maxRow)
            val x1 = selStart.col.coerceIn(0, emu.mColumns - 1)
            val x2 = selEnd.col.coerceIn(0, emu.mColumns - 1)
            screen.getSelectedText(x1, y1, x2, y2, true, false) ?: ""
        }
    }

    private fun notifyContextMenu(hide: Boolean) {
        if (hide) {
            onContextMenuChanged?.invoke(null)
            return
        }
        val pt = emptyMenuPoint
        if (!selectionActive && pt != null) {
            onContextMenuChanged?.invoke(
                TerminalContextMenuAnchor(
                    hasSelection = false,
                    selectedText = "",
                    leftPx = pt.x,
                    topPx = pt.y,
                    rightPx = pt.x,
                    bottomPx = pt.y,
                    viewWidthPx = width,
                    viewHeightPx = height,
                ),
            )
            return
        }
        if (!selectionActive) {
            onContextMenuChanged?.invoke(null)
            return
        }
        val s = session ?: run {
            onContextMenuChanged?.invoke(null)
            return
        }
        val anchor = synchronized(s.lock) {
            val emu = s.emulator
            val rows = emu.mRows
            val cols = emu.mColumns
            val visMinRow = topRow
            val visMaxRow = topRow + rows - 1
            if (selEnd.row < visMinRow || selStart.row > visMaxRow) {
                null
            } else {
                val clampedStartRow = max(selStart.row, visMinRow)
                val clampedEndRow = min(selEnd.row, visMaxRow)
                val padL = paddingLeft.toFloat()
                val padT = paddingTop.toFloat()
                val topPx = padT + (clampedStartRow - topRow) * cellHeight
                val bottomPx = padT + (clampedEndRow - topRow + 1) * cellHeight
                val leftPx: Float
                val rightPx: Float
                if (selStart.row == selEnd.row) {
                    leftPx = padL + selStart.col * cellWidth
                    rightPx = padL + (selEnd.col + 1) * cellWidth
                } else {
                    leftPx = padL
                    rightPx = (width - paddingRight).toFloat().coerceAtLeast(padL + cellWidth)
                }
                val minRow = -emu.screen.activeTranscriptRows
                val maxRow = rows - 1
                val text = emu.screen.getSelectedText(
                    selStart.col.coerceIn(0, cols - 1),
                    selStart.row.coerceIn(minRow, maxRow),
                    selEnd.col.coerceIn(0, cols - 1),
                    selEnd.row.coerceIn(minRow, maxRow),
                    true,
                    false,
                ) ?: ""
                TerminalContextMenuAnchor(
                    hasSelection = true,
                    selectedText = text,
                    leftPx = leftPx,
                    topPx = topPx,
                    rightPx = rightPx,
                    bottomPx = bottomPx,
                    viewWidthPx = width,
                    viewHeightPx = height,
                )
            }
        }
        onContextMenuChanged?.invoke(anchor)
    }

    private fun updatePaintMetrics() {
        val px = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, fontSizeSp, resources.displayMetrics)
        textPaint.typeface = regularTypeface
        textPaint.textSize = px
        textPaint.fontFeatureSettings = "liga, calt, dlig"
        val fm = textPaint.fontMetrics
        cellWidth = max(6f, textPaint.measureText("M"))
        cellHeight = max(14f, kotlin.math.ceil((fm.descent - fm.ascent + fm.leading).toDouble()).toFloat() * 1.08f)
        fontAscent = -fm.ascent + (cellHeight - (fm.descent - fm.ascent)) * 0.5f
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateSizeIfReady()
    }

    fun updateSizeIfReady() {
        val s = session ?: return
        val availW = width - paddingLeft - paddingRight
        val availH = height - paddingTop - paddingBottom
        if (availW <= 0 || availH <= 0) return
        val cols = max(20, floor(availW / cellWidth).toInt())
        val rows = max(6, floor(availH / cellHeight).toInt())
        s.resize(cols, rows, cellWidth.roundToInt(), cellHeight.roundToInt())
        if (selectionActive) {
            synchronized(s.lock) {
                val emu = s.emulator
                val minRow = -emu.screen.activeTranscriptRows
                val maxRow = emu.mRows - 1
                val maxCol = emu.mColumns - 1
                selStart = CellPos(selStart.col.coerceIn(0, maxCol), selStart.row.coerceIn(minRow, maxRow))
                selEnd = CellPos(selEnd.col.coerceIn(0, maxCol), selEnd.row.coerceIn(minRow, maxRow))
                if (selEnd < selStart) {
                    val tmp = selStart
                    selStart = selEnd
                    selEnd = tmp
                }
            }
            post { notifyContextMenu(hide = false) }
        }
    }

    private fun pixelToCell(x: Float, y: Float, emu: TerminalEmulator): CellPos {
        val cols = emu.mColumns
        val rows = emu.mRows
        val maxTranscript = emu.screen.activeTranscriptRows
        val col = floor((x - paddingLeft) / cellWidth).toInt().coerceIn(0, cols - 1)
        val visRow = floor((y - paddingTop) / cellHeight).toInt().coerceIn(0, rows - 1)
        val extRow = (visRow + topRow).coerceIn(-maxTranscript, rows - 1)
        return CellPos(col, extRow)
    }

    private fun isBlankCp(cp: Int): Boolean = cp == ' '.code || cp == 0 || cp == '\t'.code

    private fun readRowCodePoints(screen: TerminalBuffer, extRow: Int, cols: Int, screenRows: Int): IntArray {
        val result = IntArray(cols) { ' '.code }
        if (extRow < -screen.activeTranscriptRows || extRow >= screenRows) return result
        val lineObj = screen.allocateFullLineIfNecessary(screen.externalToInternalRow(extRow))
        val chars = lineObj.mText
        val spaceUsed = lineObj.spaceUsed
        var col = 0
        var idx = 0
        while (col < cols && idx < spaceUsed) {
            val ch = chars[idx]
            val cp = if (Character.isHighSurrogate(ch) && idx + 1 < spaceUsed) {
                idx += 2
                Character.toCodePoint(ch, chars[idx - 1])
            } else {
                idx += 1
                ch.code
            }
            val w = WcWidth.width(cp)
            if (w <= 0) continue
            result[col] = cp
            if (w == 2 && col + 1 < cols) {
                result[col + 1] = cp
            }
            col += w
        }
        return result
    }

    private fun findWordBoundsAt(emu: TerminalEmulator, col: Int, row: Int): Pair<CellPos, CellPos>? {
        val screen = emu.screen
        val cols = emu.mColumns
        val rows = emu.mRows
        val minRow = -screen.activeTranscriptRows

        val rowCps = readRowCodePoints(screen, row, cols, rows)
        if (col !in 0 until cols || isBlankCp(rowCps[col])) return null

        var startRow = row
        var startCol = col
        var curCps = rowCps
        while (startCol > 0 && !isBlankCp(curCps[startCol - 1])) {
            startCol--
        }
        // Follow wrapped line backwards if token touches column 0
        while (startCol == 0 && startRow > minRow && screen.getLineWrap(startRow - 1)) {
            val prevCps = readRowCodePoints(screen, startRow - 1, cols, rows)
            if (isBlankCp(prevCps[cols - 1])) break
            startRow--
            curCps = prevCps
            startCol = cols - 1
            while (startCol > 0 && !isBlankCp(curCps[startCol - 1])) {
                startCol--
            }
        }

        var endRow = row
        var endCol = col
        curCps = rowCps
        while (endCol < cols - 1 && !isBlankCp(curCps[endCol + 1])) {
            endCol++
        }
        // Follow wrapped line forwards if token touches last column
        while (endCol == cols - 1 && endRow < rows - 1 && screen.getLineWrap(endRow)) {
            val nextCps = readRowCodePoints(screen, endRow + 1, cols, rows)
            if (isBlankCp(nextCps[0])) break
            endRow++
            curCps = nextCps
            endCol = 0
            while (endCol < cols - 1 && !isBlankCp(curCps[endCol + 1])) {
                endCol++
            }
        }

        // Trim outer wrapper punctuation (quotes, brackets, trailing commas/colons) when user pressed inside
        val clicked = CellPos(col, row)
        var start = CellPos(startCol, startRow)
        var end = CellPos(endCol, endRow)

        val startRowCps = if (start.row == row) rowCps else readRowCodePoints(screen, start.row, cols, rows)
        while (start < clicked && start.col < cols - 1 && startRowCps[start.col] in LEADING_TRIM_CPS) {
            start = CellPos(start.col + 1, start.row)
        }

        val endRowCps = if (end.row == row) rowCps else readRowCodePoints(screen, end.row, cols, rows)
        while (end > clicked && end.col > 0 && endRowCps[end.col] in TRAILING_TRIM_CPS) {
            end = CellPos(end.col - 1, end.row)
        }

        return start to end
    }

    private fun hitTestHandle(x: Float, y: Float): DragMode {
        if (!selectionActive) return DragMode.NONE
        val hitRadius = dp(28f)
        val startDist = if (startHandleVisible) hypot(x - startHandleCenter.x, y - startHandleCenter.y) else Float.MAX_VALUE
        val endDist = if (endHandleVisible) hypot(x - endHandleCenter.x, y - endHandleCenter.y) else Float.MAX_VALUE
        val minDist = min(startDist, endDist)
        if (minDist > hitRadius) return DragMode.NONE
        return if (startDist <= endDist) DragMode.HANDLE_START else DragMode.HANDLE_END
    }

    private fun applyDragPosition(x: Float, y: Float) {
        val s = session ?: return
        val cell = synchronized(s.lock) {
            val emu = s.emulator
            when (dragMode) {
                DragMode.HANDLE_START, DragMode.HANDLE_END ->
                    pixelToCell(x + handleTouchOffsetX, y + handleTouchOffsetY, emu)
                DragMode.LONG_PRESS_SWEEP ->
                    pixelToCell(x, y, emu)
                DragMode.NONE -> return
            }
        }
        when (dragMode) {
            DragMode.HANDLE_START, DragMode.HANDLE_END -> {
                if (cell < handlePivot) {
                    selStart = cell
                    selEnd = handlePivot
                } else {
                    selStart = handlePivot
                    selEnd = cell
                }
            }
            DragMode.LONG_PRESS_SWEEP -> {
                if (cell < sweepAnchorStart) {
                    selStart = cell
                    selEnd = sweepAnchorEnd
                } else if (cell > sweepAnchorEnd) {
                    selStart = sweepAnchorStart
                    selEnd = cell
                } else {
                    selStart = sweepAnchorStart
                    selEnd = sweepAnchorEnd
                }
            }
            DragMode.NONE -> Unit
        }
    }

    private fun updateAutoScroll(y: Float) {
        val edgeZone = dp(36f)
        val dir = when {
            y < edgeZone -> -1
            y > height - edgeZone -> 1
            else -> 0
        }
        if (dir != autoScrollDirection) {
            removeCallbacks(autoScrollRunnable)
            autoScrollDirection = dir
            if (dir != 0) {
                postDelayed(autoScrollRunnable, 60L)
            }
        }
    }

    private fun stopAutoScroll() {
        autoScrollDirection = 0
        removeCallbacks(autoScrollRunnable)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        lastTouchX = event.x
        lastTouchY = event.y

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                stopAutoScroll()
                stopFling()
                scrollRemainder = 0f
                if (selectionActive) {
                    val hit = hitTestHandle(event.x, event.y)
                    if (hit != DragMode.NONE) {
                        dragMode = hit
                        val targetCell = if (hit == DragMode.HANDLE_START) selStart else selEnd
                        handlePivot = if (hit == DragMode.HANDLE_START) selEnd else selStart
                        val anchorX = paddingLeft + (targetCell.col + 0.5f) * cellWidth
                        val anchorY = paddingTop + (targetCell.row - topRow + 0.5f) * cellHeight
                        handleTouchOffsetX = anchorX - event.x
                        handleTouchOffsetY = anchorY - event.y
                        parent?.requestDisallowInterceptTouchEvent(true)
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        notifyContextMenu(hide = true)
                        invalidate()
                        return true
                    }
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragMode == DragMode.HANDLE_START || dragMode == DragMode.HANDLE_END) {
                    applyDragPosition(event.x, event.y)
                    updateAutoScroll(event.y)
                    invalidate()
                    return true
                }
                if (dragMode == DragMode.LONG_PRESS_SWEEP) {
                    if (!sweepMoved && hypot(event.x - sweepOriginX, event.y - sweepOriginY) > touchSlop) {
                        sweepMoved = true
                        notifyContextMenu(hide = true)
                    }
                    if (sweepMoved) {
                        applyDragPosition(event.x, event.y)
                        updateAutoScroll(event.y)
                        invalidate()
                    }
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                stopAutoScroll()
                if (dragMode != DragMode.NONE) {
                    dragMode = DragMode.NONE
                    parent?.requestDisallowInterceptTouchEvent(false)
                    invalidate()
                    if (event.actionMasked == MotionEvent.ACTION_UP) {
                        notifyContextMenu(hide = false)
                    }
                    return true
                }
            }
        }

        scaleDetector.onTouchEvent(event)
        if (!scaleDetector.isInProgress) {
            gestureDetector.onTouchEvent(event)
        }
        return true
    }

    override fun onCheckIsTextEditor(): Boolean = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_ACTION_NONE
        return object : BaseInputConnection(this, false) {
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                if (!text.isNullOrEmpty()) {
                    sendTypedText(text.toString())
                }
                return true
            }

            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                clearSelection()
                val count = max(1, beforeLength)
                repeat(count) { session?.sendBytes(byteArrayOf(0x7f)) }
                scrollToBottom()
                return true
            }

            override fun sendKeyEvent(event: KeyEvent): Boolean {
                return dispatchKeyEvent(event)
            }
        }
    }

    private fun sendTypedText(text: String) {
        val s = session ?: return
        clearSelection()
        scrollToBottom()
        if (ctrlArmed || altArmed) {
            for (ch in text) {
                var code = ch.code
                if (ctrlArmed) {
                    code = when {
                        ch in 'a'..'z' -> ch.code - 'a'.code + 1
                        ch in 'A'..'Z' -> ch.code - 'A'.code + 1
                        ch == '[' -> 27
                        ch == '\\' -> 28
                        ch == ']' -> 29
                        ch == '^' -> 30
                        ch == '_' -> 31
                        ch == ' ' -> 0
                        else -> code
                    }
                }
                if (altArmed) {
                    s.sendBytes(byteArrayOf(0x1b, code.toByte()))
                } else {
                    s.sendBytes(byteArrayOf(code.toByte()))
                }
            }
            if (!ctrlLocked) ctrlArmed = false
            if (!altLocked) altArmed = false
            onModifierConsumed?.invoke()
        } else {
            s.sendText(text)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val s = session ?: return super.onKeyDown(keyCode, event)
        if (keyCode == KeyEvent.KEYCODE_BACK) return super.onKeyDown(keyCode, event)

        val ctrl = event.isCtrlPressed || ctrlArmed
        val alt = event.isAltPressed || altArmed
        val shift = event.isShiftPressed

        // Hardware keyboard Ctrl+Shift+V (bracketed paste) & Ctrl+Shift+C (copy selection)
        if (ctrl && shift && keyCode == KeyEvent.KEYCODE_V) {
            clearSelection()
            scrollToBottom()
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
            if (!clip.isNullOrEmpty()) s.paste(clip)
            if (ctrlArmed || altArmed) {
                if (!ctrlLocked) ctrlArmed = false
                if (!altLocked) altArmed = false
                onModifierConsumed?.invoke()
            }
            return true
        }
        if (ctrl && shift && keyCode == KeyEvent.KEYCODE_C) {
            val sel = getSelectedText()
            if (sel.isNotEmpty()) {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("gemux", sel))
                clearSelection()
                if (ctrlArmed || altArmed) {
                    if (!ctrlLocked) ctrlArmed = false
                    if (!altLocked) altArmed = false
                    onModifierConsumed?.invoke()
                }
                return true
            }
        }

        clearSelection()
        scrollToBottom()
        var mod = 0
        if (shift) mod = mod or KeyHandler.KEYMOD_SHIFT
        if (alt) mod = mod or KeyHandler.KEYMOD_ALT
        if (ctrl) mod = mod or KeyHandler.KEYMOD_CTRL

        val code = synchronized(s.lock) {
            KeyHandler.getCode(keyCode, mod, s.emulator.isCursorKeysApplicationMode, s.emulator.isKeypadApplicationMode)
        }
        if (code != null) {
            s.sendText(code)
            if (ctrlArmed || altArmed) {
                if (!ctrlLocked) ctrlArmed = false
                if (!altLocked) altArmed = false
                onModifierConsumed?.invoke()
            }
            return true
        }

        val unicode = event.getUnicodeChar(if (ctrl) 0 else event.metaState)
        if (unicode != 0) {
            sendTypedText(String(Character.toChars(unicode)))
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun extractCellGlyph(lineObj: com.termux.terminal.TerminalRow, targetCol: Int, cols: Int): Pair<String, Int> {
        val chars = lineObj.mText
        val spaceUsed = lineObj.spaceUsed
        var col = 0
        var idx = 0
        while (col < cols && idx < spaceUsed) {
            val startIdx = idx
            val ch = chars[idx]
            val cp = if (Character.isHighSurrogate(ch) && idx + 1 < spaceUsed) {
                idx += 2
                Character.toCodePoint(ch, chars[idx - 1])
            } else {
                idx += 1
                ch.code
            }
            while (idx < spaceUsed) {
                val nextCh = chars[idx]
                val nextCp = if (Character.isHighSurrogate(nextCh) && idx + 1 < spaceUsed) {
                    Character.toCodePoint(nextCh, chars[idx + 1])
                } else {
                    nextCh.code
                }
                if (WcWidth.width(nextCp) <= 0) {
                    idx += if (Character.isHighSurrogate(nextCh) && idx + 1 < spaceUsed) 2 else 1
                } else {
                    break
                }
            }
            val w = max(1, WcWidth.width(cp))
            if (targetCol in col until (col + w)) {
                return String(chars, startIdx, idx - startIdx) to w
            }
            col += w
        }
        return "" to 1
    }

    private fun resolveColor(colorIdx: Int, defaultFg: Int, defaultBg: Int, ansi16: IntArray, palette: IntArray): Int {
        if ((colorIdx and 0xFF000000.toInt()) == 0xFF000000.toInt()) return colorIdx
        return when (colorIdx) {
            TextStyle.COLOR_INDEX_FOREGROUND -> defaultFg
            TextStyle.COLOR_INDEX_BACKGROUND -> defaultBg
            TextStyle.COLOR_INDEX_CURSOR -> defaultFg
            in 0..15 -> ansi16[colorIdx]
            in 16..255 -> palette[colorIdx]
            else -> defaultFg
        }
    }

    private fun drawSelectionHandle(
        canvas: Canvas,
        isStart: Boolean,
        tipX: Float,
        yTop: Float,
        yBottom: Float,
        accentColor: Int,
        bgColor: Int,
    ) {
        val stemW = dp(2f)
        val knobSize = dp(18f)
        val radius = knobSize * 0.5f
        val sharpCorner = dp(2f)

        // Vertical pin stem spanning the selected cell height
        handleFillPaint.color = accentColor
        canvas.drawRect(tipX - stemW * 0.5f, yTop, tipX + stemW * 0.5f, yBottom, handleFillPaint)

        // Asymmetric Braun teardrop knob clamped inside view bounds so edge columns stay grabbable
        val rawKnobLeft = if (isStart) {
            tipX + stemW * 0.5f - knobSize
        } else {
            tipX - stemW * 0.5f
        }
        val margin = dp(2f)
        val maxLeft = (width - knobSize - margin).coerceAtLeast(margin)
        val knobLeft = rawKnobLeft.coerceIn(margin, maxLeft)
        val maxTop = (height - knobSize - margin).coerceAtLeast(margin)
        val knobTop = yBottom.coerceAtMost(maxTop)

        handleRect.set(knobLeft, knobTop, knobLeft + knobSize, knobTop + knobSize)
        val radii = if (isStart) {
            startHandleRadii[0] = radius
            startHandleRadii[1] = radius
            startHandleRadii[2] = sharpCorner
            startHandleRadii[3] = sharpCorner
            startHandleRadii[4] = radius
            startHandleRadii[5] = radius
            startHandleRadii[6] = radius
            startHandleRadii[7] = radius
            startHandleRadii
        } else {
            endHandleRadii[0] = sharpCorner
            endHandleRadii[1] = sharpCorner
            endHandleRadii[2] = radius
            endHandleRadii[3] = radius
            endHandleRadii[4] = radius
            endHandleRadii[5] = radius
            endHandleRadii[6] = radius
            endHandleRadii[7] = radius
            endHandleRadii
        }

        handlePath.reset()
        handlePath.addRoundRect(handleRect, radii, Path.Direction.CW)

        handleStrokePaint.color = bgColor
        handleStrokePaint.strokeWidth = dp(2f)
        canvas.drawPath(handlePath, handleStrokePaint)
        canvas.drawPath(handlePath, handleFillPaint)

        // Subtle center tactile dot
        val cx = knobLeft + radius
        val cy = knobTop + radius
        handleFillPaint.color = (bgColor and 0x00FFFFFF) or 0x99000000.toInt()
        canvas.drawCircle(cx, cy, dp(2f), handleFillPaint)

        if (isStart) {
            startHandleVisible = true
            startHandleCenter.set(cx, cy)
        } else {
            endHandleVisible = true
            endHandleCenter.set(cx, cy)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val baseBg = if (darkTheme) 0xFF0C0D10.toInt() else 0xFFF8F9FA.toInt()
        val baseFg = if (darkTheme) 0xFFE6EDF3.toInt() else 0xFF14171D.toInt()
        val cursorColor = if (darkTheme) 0xFF22C55E.toInt() else 0xFF16A34A.toInt()
        val accentColor = if (darkTheme) 0xFFFF6B2B.toInt() else 0xFFE85A1B.toInt()
        val selectionColor = if (darkTheme) 0x4DFF6B2B else 0x3DE85A1B
        val ansi16 = if (darkTheme) darkAnsi16 else lightAnsi16

        val reverseVideo = session?.let { s0 -> synchronized(s0.lock) { s0.emulator.isReverseVideo } } ?: false
        val defaultBg = if (reverseVideo) baseFg else baseBg
        val defaultFg = if (reverseVideo) baseBg else baseFg

        // Draw bounded rect instead of canvas.drawColor() which bleeds outside Compose AndroidView bounds
        bgPaint.color = defaultBg
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        startHandleVisible = false
        endHandleVisible = false

        val s = session ?: return
        val padL = paddingLeft.toFloat()
        val padT = paddingTop.toFloat()

        var scheduleSelectionClear = false
        var scheduleMenuRefresh = false

        synchronized(s.lock) {
            val emu = s.emulator
            val screen = emu.screen
            val rows = emu.mRows
            val cols = emu.mColumns
            val palette = emu.mColors.mCurrentColors
            val maxTranscript = screen.activeTranscriptRows

            // Keep scrollback viewport & selection pinned when live terminal output scrolls
            val scrolled = emu.scrollCounter
            if (scrolled != 0) {
                emu.clearScrollCounter()
                if (topRow < 0) {
                    topRow = (topRow - scrolled).coerceAtLeast(-maxTranscript)
                }
                if (selectionActive) {
                    selStart = selStart.copy(row = selStart.row - scrolled)
                    selEnd = selEnd.copy(row = selEnd.row - scrolled)
                    handlePivot = handlePivot.copy(row = handlePivot.row - scrolled)
                    sweepAnchorStart = sweepAnchorStart.copy(row = sweepAnchorStart.row - scrolled)
                    sweepAnchorEnd = sweepAnchorEnd.copy(row = sweepAnchorEnd.row - scrolled)
                    if (selEnd.row < -maxTranscript) {
                        scheduleSelectionClear = true
                    } else {
                        if (selStart.row < -maxTranscript) {
                            selStart = CellPos(0, -maxTranscript)
                        }
                        if (dragMode == DragMode.NONE) {
                            scheduleMenuRefresh = true
                        }
                    }
                }
            }

            if (topRow < -maxTranscript) topRow = -maxTranscript
            if (topRow > 0) topRow = 0

            val cursorRow = emu.cursorRow
            val cursorCol = emu.cursorCol
            val showCursor = emu.shouldCursorBeVisible()

            val runBuilder = StringBuilder(cols * 2)
            selectionFillPaint.color = selectionColor

            for (r in 0 until rows) {
                val extRow = r + topRow
                val lineObj = screen.allocateFullLineIfNecessary(screen.externalToInternalRow(extRow))
                val chars = lineObj.mText
                val spaceUsed = lineObj.spaceUsed
                val yTop = padT + r * cellHeight
                val yBaseline = yTop + fontAscent

                var col = 0
                var charIdx = 0

                while (col < cols) {
                    val style = lineObj.getStyle(col)
                    runBuilder.setLength(0)
                    val runStartCol = col

                    // Group contiguous cells with identical style so HarfBuzz shapes ligatures across the run
                    while (col < cols && lineObj.getStyle(col) == style) {
                        if (charIdx < spaceUsed) {
                            val ch = chars[charIdx]
                            val cp: Int
                            if (Character.isHighSurrogate(ch) && charIdx + 1 < spaceUsed) {
                                cp = Character.toCodePoint(ch, chars[charIdx + 1])
                                runBuilder.append(ch).append(chars[charIdx + 1])
                                charIdx += 2
                            } else {
                                cp = ch.code
                                runBuilder.append(ch)
                                charIdx += 1
                            }
                            // Consume combining characters belonging to the same cell
                            while (charIdx < spaceUsed) {
                                val nextCh = chars[charIdx]
                                val nextCp = if (Character.isHighSurrogate(nextCh) && charIdx + 1 < spaceUsed) {
                                    Character.toCodePoint(nextCh, chars[charIdx + 1])
                                } else {
                                    nextCh.code
                                }
                                if (WcWidth.width(nextCp) <= 0) {
                                    if (Character.isHighSurrogate(nextCh) && charIdx + 1 < spaceUsed) {
                                        runBuilder.append(nextCh).append(chars[charIdx + 1])
                                        charIdx += 2
                                    } else {
                                        runBuilder.append(nextCh)
                                        charIdx += 1
                                    }
                                } else {
                                    break
                                }
                            }
                            val w = max(1, WcWidth.width(cp))
                            col += w
                        } else {
                            col += 1
                        }
                    }

                    val runCols = col - runStartCol
                    val effect = TextStyle.decodeEffect(style)
                    var fg = resolveColor(TextStyle.decodeForeColor(style), defaultFg, defaultBg, ansi16, palette)
                    var bg = resolveColor(TextStyle.decodeBackColor(style), defaultFg, defaultBg, ansi16, palette)
                    val bold = (effect and TextStyle.CHARACTER_ATTRIBUTE_BOLD) != 0
                    val italic = (effect and TextStyle.CHARACTER_ATTRIBUTE_ITALIC) != 0
                    val underline = (effect and TextStyle.CHARACTER_ATTRIBUTE_UNDERLINE) != 0
                    val strike = (effect and TextStyle.CHARACTER_ATTRIBUTE_STRIKETHROUGH) != 0
                    val dim = (effect and TextStyle.CHARACTER_ATTRIBUTE_DIM) != 0
                    val inverse = (effect and TextStyle.CHARACTER_ATTRIBUTE_INVERSE) != 0
                    val invisible = (effect and TextStyle.CHARACTER_ATTRIBUTE_INVISIBLE) != 0

                    if (bold && (TextStyle.decodeForeColor(style) in 0..7)) {
                        fg = ansi16[TextStyle.decodeForeColor(style) + 8]
                    }
                    if (inverse) {
                        val tmp = fg
                        fg = bg
                        bg = tmp
                    }
                    if (dim) {
                        fg = (fg and 0x00FFFFFF) or 0x99000000.toInt()
                    }

                    val xStart = padL + runStartCol * cellWidth
                    val xEnd = padL + (runStartCol + runCols) * cellWidth

                    if (bg != defaultBg) {
                        bgPaint.color = bg
                        canvas.drawRect(xStart, yTop, xEnd, yTop + cellHeight, bgPaint)
                    }

                    if (!invisible && runBuilder.isNotEmpty()) {
                        val runText = runBuilder.toString()
                        if (runText.any { it != ' ' }) {
                            textPaint.color = fg
                            textPaint.typeface = when {
                                bold && italic -> boldItalicTypeface
                                bold -> boldTypeface
                                italic -> italicTypeface
                                else -> regularTypeface
                            }
                            textPaint.fontFeatureSettings = "liga, calt, dlig"
                            canvas.drawTextRun(
                                runText,
                                0,
                                runText.length,
                                0,
                                runText.length,
                                xStart,
                                yBaseline,
                                false,
                                textPaint,
                            )
                        }
                    }

                    if (underline) {
                        decoPaint.color = fg
                        decoPaint.strokeWidth = max(1f, cellHeight * 0.06f)
                        canvas.drawLine(xStart, yBaseline + 2f, xEnd, yBaseline + 2f, decoPaint)
                    }
                    if (strike) {
                        decoPaint.color = fg
                        decoPaint.strokeWidth = max(1f, cellHeight * 0.06f)
                        canvas.drawLine(xStart, yTop + cellHeight * 0.5f, xEnd, yTop + cellHeight * 0.5f, decoPaint)
                    }
                }

                // Draw selection highlight overlay for this row
                if (selectionActive && !scheduleSelectionClear && extRow in selStart.row..selEnd.row) {
                    val rowSelStart = if (extRow == selStart.row) selStart.col.coerceIn(0, cols - 1) else 0
                    val rowSelEnd = if (extRow == selEnd.row) selEnd.col.coerceIn(0, cols - 1) else cols - 1
                    if (rowSelStart <= rowSelEnd) {
                        val sx1 = padL + rowSelStart * cellWidth
                        val sx2 = padL + (rowSelEnd + 1) * cellWidth
                        canvas.drawRect(sx1, yTop, sx2, yTop + cellHeight, selectionFillPaint)
                    }
                }

                // Draw crisp hairline cursor if visible on this row
                if (showCursor && extRow == cursorRow && cursorCol in 0 until cols) {
                    val cx = padL + cursorCol * cellWidth
                    val alphaMask = if (paneFocused) 0xCC000000.toInt() else 0x55000000
                    cursorPaint.color = (cursorColor and 0x00FFFFFF) or alphaMask
                    canvas.drawRect(cx, yTop + 1f, cx + max(3f, cellWidth * 0.18f), yTop + cellHeight - 1f, cursorPaint)
                }
            }

            // Draw start & end selection handles on top of all rows
            if (selectionActive && !scheduleSelectionClear) {
                val visMinRow = topRow
                val visMaxRow = topRow + rows - 1
                if (selStart.row in visMinRow..visMaxRow) {
                    val r = selStart.row - topRow
                    val x = padL + selStart.col.coerceIn(0, cols - 1) * cellWidth
                    val yTop = padT + r * cellHeight
                    drawSelectionHandle(canvas, true, x, yTop, yTop + cellHeight, accentColor, defaultBg)
                }
                if (selEnd.row in visMinRow..visMaxRow) {
                    val r = selEnd.row - topRow
                    val x = padL + (selEnd.col.coerceIn(0, cols - 1) + 1) * cellWidth
                    val yTop = padT + r * cellHeight
                    drawSelectionHandle(canvas, false, x, yTop, yTop + cellHeight, accentColor, defaultBg)
                }
            }
        }

        if ((-topRow).coerceAtLeast(0) != lastReportedScrolledUp) {
            post { reportScrolledUpIfChanged() }
        }
        if (scheduleSelectionClear) {
            post { clearSelection() }
        } else if (scheduleMenuRefresh) {
            post { notifyContextMenu(hide = false) }
        }
    }

    companion object {
        private val LEADING_TRIM_CPS = setOf(
            '"'.code, '\''.code, '`'.code,
            '('.code, '['.code, '{'.code, '<'.code,
        )
        private val TRAILING_TRIM_CPS = setOf(
            '"'.code, '\''.code, '`'.code,
            ')'.code, ']'.code, '}'.code, '>'.code,
            ','.code, ';'.code, ':'.code,
        )
    }
}
