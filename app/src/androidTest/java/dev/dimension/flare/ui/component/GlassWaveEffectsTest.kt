package dev.dimension.flare.ui.component

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class GlassWaveEffectsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun renderVoiceGlowAndDistortionWaveShowcaseAndExportScreenshot() {
        composeRule.setContent {
            Column(modifier = Modifier.fillMaxSize()) {
                WaveShowcaseSection(
                    title = "Light Mode",
                    dark = false,
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("wave_showcase_light"),
                )
                WaveShowcaseSection(
                    title = "Dark Mode",
                    dark = true,
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("wave_showcase_dark"),
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("wave_showcase_light").assertIsDisplayed()
        composeRule.onNodeWithTag("wave_showcase_dark").assertIsDisplayed()

        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        if (bitmap != null) {
            val outFile = File(instrumentation.targetContext.cacheDir, "flare_android_wave_verify.png")
            FileOutputStream(outFile).use { stream ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
            bitmap.recycle()
        }
    }
}

@Composable
private fun WaveShowcaseSection(
    title: String,
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = if (dark) darkColorScheme() else lightColorScheme()
    val backdropColors =
        if (dark) {
            listOf(Color(0xFF0E1322), Color(0xFF1A1E34))
        } else {
            listOf(Color(0xFFE6F1FC), Color(0xFFF5ECFB))
        }
    MaterialTheme(colorScheme = scheme) {
        Column(
            modifier =
                modifier
                    .background(Brush.linearGradient(backdropColors))
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Flare Wave Effects - $title",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )

            GlassDistortionWaveOverlay(
                trigger = "demo",
                direction = GlassWaveDirection.Center,
                progressOverride = 0.45f,
                reduceMotionOverride = false,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(104.dp)
                        .clip(RoundedCornerShape(16.dp)),
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Distortion Wave (Center)", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("45%", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            GlassVoiceWaveGlow(
                active = true,
                level = 0.78f,
                phaseOverride = 0.85f,
                reduceMotionOverride = false,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(84.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)),
            ) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = "AI Agent Thinking... (Voice Wave Glow)",
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}
