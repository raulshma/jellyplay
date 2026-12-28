package com.raulshma.jellyplay.feature.book

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.View
import android.view.WindowManager
import com.raulshma.jellyplay.core.datastore.reader.OrientationLock
import kotlin.test.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReaderWindowOpsAndroidTest {

    @Test
    fun `applyPreferences maps orientation lock and keep-screen-on then exit restores original orientation`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER
        val ops = AndroidReaderWindowOps(activity, View(activity))

        ops.applyPreferences(OrientationLock.PORTRAIT, keepScreenOn = false)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT, activity.requestedOrientation)
        assertEquals(0, activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        ops.applyPreferences(OrientationLock.LANDSCAPE, keepScreenOn = true)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, activity.requestedOrientation)
        assertEquals(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON, activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        ops.applyPreferences(OrientationLock.FREE, keepScreenOn = false)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, activity.requestedOrientation)
        assertEquals(0, activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        ops.exit()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_USER, activity.requestedOrientation)

        // A second session after exit must capture the restored original, not the old override.
        ops.applyPreferences(OrientationLock.PORTRAIT, keepScreenOn = true)
        ops.exit()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_USER, activity.requestedOrientation)
        assertEquals(0, activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    @Test
    fun fixedOrientationsAndBrightnessAreReversible() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val initial = activity.window.attributes.screenBrightness
        val ops = AndroidReaderWindowOps(activity, activity.window.decorView)
        ops.applyPreferences(OrientationLock.LOCKED_PORTRAIT, false)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, activity.requestedOrientation)
        ops.applyPreferences(OrientationLock.LOCKED_LANDSCAPE, false)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, activity.requestedOrientation)
        ops.applyPreferences(OrientationLock.REVERSE_PORTRAIT, false)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT, activity.requestedOrientation)
        ops.applyDisplay(false, 32)
        assertEquals(0.32f, activity.window.attributes.screenBrightness)
        ops.applyDisplay(true, 0)
        assertEquals(initial, activity.window.attributes.screenBrightness)
        ops.applyDisplay(true, 95)
        ops.exit()
        assertEquals(initial, activity.window.attributes.screenBrightness)
    }

    @Test
    fun `null activity window ops are safe no-ops`() {
        val ops = AndroidReaderWindowOps(null, View(Robolectric.buildActivity(Activity::class.java).get()))
        ops.applyPreferences(OrientationLock.LANDSCAPE, keepScreenOn = true)
        ops.enter()
        ops.exit()
    }
}
