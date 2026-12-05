package fi.vladi.mynest.core
import org.junit.Assert.*
import org.junit.Test
class DashboardTest {
    @Test fun normalization() {
        val actual = DashboardLayout(listOf("calendar","calendar","unknown"),setOf("settings","assets","unknown")).normalized()
        assertEquals("calendar",actual.order.first())
        assertEquals(dashboardSections.toSet(),actual.order.toSet())
        assertEquals(dashboardSections.size,actual.order.size)
        assertEquals(setOf("assets"),actual.hidden)
    }
    @Test fun moveAndHide() {
        val actual = DashboardLayout().moved("transport",-1).visible("assets",false)
        assertEquals("transport",actual.order.first())
        assertTrue("assets" in actual.hidden)
        assertFalse("settings" in actual.visible("settings",false).hidden)
        assertEquals(actual,actual.moved("transport",-1))
        assertEquals(actual,actual.moved("unknown",1))
    }
}
