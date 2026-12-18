package com.raulshma.jellyplay.core.notification.dispatcher

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.raulshma.jellyplay.core.model.deeplink.DeepLinkGrammar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MediaDeepLinkIntentTest {
    @Test
    fun notificationTargetsMainActivityWithoutExternalAlias() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val intent = mediaDeepLinkIntent(context, "item")

        assertEquals(context.packageName, intent.component?.packageName)
        assertEquals("com.raulshma.jellyplay.MainActivity", intent.component?.className)
        assertEquals(DeepLinkGrammar.mediaLink("item"), intent.dataString)
        assertTrue(intent.hasExtra(DeepLinkGrammar.EXTRA_INTERNAL_PROOF))
    }
}
