package io.skipday.tgui

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Three-state modifier matching Termux's ExtraKeysView:
 * - [OFF]: inactive
 * - [ARMED]: one-shot (clears after the next non-modifier key or repeat burst finishes)
 * - [LOCKED]: sticky (stays active across keypresses until tapped or long-pressed again)
 */
enum class ExtraModifierState {
    OFF,
    ARMED,
    LOCKED;

    val isActive: Boolean get() = this != OFF
    val isLocked: Boolean get() = this == LOCKED

    fun toggledOnTap(): ExtraModifierState = when (this) {
        OFF -> ARMED
        ARMED, LOCKED -> OFF
    }

    fun toggledOnLongPress(): ExtraModifierState = when (this) {
        LOCKED -> OFF
        OFF, ARMED -> LOCKED
    }

    fun afterKeyConsumed(): ExtraModifierState = when (this) {
        ARMED -> OFF
        OFF, LOCKED -> this
    }
}

enum class TguiExtraKey(
    val label: String,
    val isModifier: Boolean = false,
    val isRepeatable: Boolean = false,
    val terminalText: String? = null,
    val terminalByte: Byte? = null,
    val androidKeyCode: Int = 0,
    val ctrlKey: Boolean = false,
    val isSymbol: Boolean = false,
) {
    ESC("ESC", terminalByte = 0x1b, androidKeyCode = KeyEvent.KEYCODE_ESCAPE),
    TAB("↹", terminalByte = 0x09, androidKeyCode = KeyEvent.KEYCODE_TAB, isSymbol = true),
    CTRL("CTRL", isModifier = true),
    ALT("ALT", isModifier = true),
    CTRL_C("^C", terminalByte = 0x03, androidKeyCode = KeyEvent.KEYCODE_C, ctrlKey = true),
    LEFT("←", isRepeatable = true, terminalText = "\u001b[D", androidKeyCode = KeyEvent.KEYCODE_DPAD_LEFT, isSymbol = true),
    DOWN("↓", isRepeatable = true, terminalText = "\u001b[B", androidKeyCode = KeyEvent.KEYCODE_DPAD_DOWN, isSymbol = true),
    UP("↑", isRepeatable = true, terminalText = "\u001b[A", androidKeyCode = KeyEvent.KEYCODE_DPAD_UP, isSymbol = true),
    RIGHT("→", isRepeatable = true, terminalText = "\u001b[C", androidKeyCode = KeyEvent.KEYCODE_DPAD_RIGHT, isSymbol = true),
    SLASH("/", terminalText = "/", isSymbol = true),
    PIPE("|", terminalText = "|", isSymbol = true),
    DASH("—", terminalText = "-", isSymbol = true),
    TILDE("~", terminalText = "~", isSymbol = true),
    HOME("HOME", terminalText = "\u001b[H", androidKeyCode = KeyEvent.KEYCODE_MOVE_HOME),
    END("END", terminalText = "\u001b[F", androidKeyCode = KeyEvent.KEYCODE_MOVE_END),
    PGUP("PGUP", isRepeatable = true, terminalText = "\u001b[5~", androidKeyCode = KeyEvent.KEYCODE_PAGE_UP),
    PGDN("PGDN", isRepeatable = true, terminalText = "\u001b[6~", androidKeyCode = KeyEvent.KEYCODE_PAGE_DOWN),
}

private val TguiExtraKeyRows = listOf(
    listOf(
        TguiExtraKey.ESC,
        TguiExtraKey.SLASH,
        TguiExtraKey.DASH,
        TguiExtraKey.HOME,
        TguiExtraKey.UP,
        TguiExtraKey.END,
        TguiExtraKey.PGUP,
    ),
    listOf(
        TguiExtraKey.TAB,
        TguiExtraKey.CTRL,
        TguiExtraKey.ALT,
        TguiExtraKey.LEFT,
        TguiExtraKey.DOWN,
        TguiExtraKey.RIGHT,
        TguiExtraKey.PGDN,
    ),
)

private const val EXTRA_KEY_LONG_PRESS_DELAY_MS = 400L
private const val EXTRA_KEY_REPEAT_INITIAL_MS = 80L
private const val EXTRA_KEY_REPEAT_FAST_MS = 45L
private const val EXTRA_KEY_REPEAT_ACCEL_AFTER = 10

@Composable
fun TguiExtraKeysBar(
    ctrlState: ExtraModifierState,
    altState: ExtraModifierState,
    onCtrlStateChange: (ExtraModifierState) -> Unit,
    onAltStateChange: (ExtraModifierState) -> Unit,
    onKey: (TguiExtraKey) -> Unit,
    onKeyBurstFinished: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val p = LocalTguiPalette.current
    Column(modifier = modifier.fillMaxWidth().background(p.surface)) {
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.border))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TguiExtraKeyRows.forEach { rowKeys ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    rowKeys.forEach { key ->
                        val modState = when (key) {
                            TguiExtraKey.CTRL -> ctrlState
                            TguiExtraKey.ALT -> altState
                            else -> ExtraModifierState.OFF
                        }
                        ExtraKeyCap(
                            key = key,
                            modState = modState,
                            onModStateChange = when (key) {
                                TguiExtraKey.CTRL -> onCtrlStateChange
                                TguiExtraKey.ALT -> onAltStateChange
                                else -> null
                            },
                            onKey = onKey,
                            onKeyBurstFinished = onKeyBurstFinished,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.border))
    }
}

@Composable
private fun ExtraKeyCap(
    key: TguiExtraKey,
    modState: ExtraModifierState,
    onModStateChange: ((ExtraModifierState) -> Unit)?,
    onKey: (TguiExtraKey) -> Unit,
    onKeyBurstFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalTguiPalette.current
    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val currentModState by rememberUpdatedState(modState)
    val currentOnModStateChange by rememberUpdatedState(onModStateChange)
    val currentOnKey by rememberUpdatedState(onKey)
    val currentOnBurstFinished by rememberUpdatedState(onKeyBurstFinished)

    var pressed by remember { mutableStateOf(false) }
    val active = modState.isActive
    val locked = modState.isLocked

    val bg = when {
        active -> p.accent
        pressed -> p.borderStrong
        else -> p.surfaceSubtle
    }
    val fg = when {
        active -> p.onAccent
        else -> p.ink
    }
    val borderColor = when {
        locked -> p.ink
        active || pressed -> p.accent
        else -> p.border
    }
    val borderWidth = if (locked) 1.5.dp else 1.dp
    val slopPx = with(density) { 12.dp.toPx() }

    Box(
        modifier = modifier
            .height(34.dp)
            .clip(TguiCornerTight)
            .background(bg)
            .border(borderWidth, borderColor, TguiCornerTight)
            .pointerInput(key) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    pressed = true
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)

                    var job: Job? = null
                    var longPressTriggered = false
                    var firedOnce = false
                    var stillInside = true

                    if (key.isModifier) {
                        job = scope.launch {
                            delay(EXTRA_KEY_LONG_PRESS_DELAY_MS)
                            longPressTriggered = true
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            currentOnModStateChange?.invoke(currentModState.toggledOnLongPress())
                        }
                    } else if (key.isRepeatable) {
                        // Fire immediately on press-down for zero-latency navigation, then repeat while held.
                        firedOnce = true
                        currentOnKey(key)
                        job = scope.launch {
                            delay(EXTRA_KEY_LONG_PRESS_DELAY_MS)
                            var ticks = 0
                            while (isActive) {
                                currentOnKey(key)
                                ticks++
                                val interval = if (ticks >= EXTRA_KEY_REPEAT_ACCEL_AFTER) {
                                    EXTRA_KEY_REPEAT_FAST_MS
                                } else {
                                    EXTRA_KEY_REPEAT_INITIAL_MS
                                }
                                delay(interval)
                            }
                        }
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break

                            val pos = change.position
                            val inBounds = pos.x >= -slopPx &&
                                pos.x <= size.width + slopPx &&
                                pos.y >= -slopPx &&
                                pos.y <= size.height + slopPx
                            stillInside = inBounds

                            if (!inBounds) {
                                job?.cancel()
                                job = null
                                pressed = false
                            }

                            if (!change.pressed || event.type == PointerEventType.Release) {
                                change.consume()
                                break
                            }
                            change.consume()
                        }
                    } finally {
                        job?.cancel()
                        pressed = false
                    }

                    if (key.isModifier) {
                        if (!longPressTriggered && stillInside) {
                            currentOnModStateChange?.invoke(currentModState.toggledOnTap())
                        }
                    } else if (key.isRepeatable) {
                        if (firedOnce) {
                            currentOnBurstFinished()
                        }
                    } else {
                        if (stillInside) {
                            currentOnKey(key)
                            currentOnBurstFinished()
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = key.label,
            fontFamily = JetBrainsMonoFont,
            fontSize = if (key.isSymbol) 13.sp else 10.5.sp,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1,
            softWrap = false,
        )
        if (locked) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(p.onAccent),
            )
        }
    }
}

fun dispatchExtraKeyToView(
    rootView: View,
    key: TguiExtraKey,
    ctrlArmed: Boolean = false,
    altArmed: Boolean = false,
) {
    val target = rootView.findFocus() ?: rootView
    val now = SystemClock.uptimeMillis()
    var meta = 0
    if (key.ctrlKey || ctrlArmed) {
        meta = meta or KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
    }
    if (altArmed) {
        meta = meta or KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
    }
    if (key.androidKeyCode != 0) {
        val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, key.androidKeyCode, 0, meta)
        val up = KeyEvent(now, now, KeyEvent.ACTION_UP, key.androidKeyCode, 0, meta)
        if (!target.dispatchKeyEvent(down)) rootView.dispatchKeyEvent(down)
        if (!target.dispatchKeyEvent(up)) rootView.dispatchKeyEvent(up)
        return
    }
    val txt = key.terminalText ?: return
    val kcm = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD)
    val events = kcm.getEvents(txt.toCharArray())
    if (events != null && events.isNotEmpty()) {
        for (ev in events) {
            val evWithMeta = if (meta != 0) {
                KeyEvent(
                    now,
                    now,
                    ev.action,
                    ev.keyCode,
                    ev.repeatCount,
                    ev.metaState or meta,
                )
            } else {
                ev
            }
            if (!target.dispatchKeyEvent(evWithMeta)) rootView.dispatchKeyEvent(evWithMeta)
        }
    }
}
