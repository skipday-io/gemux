package io.skipday.tgui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.lifecycleScope
import com.termux.x11.LoriePreferences
import com.termux.x11.MainActivity

class TguiActivity : MainActivity() {

    private lateinit var shellState: TguiState
    private var lastViewportRect: Rect? = null
    private var lastViewportEmbedded: Boolean = false
    private var pendingViewportRunnable: Runnable? = null
    private var screenOffReceiverRegistered: Boolean = false
    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF && ::shellState.isInitialized) {
                shellState.wipePeek()
                shellState.executeAutoLockQueue(fromBackground = true)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Never let termux-x11's legacy extra-keys toolbar clip the bottom of the X11 viewport
        setSuppressExtraKeysToolbar(true)

        val rpc = TermuxRpcClient { service }
        shellState = TguiState(
            context = applicationContext,
            rpc = rpc,
            scope = lifecycleScope,
        )

        val composeOverlay = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                TguiShellOverlay(
                    state = shellState,
                    onToggleKeyboard = { toggleKeyboardVisibility() },
                    onOpenX11Preferences = {
                        startActivity(Intent(this@TguiActivity, LoriePreferences::class.java))
                    },
                    onX11ViewportChanged = { rect -> setX11Viewport(rect) },
                    onThemeDarkChanged = { dark -> setX11ContainerDark(dark) },
                    onX11ScaleChanged = { scalePercent -> applyDisplayScale(scalePercent) },
                    onX11TouchModeChanged = { mode -> applyTouchMode(mode) },
                    onPrivacyScreenChanged = { enabled -> applyPrivacyScreen(enabled) },
                    onExitApp = { finish() },
                )
            }
        }

        val root = findViewById<ViewGroup>(android.R.id.content)
        root.addView(
            composeOverlay,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )

        syncSystemBars()
        applyDisplayScale(shellState.x11ScalePercent)
        applyPrivacyScreen(shellState.privacyScreenEnabled)
        applyTouchMode(shellState.x11TouchMode)

        registerReceiver(screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
        screenOffReceiverRegistered = true

        val alive = service != null && service.asBinder().isBinderAlive
        shellState.onConnectionChanged(alive)
        if (!alive) {
            shellState.startTermuxSession()
        }
    }

    private fun applyPrivacyScreen(enabled: Boolean) {
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    private fun setX11ContainerDark(dark: Boolean) {
        val bg = if (dark) Color.parseColor("#0E0F11") else Color.parseColor("#F2F1EC")
        val frame = findViewById<FrameLayout>(com.termux.x11.R.id.frame) ?: return
        frame.setBackgroundColor(bg)
        (frame.parent as? View)?.setBackgroundColor(bg)
    }

    private fun setX11Viewport(rect: Rect?) {
        val frame = findViewById<FrameLayout>(com.termux.x11.R.id.frame) ?: return
        val parent = frame.parent as? View
        setSuppressExtraKeysToolbar(true)
        findViewById<View>(com.termux.x11.R.id.terminal_toolbar_view_pager)?.visibility = View.GONE
        frame.setPadding(0, 0, 0, 0)
        parent?.setPadding(0, 0, 0, 0)

        pendingViewportRunnable?.let { frame.removeCallbacks(it) }
        pendingViewportRunnable = null

        if (rect == null) {
            if (!lastViewportEmbedded) return
            lastViewportEmbedded = false
            lastViewportRect = null
            frame.layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            frame.requestLayout()
            frame.post {
                lorieView?.setContentInsets(0, 0, 0, 0)
                lorieView?.setObscuredBottom(0)
                lorieView?.triggerCallback()
            }
            return
        }

        if (rect.width() <= 0 || rect.height() <= 0) return

        // Convert Compose window coordinates into frame.parent's local coordinate space
        // so status-bar insets on parent never double-offset the top of X11.
        val parentLoc = IntArray(2)
        parent?.getLocationInWindow(parentLoc)
        val localLeft = (rect.left - parentLoc[0]).coerceAtLeast(0)
        val localTop = (rect.top - parentLoc[1]).coerceAtLeast(0)
        val localRect = Rect(localLeft, localTop, localLeft + rect.width(), localTop + rect.height())

        if (lastViewportEmbedded && lastViewportRect == localRect) return
        val wasAlreadyEmbedded = lastViewportEmbedded

        val applyLayout = Runnable {
            pendingViewportRunnable = null
            lastViewportEmbedded = true
            lastViewportRect = Rect(localRect)
            val lp = FrameLayout.LayoutParams(localRect.width(), localRect.height()).apply {
                leftMargin = localRect.left
                topMargin = localRect.top
            }
            frame.layoutParams = lp
            frame.requestLayout()
            frame.post {
                lorieView?.setContentInsets(0, 0, 0, 0)
                lorieView?.setObscuredBottom(0)
                lorieView?.triggerCallback()
            }
        }

        // Apply immediately on first embed; debounce subsequent resizes (e.g. IME keyboard or
        // scale drawer animations) so LorieView / X11 RandR doesn't blink on every frame.
        if (!wasAlreadyEmbedded) {
            applyLayout.run()
        } else {
            pendingViewportRunnable = applyLayout
            frame.postDelayed(applyLayout, 180L)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            syncSystemBars()
            setSuppressExtraKeysToolbar(true)
        }
    }

    private fun syncSystemBars() {
        if (!::shellState.isInitialized) return
        val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val dark = when (shellState.themeMode) {
            ThemeMode.SYSTEM -> systemDark
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        }
        applySystemBarAppearance(this, dark)
        setX11ContainerDark(dark)
    }

    override fun onServiceStateChanged(connected: Boolean) {
        if (::shellState.isInitialized) {
            shellState.onConnectionChanged(connected)
            if (connected) {
                runOnUiThread {
                    setSuppressExtraKeysToolbar(true)
                    applyDisplayScale(shellState.x11ScalePercent)
                }
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        @Suppress("DEPRECATION")
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1001 && ::shellState.isInitialized) {
            shellState.refreshSetupStatus()
            if (shellState.runCommandGranted && !shellState.connected) {
                shellState.startTermuxSession()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::shellState.isInitialized) {
            shellState.onAppResumed()
        }
    }

    override fun onStop() {
        super.onStop()
        if (::shellState.isInitialized && !isChangingConfigurations) {
            shellState.wipePeek()
            shellState.executeAutoLockQueue(fromBackground = true)
        }
    }

    override fun onDestroy() {
        if (screenOffReceiverRegistered) {
            runCatching { unregisterReceiver(screenOffReceiver) }
            screenOffReceiverRegistered = false
        }
        if (::shellState.isInitialized) {
            if (isFinishing) {
                shellState.wipePeek()
                shellState.executeAutoLockQueue(fromBackground = true)
            }
            shellState.releaseWakeLock()
            shellState.closeAllTerminals()
        }
        super.onDestroy()
    }
}
