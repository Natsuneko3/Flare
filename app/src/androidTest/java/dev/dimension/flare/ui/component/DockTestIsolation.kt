package dev.dimension.flare.ui.component

import android.content.pm.ApplicationInfo
import androidx.test.platform.app.InstrumentationRegistry
import dev.dimension.flare.BuildConfig

internal fun requireDockTestTarget() {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val target = "dev.dimension.flare.videofix.docktest"
    check(BuildConfig.DEBUG && BuildConfig.APPLICATION_ID == target)
    check(instrumentation.targetContext.packageName == target)
    check(instrumentation.context.packageName == "$target.test")
    check(instrumentation.targetContext.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0)
}
