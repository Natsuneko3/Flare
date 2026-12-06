package dev.dimension.flare.ui.component

import android.animation.ValueAnimator
import android.app.UiModeManager
import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.glass.LocalGlassAccessibilitySettings

internal data class GlassPreferences(
    val reduceMotion: Boolean,
    val opaque: Boolean,
)

internal val LocalGlassPreferences = staticCompositionLocalOf { GlassPreferences(false, false) }

// Some Android vendors expose Reduce transparency and blur under this setting.
private const val REDUCE_TRANSPARENCY = "accessibility_reduce_transparency"
private const val DISABLE_WINDOW_BLURS = "disable_window_blurs"

private fun ContentResolver.prefersReducedTransparency(): Boolean =
    try {
        Settings.Global.getInt(this, REDUCE_TRANSPARENCY, 0) != 0 ||
            Settings.System.getInt(this, REDUCE_TRANSPARENCY, 0) != 0
    } catch (_: SecurityException) {
        false
    }

@Composable
public fun ProvideGlassAccessibility(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val resolver = context.contentResolver
    val uiMode = context.getSystemService(UiModeManager::class.java)

    fun readPreferences() =
        GlassPreferences(
            reduceMotion = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f,
            opaque =
                Settings.Global.getInt(resolver, DISABLE_WINDOW_BLURS, 0) != 0 ||
                    resolver.prefersReducedTransparency() ||
                    (Build.VERSION.SDK_INT >= 34 && (uiMode?.contrast ?: 0f) > 0f),
        )

    var preferences by remember(context) { mutableStateOf(readPreferences()) }
    DisposableEffect(context) {
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    preferences = readPreferences()
                }
            }
        listOf(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            Settings.Global.getUriFor(DISABLE_WINDOW_BLURS),
            Settings.Global.getUriFor(REDUCE_TRANSPARENCY),
            Settings.System.getUriFor(REDUCE_TRANSPARENCY),
        ).forEach { resolver.registerContentObserver(it, false, observer) }
        val stopListening =
            if (Build.VERSION.SDK_INT >= 34 && uiMode != null) {
                val listener = UiModeManager.ContrastChangeListener { preferences = readPreferences() }
                uiMode.addContrastChangeListener(context.mainExecutor, listener)
                val removeListener: () -> Unit = { uiMode.removeContrastChangeListener(listener) }
                removeListener
            } else {
                {}
            }
        preferences = readPreferences()
        onDispose {
            stopListening()
            resolver.unregisterContentObserver(observer)
        }
    }
    CompositionLocalProvider(LocalGlassPreferences provides preferences, content = content)
}

internal fun resolveGlassOpaqueFallback(
    systemOpaque: Boolean,
    reduceTransparency: Boolean,
    increaseContrast: Boolean,
): Boolean = systemOpaque || reduceTransparency || increaseContrast

@Composable
internal fun glassReducesMotion(): Boolean =
    LocalGlassPreferences.current.reduceMotion || (Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled())

@OptIn(ExperimentalHazeApi::class)
@Composable
internal fun glassNeedsOpaqueSurface(): Boolean {
    val accessibility = LocalGlassAccessibilitySettings.current
    return resolveGlassOpaqueFallback(
        systemOpaque = LocalGlassPreferences.current.opaque,
        reduceTransparency = accessibility.reduceTransparency,
        increaseContrast = accessibility.increaseContrast,
    )
}
