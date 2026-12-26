package dev.dimension.flare.feature.plugin.management

import dev.dimension.flare.di.koinGet
import dev.dimension.flare.feature.plugin.PluginSubsystemV1

public class PluginRuntimeLifecycleFacadeV1 {
    public fun setForeground(active: Boolean) {
        koinGet<PluginSubsystemV1>().extensions.setForeground(active)
    }

    @Throws(Exception::class)
    public suspend fun onMemoryPressure() {
        koinGet<PluginSubsystemV1>().onMemoryPressure()
    }
}
