package io.skipday.tgui

import androidx.compose.foundation.layout.asPaddingValues

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView

import androidx.compose.foundation.horizontalScroll

import androidx.compose.foundation.verticalScroll

import androidx.compose.foundation.rememberScrollState

import androidx.compose.foundation.layout.statusBarsPadding

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt

val TguiCorner = RoundedCornerShape(3.dp)
val TguiCornerTight = RoundedCornerShape(2.dp)

@Composable
fun TguiSectionCard(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalTguiPalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(TguiCorner)
            .background(p.surface)
            .border(1.dp, p.border, TguiCorner),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(p.surfaceSubtle.copy(alpha = 0.55f))
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title.uppercase(),
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                letterSpacing = 1.1.sp,
                color = p.inkMuted,
            )
            trailing?.invoke()
        }
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.border))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

@Composable
fun TguiButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    accent: Boolean = true,
    danger: Boolean = false,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val p = LocalTguiPalette.current
    val bg = when {
        !enabled -> p.surfaceSubtle
        danger -> p.danger
        accent -> p.accent
        else -> p.surface
    }
    val fg = when {
        !enabled -> p.inkMuted
        danger -> p.onDanger
        accent -> p.onAccent
        else -> p.ink
    }
    val borderColor = when {
        !enabled -> p.border
        danger -> p.danger
        accent -> p.accent
        else -> p.borderStrong
    }

    Row(
        modifier = modifier
            .height(38.dp)
            .clip(TguiCorner)
            .background(bg)
            .border(1.dp, borderColor, TguiCorner)
            .clickable(enabled = enabled && !loading, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 2.dp,
                color = fg,
            )
            Spacer(Modifier.width(8.dp))
        } else if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(7.dp))
        }
        Text(
            text = text.uppercase(),
            fontFamily = JetBrainsMonoFont,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            letterSpacing = 0.7.sp,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun TguiIconKey(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    tint: Color? = null,
    size: Dp = 30.dp,
) {
    val p = LocalTguiPalette.current
    val bg by animateColorAsState(
        targetValue = if (active) p.accent else p.surfaceSubtle,
        label = "key_bg",
    )
    val fg = tint ?: if (active) p.onAccent else p.ink
    val border = if (active) p.accent else p.border

    Box(
        modifier = modifier
            .size(size)
            .clip(TguiCorner)
            .background(bg)
            .border(1.dp, border, TguiCorner)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = fg, modifier = Modifier.size(15.dp))
    }
}

@Composable
fun <T> TguiSegmentedControl(
    items: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalTguiPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(TguiCorner)
            .background(p.surfaceSubtle)
            .border(1.dp, p.border, TguiCorner)
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items.forEach { item ->
            val isSelected = item == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(30.dp)
                    .clip(TguiCornerTight)
                    .background(if (isSelected) p.ink else Color.Transparent)
                    .clickable { onSelect(item) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = labelOf(item).uppercase(),
                    fontFamily = JetBrainsMonoFont,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    fontSize = 10.5.sp,
                    letterSpacing = 0.6.sp,
                    color = if (isSelected) p.bg else p.inkMuted,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun TguiToggleSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalTguiPalette.current
    val trackBg by animateColorAsState(
        targetValue = if (checked) p.accent else p.surfaceSubtle,
        label = "sw_bg",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 18.dp else 2.dp,
        label = "sw_thumb",
    )

    Box(
        modifier = modifier
            .width(38.dp)
            .height(22.dp)
            .clip(TguiCorner)
            .background(trackBg)
            .border(1.dp, if (checked) p.accent else p.borderStrong, TguiCorner)
            .clickable { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(width = 16.dp, height = 16.dp)
                .clip(TguiCornerTight)
                .background(if (checked) p.onAccent else p.ink),
        )
    }
}

/**
 * Industrial hardware-fader slider with calibrated tick marks, signal-orange fill bar,
 * and sharp rectangular thumb. Dragging or tapping updates immediately.
 */
@Composable
fun TguiPrecisionSlider(
    value: Int,
    minValue: Int,
    maxValue: Int,
    step: Int = 5,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalTguiPalette.current
    var widthPx by remember { mutableFloatStateOf(1f) }
    val fraction = ((value - minValue).toFloat() / (maxValue - minValue).coerceAtLeast(1)).coerceIn(0f, 1f)

    fun mapXToValue(x: Float): Int {
        val f = (x / widthPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
        val raw = minValue + f * (maxValue - minValue)
        val snapped = ((raw / step).roundToInt() * step).coerceIn(minValue, maxValue)
        return snapped
    }

    Box(
        modifier = modifier
            .height(28.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(minValue, maxValue, step) {
                detectTapGestures { offset ->
                    onValueChange(mapXToValue(offset.x))
                }
            }
            .pointerInput(minValue, maxValue, step) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    onValueChange(mapXToValue(change.position.x))
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(24.dp)) {
            val w = size.width
            val h = size.height
            val trackH = 4.dp.toPx()
            val trackY = (h - trackH) / 2f

            // Calibrated ruler ticks behind track
            val tickCount = 16
            for (i in 0..tickCount) {
                val tx = (w * i) / tickCount
                val major = i % 4 == 0
                val tickH = if (major) 14.dp.toPx() else 8.dp.toPx()
                drawLine(
                    color = if (major) p.borderStrong else p.border,
                    start = Offset(tx, (h - tickH) / 2f),
                    end = Offset(tx, (h + tickH) / 2f),
                    strokeWidth = 1.dp.toPx(),
                )
            }

            // Recessed track
            drawRect(
                color = p.surfaceSubtle,
                topLeft = Offset(0f, trackY),
                size = Size(w, trackH),
            )
            // Active signal-orange fill
            val fillW = w * fraction
            drawRect(
                color = p.accent,
                topLeft = Offset(0f, trackY),
                size = Size(fillW, trackH),
            )
            // Precision rectangular hardware fader thumb
            val thumbW = 10.dp.toPx()
            val thumbH = 18.dp.toPx()
            val thumbX = (fillW - thumbW / 2f).coerceIn(0f, (w - thumbW).coerceAtLeast(0f))
            val thumbY = (h - thumbH) / 2f
            drawRect(
                color = p.ink,
                topLeft = Offset(thumbX, thumbY),
                size = Size(thumbW, thumbH),
            )
            // Center notch on fader thumb
            drawLine(
                color = p.accent,
                start = Offset(thumbX + thumbW / 2f, thumbY + 3.dp.toPx()),
                end = Offset(thumbX + thumbW / 2f, thumbY + thumbH - 3.dp.toPx()),
                strokeWidth = 1.5.dp.toPx(),
            )
        }
    }
}

@Composable
fun TguiBottomDock(
    activeTab: ShellTab,
    windowCount: Int,
    onSelect: (ShellTab) -> Unit,
    iconOf: (ShellTab) -> ImageVector,
    systemAlert: Boolean = false,
) {
    val p = LocalTguiPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(p.surface)
            .pointerInput(Unit) {},
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.border))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShellTab.entries.forEach { tab ->
                val selected = activeTab == tab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { onSelect(tab) },
                ) {
                    // Sharp Braun signal-orange top indicator bar on active tab
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth(0.55f)
                                .height(2.dp)
                                .background(p.accent),
                        )
                    }
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box {
                            Icon(
                                iconOf(tab),
                                contentDescription = tab.label,
                                tint = if (selected) p.ink else p.inkMuted,
                                modifier = Modifier.size(19.dp),
                            )
                            if (tab == ShellTab.WINDOWS && windowCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 7.dp, y = (-4).dp)
                                        .clip(TguiCornerTight)
                                        .background(p.accent)
                                        .padding(horizontal = 3.dp, vertical = 0.5.dp),
                                ) {
                                    Text(
                                        text = windowCount.toString(),
                                        fontFamily = JetBrainsMonoFont,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 8.sp,
                                        color = p.onAccent,
                                    )
                                }
                            }
                            if (tab == ShellTab.SYSTEM && systemAlert) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 5.dp, y = (-3).dp)
                                        .size(6.dp)
                                        .clip(TguiCornerTight)
                                        .background(p.accent),
                                )
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = tab.label.uppercase(),
                            fontFamily = JetBrainsMonoFont,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 9.sp,
                            letterSpacing = 0.5.sp,
                            color = if (selected) p.ink else p.inkMuted,
                        )
                    }
                }
            }
        }
    }
}


@Composable
fun TguiTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String = "",
    isPassword: Boolean = false,
    monospace: Boolean = true,
    singleLine: Boolean = true,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    imeAction: ImeAction = ImeAction.Done,
    onImeAction: (() -> Unit)? = null,
) {
    val p = LocalTguiPalette.current
    var focused by remember { mutableStateOf(false) }
    var revealPassword by remember { mutableStateOf(false) }
    val borderColor by animateColorAsState(
        targetValue = if (focused) p.accent else p.borderStrong,
        label = "tf_border",
    )

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label.uppercase(),
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                letterSpacing = 1.sp,
                color = if (focused) p.accent else p.inkMuted,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(TguiCorner)
                .background(p.surfaceSubtle)
                .border(1.dp, borderColor, TguiCorner)
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (leadingIcon != null) {
                Icon(
                    leadingIcon,
                    contentDescription = null,
                    tint = if (focused) p.accent else p.inkMuted,
                    modifier = Modifier.size(16.dp),
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(
                        text = placeholder,
                        fontFamily = if (monospace) JetBrainsMonoFont else OutfitFont,
                        fontSize = 13.sp,
                        color = p.inkMuted.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = enabled,
                    singleLine = singleLine,
                    textStyle = TextStyle(
                        fontFamily = if (monospace) JetBrainsMonoFont else OutfitFont,
                        fontSize = 13.sp,
                        color = p.ink,
                    ),
                    cursorBrush = SolidColor(p.accent),
                    visualTransformation = if (isPassword && !revealPassword) {
                        PasswordVisualTransformation()
                    } else {
                        VisualTransformation.None
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (isPassword) KeyboardType.Password else KeyboardType.Text,
                        imeAction = imeAction,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { onImeAction?.invoke() },
                        onGo = { onImeAction?.invoke() },
                        onSearch = { onImeAction?.invoke() },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focused = it.isFocused },
                )
            }
            if (isPassword) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(TguiCornerTight)
                        .background(p.surface)
                        .border(1.dp, p.border, TguiCornerTight)
                        .clickable { revealPassword = !revealPassword },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (revealPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        contentDescription = if (revealPassword) "Hide password" else "Show password",
                        tint = p.inkMuted,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun TguiCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    val p = LocalTguiPalette.current
    val boxBg by animateColorAsState(
        targetValue = if (checked) p.accent else p.surfaceSubtle,
        label = "cb_bg",
    )
    val boxBorder by animateColorAsState(
        targetValue = if (checked) p.accent else p.borderStrong,
        label = "cb_border",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(TguiCorner)
            .background(p.surfaceSubtle.copy(alpha = 0.45f))
            .border(1.dp, p.border, TguiCorner)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(TguiCornerTight)
                .background(boxBg)
                .border(1.5.dp, boxBorder, TguiCornerTight),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = p.onAccent,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = label,
                fontFamily = OutfitFont,
                fontWeight = FontWeight.Medium,
                fontSize = 12.5.sp,
                color = p.ink,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontFamily = OutfitFont,
                    fontSize = 11.sp,
                    color = p.inkMuted,
                )
            }
        }
    }
}

@Composable
fun TguiDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmText: String,
    onConfirm: () -> Unit,
    dismissText: String = "Cancel",
    danger: Boolean = false,
    confirmEnabled: Boolean = true,
    confirmLoading: Boolean = false,
    extraActionText: String? = null,
    onExtraAction: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalTguiPalette.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val density = LocalDensity.current
        val imeVisible = WindowInsets.ime.getBottom(density) > 0
        val rootView = LocalView.current.rootView
        var dlgCtrl by remember { mutableStateOf(false) }
        var dlgAlt by remember { mutableStateOf(false) }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(onClick = onDismiss),
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .imePadding()
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .clip(TguiCorner)
                    .background(p.surface)
                    .border(1.dp, p.borderStrong, TguiCorner)
                    .clickable(enabled = false) {},
            ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(p.surfaceSubtle)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(TguiCornerTight)
                        .background(if (danger) p.danger else p.accent),
                )
                Text(
                    text = title.uppercase(),
                    fontFamily = JetBrainsMonoFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 1.sp,
                    color = p.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.border))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.border))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(p.surfaceSubtle.copy(alpha = 0.4f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (extraActionText != null && onExtraAction != null) {
                    TguiButton(
                        text = extraActionText,
                        onClick = onExtraAction,
                        accent = false,
                        modifier = Modifier.weight(1f),
                    )
                }
                TguiButton(
                    text = dismissText,
                    onClick = onDismiss,
                    accent = false,
                )
                TguiButton(
                    text = confirmText,
                    onClick = onConfirm,
                    accent = !danger,
                    danger = danger,
                    enabled = confirmEnabled,
                    loading = confirmLoading,
                )
            }
            }
            if (imeVisible) {
                TguiExtraKeysBar(
                    ctrlArmed = dlgCtrl,
                    altArmed = dlgAlt,
                    onToggleCtrl = { dlgCtrl = !dlgCtrl },
                    onToggleAlt = { dlgAlt = !dlgAlt },
                    onKey = { key ->
                        dispatchExtraKeyToView(
                            rootView = rootView,
                            key = key,
                            ctrlArmed = dlgCtrl,
                            altArmed = dlgAlt,
                        )
                        if (!key.isModifier && (dlgCtrl || dlgAlt)) {
                            dlgCtrl = false
                            dlgAlt = false
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .imePadding(),
                )
            }
        }
    }
}

@Composable
fun TguiActionSheet(
    title: String,
    subtitle: String? = null,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalTguiPalette.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val safeBottom = if (navBottom > 12.dp) navBottom + 10.dp else 60.dp
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .statusBarsPadding()
                .padding(bottom = safeBottom)
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .clip(TguiCorner)
                    .background(p.surface)
                    .border(1.dp, p.borderStrong, TguiCorner)
                    .clickable(enabled = false) {},
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(p.surfaceSubtle)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(TguiCornerTight)
                            .background(p.accent),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title.uppercase(),
                            fontFamily = JetBrainsMonoFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            letterSpacing = 1.sp,
                            color = p.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                fontFamily = JetBrainsMonoFont,
                                fontSize = 10.sp,
                                color = p.inkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.border))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 6.dp),
                    content = content,
                )
            }
        }
    }
}

@Composable
fun TguiActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    danger: Boolean = false,
    accent: Boolean = false,
    trailing: String? = null,
) {
    val p = LocalTguiPalette.current
    val fg = when {
        danger -> p.danger
        accent -> p.accent
        else -> p.ink
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
            Text(
                text = label,
                fontFamily = OutfitFont,
                fontWeight = FontWeight.Medium,
                fontSize = 13.5.sp,
                color = fg,
                modifier = Modifier.weight(1f),
            )
            if (!trailing.isNullOrBlank()) {
                Text(
                    text = trailing.uppercase(),
                    fontFamily = JetBrainsMonoFont,
                    fontSize = 10.sp,
                    color = p.inkMuted,
                )
            }
        }
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.border.copy(alpha = 0.5f)))
    }
}


enum class TguiExtraKey(
    val label: String,
    val isModifier: Boolean = false,
    val terminalText: String? = null,
    val terminalByte: Byte? = null,
    val androidKeyCode: Int = 0,
    val ctrlKey: Boolean = false,
    val isSymbol: Boolean = false,
) {
    ESC("ESC", terminalByte = 0x1b, androidKeyCode = android.view.KeyEvent.KEYCODE_ESCAPE),
    TAB("↹", terminalByte = 0x09, androidKeyCode = android.view.KeyEvent.KEYCODE_TAB, isSymbol = true),
    CTRL("CTRL", isModifier = true),
    ALT("ALT", isModifier = true),
    CTRL_C("^C", terminalByte = 0x03, androidKeyCode = android.view.KeyEvent.KEYCODE_C, ctrlKey = true),
    LEFT("←", terminalText = "\u001b[D", androidKeyCode = android.view.KeyEvent.KEYCODE_DPAD_LEFT, isSymbol = true),
    DOWN("↓", terminalText = "\u001b[B", androidKeyCode = android.view.KeyEvent.KEYCODE_DPAD_DOWN, isSymbol = true),
    UP("↑", terminalText = "\u001b[A", androidKeyCode = android.view.KeyEvent.KEYCODE_DPAD_UP, isSymbol = true),
    RIGHT("→", terminalText = "\u001b[C", androidKeyCode = android.view.KeyEvent.KEYCODE_DPAD_RIGHT, isSymbol = true),
    SLASH("/", terminalText = "/", isSymbol = true),
    PIPE("|", terminalText = "|", isSymbol = true),
    DASH("—", terminalText = "-", isSymbol = true),
    TILDE("~", terminalText = "~", isSymbol = true),
    HOME("HOME", terminalText = "\u001b[H", androidKeyCode = android.view.KeyEvent.KEYCODE_MOVE_HOME),
    END("END", terminalText = "\u001b[F", androidKeyCode = android.view.KeyEvent.KEYCODE_MOVE_END),
    PGUP("PGUP", terminalText = "\u001b[5~", androidKeyCode = android.view.KeyEvent.KEYCODE_PAGE_UP),
    PGDN("PGDN", terminalText = "\u001b[6~", androidKeyCode = android.view.KeyEvent.KEYCODE_PAGE_DOWN),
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

@Composable
fun TguiExtraKeysBar(
    ctrlArmed: Boolean,
    altArmed: Boolean,
    onToggleCtrl: () -> Unit,
    onToggleAlt: () -> Unit,
    onKey: (TguiExtraKey) -> Unit,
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
                        val active = when (key) {
                            TguiExtraKey.CTRL -> ctrlArmed
                            TguiExtraKey.ALT -> altArmed
                            else -> false
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(TguiCornerTight)
                                .background(if (active) p.accent else p.surfaceSubtle)
                                .border(1.dp, if (active) p.accent else p.border, TguiCornerTight)
                                .clickable {
                                    when (key) {
                                        TguiExtraKey.CTRL -> onToggleCtrl()
                                        TguiExtraKey.ALT -> onToggleAlt()
                                        else -> onKey(key)
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = key.label,
                                fontFamily = JetBrainsMonoFont,
                                fontSize = if (key.isSymbol) 13.sp else 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (active) p.onAccent else p.ink,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(p.border))
    }
}


fun dispatchExtraKeyToView(
    rootView: android.view.View,
    key: TguiExtraKey,
    ctrlArmed: Boolean = false,
    altArmed: Boolean = false,
) {
    val target = rootView.findFocus() ?: rootView
    val now = android.os.SystemClock.uptimeMillis()
    var meta = 0
    if (key.ctrlKey || ctrlArmed) {
        meta = meta or android.view.KeyEvent.META_CTRL_ON or android.view.KeyEvent.META_CTRL_LEFT_ON
    }
    if (altArmed) {
        meta = meta or android.view.KeyEvent.META_ALT_ON or android.view.KeyEvent.META_ALT_LEFT_ON
    }
    if (key.androidKeyCode != 0) {
        val down = android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_DOWN, key.androidKeyCode, 0, meta)
        val up = android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_UP, key.androidKeyCode, 0, meta)
        if (!target.dispatchKeyEvent(down)) rootView.dispatchKeyEvent(down)
        if (!target.dispatchKeyEvent(up)) rootView.dispatchKeyEvent(up)
        return
    }
    val txt = key.terminalText ?: return
    val kcm = android.view.KeyCharacterMap.load(android.view.KeyCharacterMap.VIRTUAL_KEYBOARD)
    val events = kcm.getEvents(txt.toCharArray())
    if (events != null && events.isNotEmpty()) {
        for (ev in events) {
            val evWithMeta = if (meta != 0) {
                android.view.KeyEvent(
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
