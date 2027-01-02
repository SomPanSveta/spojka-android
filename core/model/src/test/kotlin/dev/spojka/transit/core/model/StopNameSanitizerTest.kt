package dev.spojka.transit.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class StopNameSanitizerTest {

    @Test
    fun `cleanDisplayName collapses double commas and stray whitespace`() {
        assertEquals("Trenčín, Hasičská", StopNameSanitizer.cleanDisplayName("Trenčín,, Hasičská"))
        assertEquals("Bánovce nad Bebravou, AS", StopNameSanitizer.cleanDisplayName("Bánovce nad Bebravou,, AS"))
        assertEquals("Trenčín, aut. st.", StopNameSanitizer.cleanDisplayName("Trenčín, ,  aut. st."))
        assertEquals("Hasičská", StopNameSanitizer.cleanDisplayName("  Hasičská , "))
        assertEquals("Brno, Hlavní nádraží", StopNameSanitizer.cleanDisplayName("Brno,Hlavní nádraží"))
    }

    @Test
    fun `nearbyStopKey merges city-prefixed and plain MHD stop names`() {
        val k1 = StopNameSanitizer.nearbyStopKey("Trenčín, Hasičská")
        val k2 = StopNameSanitizer.nearbyStopKey("Trenčín,, Hasičská")
        val k3 = StopNameSanitizer.nearbyStopKey("Hasičská")
        assertEquals("hasicska", k1)
        assertEquals(k1, k2)
        assertEquals(k1, k3)
    }
}
