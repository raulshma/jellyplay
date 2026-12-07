package com.raulshma.jellyplay.core.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.raulshma.jellyplay.core.designsystem.theme.JellyPlayTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Pins the shared snackbar pill's row: a long message must not squeeze the
 * action. Unweighted, the message claimed the whole row and "Undo" folded to
 * one letter per line — on a phone, removing a long-titled entry from a
 * playlist showed a one-character column where the action should be.
 *
 * The pin compares the action's width with its label's unwrapped width, not
 * line counts: the host-test environment's font metrics do not line-break
 * like a device's.
 */
@RunWith(AndroidJUnit4::class)
class JellyPlaySnackbarTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private class FakeSnackbar(
        override val visuals: SnackbarVisuals,
        private val onAction: () -> Unit,
    ) : SnackbarData {
        override fun dismiss() {}
        override fun performAction() = onAction()
    }

    private fun visuals(message: String, actionLabel: String?) = object : SnackbarVisuals {
        override val message = message
        override val actionLabel = actionLabel
        override val withDismissAction = false
        override val duration = SnackbarDuration.Short
    }

    @Test
    fun snackbar_longMessage_leavesTheActionItsLabelWidth() {
        var performed = 0
        // Far longer than a phone-width pill's content row — also under the
        // host-test environment's narrow font metrics.
        val message = "Removed \"A Rather Long Movie Title For The Playlist Row\" from playlist. ".repeat(8)
        composeTestRule.setContent {
            JellyPlayTheme(dynamicColor = false) {
                // A phone-width host.
                Box(Modifier.width(393.dp)) {
                    JellyPlaySnackbarContent(
                        snackbarData = FakeSnackbar(visuals(message, actionLabel = "Undo")) { performed++ },
                    )
                    // The action's label, laid out with no width pressure.
                    Text(
                        text = "Undo",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.testTag(LABEL_REFERENCE),
                    )
                }
            }
        }

        val reference = composeTestRule.onNodeWithTag(LABEL_REFERENCE).getBoundsInRoot()
        val action = composeTestRule.onNode(hasText("Undo") and hasClickAction())
        val actionBounds = action.getBoundsInRoot()
        val labelWidth = reference.right - reference.left
        val actionWidth = actionBounds.right - actionBounds.left
        assertTrue("the action is $actionWidth wide; its label needs $labelWidth", actionWidth >= labelWidth - 0.5.dp)

        action.performClick()
        assertEquals(1, performed)
    }

    private companion object {
        const val LABEL_REFERENCE = "snackbar_label_reference"
    }
}
