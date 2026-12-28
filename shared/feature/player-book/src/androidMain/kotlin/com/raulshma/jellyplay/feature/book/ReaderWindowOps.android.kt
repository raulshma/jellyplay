package com.raulshma.jellyplay.feature.book

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.raulshma.jellyplay.core.datastore.reader.OrientationLock
import com.raulshma.jellyplay.core.ui.player.findActivity

@Composable
internal actual fun rememberReaderWindowOps(): ReaderWindowOps {
    val view = LocalView.current
    val activity = LocalContext.current.findActivity()
    return remember(activity, view) { AndroidReaderWindowOps(activity, view) }
}

internal class AndroidReaderWindowOps(
    private val activity: Activity?,
    private val view: View,
) : ReaderWindowOps {

    private var originalOrientation: Int? = null

    private var originalBrightness: Float? = null

    override fun applyDisplay(fullscreen: Boolean, brightness: Int) {
        val window = activity?.window ?: return
        val bars = WindowCompat.getInsetsController(window, view)
        if (fullscreen) bars.hide(WindowInsetsCompat.Type.systemBars()) else bars.show(WindowInsetsCompat.Type.systemBars())
        val params = window.attributes
        if (originalBrightness == null) originalBrightness = params.screenBrightness
        params.screenBrightness = if (brightness == 0) checkNotNull(originalBrightness) else brightness / 100f
        window.attributes = params
    }

    override fun enter() {
        val window = activity?.window ?: return
        // No setDecorFitsSystemWindows flip: the app is edge-to-edge
        // app-wide (MainActivity), and the reader must not own that bit —
        // restoring a different value on exit would break other screens.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.getInsetsController(window, view).apply {
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun applyPreferences(orientationLock: OrientationLock, keepScreenOn: Boolean) {
        val currentActivity = activity ?: return
        if (originalOrientation == null) {
            originalOrientation = currentActivity.requestedOrientation
        }
        currentActivity.requestedOrientation = when (orientationLock) {
            OrientationLock.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            OrientationLock.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            OrientationLock.LOCKED_PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            OrientationLock.LOCKED_LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            OrientationLock.REVERSE_PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
            OrientationLock.FREE -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        val window = currentActivity.window
        if (keepScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    override fun exit() {
        val window = activity?.window ?: return
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        originalBrightness?.let { saved ->
            window.attributes = window.attributes.apply { screenBrightness = saved }
            originalBrightness = null
        }
        originalOrientation?.let { saved ->
            activity.requestedOrientation = saved
            originalOrientation = null
        }
        WindowCompat.getInsetsController(window, view)
            .show(WindowInsetsCompat.Type.systemBars())
    }
}
