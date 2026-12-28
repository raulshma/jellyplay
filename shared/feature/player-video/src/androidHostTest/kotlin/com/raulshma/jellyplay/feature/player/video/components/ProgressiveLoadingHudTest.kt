package com.raulshma.jellyplay.feature.player.video.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.raulshma.jellyplay.core.model.PlayMethod
import com.raulshma.jellyplay.core.model.PlayerType
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.feature.player.video.LoadPhase
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProgressiveLoadingHudTest {

    @get:Rule val composeTestRule = createComposeRule()

    private fun setContent(visible: Boolean) {
        composeTestRule.setContent {
            CompositionLocalProvider(LocalTvMode provides false) {
                MaterialTheme {
                    ProgressiveLoadingHud(
                        loadPhase = LoadPhase.Loading.Preparing(),
                        title = "Test media",
                        visible = visible,
                        onCancel = {},
                    )
                }
            }
        }
    }

    @Test
    fun diagnosticsOffComposesNoHudShell() {
        setContent(visible = false)

        composeTestRule.onNodeWithText("Test media").assertDoesNotExist()
        composeTestRule.onNodeWithText("Preparing stream", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithText("Cancel").assertDoesNotExist()
    }

    @Test
    fun diagnosticsOnComposesTheWholeHud() {
        setContent(visible = true)

        composeTestRule.onNodeWithText("Test media").assertIsDisplayed()
        composeTestRule.onNodeWithText("Preparing stream", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Cancel").assertIsDisplayed()
    }

    @Test
    fun preparingEngineFontsShowsFirstUseCopy() {
        composeTestRule.setContent {
            CompositionLocalProvider(LocalTvMode provides false) {
                MaterialTheme {
                    ProgressiveLoadingHud(
                        loadPhase = LoadPhase.Loading.InitializingEngine(
                            startedAtMs = 0L,
                            playerType = PlayerType.LIBVLC,
                            playMethod = PlayMethod.DIRECT_PLAY,
                            streamUrl = "http://localhost/video",
                            isPreparingResources = true,
                        ),
                        title = "Test media",
                        visible = true,
                        onCancel = {},
                    )
                }
            }
        }

        composeTestRule.onNodeWithText("Preparing LibVLC fonts for first use", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Cancel").assertIsDisplayed()
    }
}
