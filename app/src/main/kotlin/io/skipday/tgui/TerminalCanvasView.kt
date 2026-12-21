package io.skipday.tgui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.InputType
import android.util.TypedValue
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.core.content.res.ResourcesCompat
import com.termux.terminal.KeyHandler
import com.termux.terminal.TextStyle
import com.termux.terminal.WcWidth
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

class TerminalCanvasView(context: Context) : View(context) {

    var session: TguiTerminalSession? = null
        set(value) {
            field = value
            topRow = 0
            updateSizeIfReady()
            invalidate()
        }

    var darkTheme: Boolean = true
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
            }
        }

    var ctrlArmed: Boolean = false
    var altArmed: Boolean = false
    var onModifierConsumed: (() -> Unit)? = null
    var onFontSizeChanged: ((Float) -> Unit)? = null
    var onLongPress: (() -> Unit)? = null
    var onTapFocus: (() -> Unit)? = null

    private var topRow: Int = 0
    private var scrollRemainder: Float = 0f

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
    private val decoPaint = Paint(Paint.ANTI_ALIAS_FLAG)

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

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            onTapFocus?.invoke()
            requestFocus()
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(this@TerminalCanvasView, InputMethodManager.SHOW_IMPLICIT)
            return true
        }

        override fun onLongPress(e: MotionEvent) {
            onTapFocus?.invoke()
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            onLongPress?.invoke()
        }

        override fun onScroll(
            e1: MotionEvent?,
            e2: MotionEvent,
            distanceX: Float,
            distanceY: Float,
        ): Boolean {
            val s = session ?: return false
            scrollRemainder += distanceY
            val rowDelta = (scrollRemainder / cellHeight).toInt()
            if (rowDelta != 0) {
                scrollRemainder -= rowDelta * cellHeight
                val maxTranscript = synchronized(s.lock) { s.emulator.screen.activeTranscriptRows }
                topRow = (topRow + rowDelta).coerceIn(-maxTranscript, 0)
                invalidate()
            }
            return true
        }
    })

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val next = (fontSizeSp * detector.scaleFactor).coerceIn(9f, 24f)
            if (kotlin.math.abs(next - fontSizeSp) >= 0.25f) {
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
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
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
                val count = max(1, beforeLength)
                repeat(count) { session?.sendBytes(byteArrayOf(0x7f)) }
                topRow = 0
                return true
            }

            override fun sendKeyEvent(event: KeyEvent): Boolean {
                return dispatchKeyEvent(event)
            }
        }
    }

    private fun sendTypedText(text: String) {
        val s = session ?: return
        topRow = 0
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
            ctrlArmed = false
            altArmed = false
            onModifierConsumed?.invoke()
        } else {
            s.sendText(text)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val s = session ?: return super.onKeyDown(keyCode, event)
        if (keyCode == KeyEvent.KEYCODE_BACK) return super.onKeyDown(keyCode, event)

        topRow = 0
        val ctrl = event.isCtrlPressed || ctrlArmed
        val alt = event.isAltPressed || altArmed
        val shift = event.isShiftPressed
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
                ctrlArmed = false
                altArmed = false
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

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val defaultBg = if (darkTheme) 0xFF0C0D10.toInt() else 0xFFF8F9FA.toInt()
        val defaultFg = if (darkTheme) 0xFFE6EDF3.toInt() else 0xFF14171D.toInt()
        val cursorColor = if (darkTheme) 0xFF22C55E.toInt() else 0xFF16A34A.toInt()
        val ansi16 = if (darkTheme) darkAnsi16 else lightAnsi16

        // Draw bounded rect instead of canvas.drawColor() which bleeds outside Compose AndroidView bounds
        bgPaint.color = defaultBg
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        val s = session ?: return
        val padL = paddingLeft.toFloat()
        val padT = paddingTop.toFloat()

        synchronized(s.lock) {
            val emu = s.emulator
            val screen = emu.screen
            val rows = emu.mRows
            val cols = emu.mColumns
            val palette = emu.mColors.mCurrentColors
            val maxTranscript = screen.activeTranscriptRows
            if (topRow < -maxTranscript) topRow = -maxTranscript
            if (topRow > 0) topRow = 0

            val cursorRow = emu.cursorRow
            val cursorCol = emu.cursorCol
            val showCursor = emu.shouldCursorBeVisible()

            val runBuilder = StringBuilder(cols * 2)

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

                // Draw cursor if visible on this row
                if (showCursor && extRow == cursorRow && cursorCol in 0 until cols) {
                    val cx = padL + cursorCol * cellWidth
                    cursorPaint.color = (cursorColor and 0x00FFFFFF) or 0xCC000000.toInt()
                    canvas.drawRect(cx, yTop + 1f, cx + max(3f, cellWidth * 0.18f), yTop + cellHeight - 1f, cursorPaint)
                }
            }
        }
    }
}
