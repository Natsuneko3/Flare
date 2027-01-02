package dev.dimension.flare.ui.screen.home

import androidx.compose.material3.adaptive.navigationsuite.ExperimentalMaterial3AdaptiveNavigationSuiteApi
import dev.dimension.flare.ui.component.NavigationSuiteScope2
import dev.dimension.flare.ui.route.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

@OptIn(ExperimentalMaterial3AdaptiveNavigationSuiteApi::class)
class DrawerAddAccountTest {
    @Test
    fun addAccountIsAnEnabledActionThatOpensServiceSelectionOnlyOnClick() {
        val destinations = mutableListOf<Route>()
        val clicks = mutableListOf<Function0<*>>()
        val type = NavigationSuiteScope2::class.java
        val drawer =
            Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args ->
                assertEquals("item", method.name)
                assertFalse(args[0] as Boolean)
                assertTrue(args[4] as Boolean)
                clicks.add(args[1] as Function0<*>)
                null
            } as NavigationSuiteScope2

        drawer.addAccountItem { destinations.add(it) }
        assertTrue(destinations.isEmpty())
        clicks.single().invoke()
        assertEquals(listOf(Route.ServiceSelect.Selection), destinations)
    }
}
