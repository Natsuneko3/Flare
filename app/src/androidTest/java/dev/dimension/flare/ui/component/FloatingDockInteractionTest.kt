package dev.dimension.flare.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FloatingDockInteractionTest {
    init {
        requireDockTestTarget()
    }

    @get:Rule val compose = createComposeRule()

    @Test
    fun pressAndCancelPreserveSelectionBadgeAndDisabledSemantics() {
        var dark by mutableStateOf(false)
        var clicks = 0
        var longClicks = 0
        compose.setContent {
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                val source = rememberHazeState()
                val interactions = remember { MutableInteractionSource() }
                Box {
                    Box(Modifier.size(240.dp, 80.dp).hazeSource(source).background(Color.Blue))
                    GlassNavigationSurface(source, floating = true) {
                        FloatingBottomBarRow(spacing = 4.dp) {
                            FloatingDockItem(
                                selected = true,
                                onLongClick = { longClicks++ },
                                label = null,
                                onClick = { clicks++ },
                                icon = { Text("3", Modifier.dockIconPress(interactions)) },
                                interactionSource = interactions,
                                modifier = Modifier.testTag("home"),
                            )
                            FloatingDockItem(
                                selected = false,
                                label = null,
                                onClick = { clicks++ },
                                icon = { Text("B") },
                                enabled = false,
                                modifier = Modifier.testTag("disabled"),
                            )
                        }
                    }
                }
            }
        }
        val home = compose.onNodeWithTag("home")
        home.assertIsSelected().performTouchInput {
            down(center)
            moveBy(Offset(8f, 2f))
            advanceEventTime(150)
            cancel()
        }
        compose.runOnIdle {
            assertEquals(0, clicks)
            dark = true
        }
        compose.onNodeWithText("3", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("disabled").assertIsNotEnabled().performTouchInput { click() }
        home.performTouchInput { longClick() }
        compose.runOnIdle {
            assertEquals(1, longClicks)
            assertEquals(0, clicks)
        }
        home.assertIsSelected().performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, clicks) }
    }
}
