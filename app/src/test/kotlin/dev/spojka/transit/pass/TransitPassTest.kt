package dev.spojka.transit.pass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TransitPassTest {

    private class FakeKeyValueStore : TransitPassKeyValueStore {
        private val map = mutableMapOf<String, String>()
        override fun getString(key: String): String? = map[key]
        override fun putString(key: String, value: String) {
            map[key] = value
        }

        override fun remove(key: String) {
            map.remove(key)
        }
    }

    @Test
    fun `daysRemaining and statusFor handle active, expiring soon, today, and expired`() {
        val today = LocalDate.of(2026, 6, 10)

        assertEquals(10L, TransitPassLogic.daysRemaining(LocalDate.of(2026, 6, 20), today))
        assertEquals(PassExpiryStatus.ACTIVE, TransitPassLogic.statusFor(LocalDate.of(2026, 6, 20), today))

        assertEquals(3L, TransitPassLogic.daysRemaining(LocalDate.of(2026, 6, 13), today))
        assertEquals(PassExpiryStatus.EXPIRING_SOON, TransitPassLogic.statusFor(LocalDate.of(2026, 6, 13), today))

        assertEquals(1L, TransitPassLogic.daysRemaining(LocalDate.of(2026, 6, 11), today))
        assertEquals(PassExpiryStatus.EXPIRING_SOON, TransitPassLogic.statusFor(LocalDate.of(2026, 6, 11), today))

        assertEquals(0L, TransitPassLogic.daysRemaining(today, today))
        assertEquals(PassExpiryStatus.EXPIRES_TODAY, TransitPassLogic.statusFor(today, today))

        assertEquals(-2L, TransitPassLogic.daysRemaining(LocalDate.of(2026, 6, 8), today))
        assertEquals(PassExpiryStatus.EXPIRED, TransitPassLogic.statusFor(LocalDate.of(2026, 6, 8), today))
    }

    @Test
    fun `shouldNotify triggers only within 0 to 3 days and deduplicates per day`() {
        val today = LocalDate.of(2026, 6, 10)
        val pass4Days = TransitPass("1", "Štvrťročný", LocalDate.of(2026, 6, 14))
        val pass3Days = TransitPass("2", "Mesačník MHD Trenčín", LocalDate.of(2026, 6, 13))
        val passToday = TransitPass("3", "Šalinkarta", today)
        val passExpired = TransitPass("4", "Starý", LocalDate.of(2026, 6, 9))

        assertFalse(TransitPassLogic.shouldNotify(pass4Days, today, null))
        assertTrue(TransitPassLogic.shouldNotify(pass3Days, today, null))
        assertFalse(TransitPassLogic.shouldNotify(pass3Days, today, today))
        assertTrue(TransitPassLogic.shouldNotify(pass3Days, today, today.minusDays(1)))
        assertTrue(TransitPassLogic.shouldNotify(passToday, today, null))
        assertFalse(TransitPassLogic.shouldNotify(passExpired, today, null))
    }

    @Test
    fun `parseFlexibleDate accepts ISO, Slovak-Czech dotted, and slash formats`() {
        assertEquals(LocalDate.of(2026, 12, 31), TransitPassLogic.parseFlexibleDate("2026-12-31"))
        assertEquals(LocalDate.of(2026, 12, 31), TransitPassLogic.parseFlexibleDate("31.12.2026"))
        assertEquals(LocalDate.of(2026, 5, 4), TransitPassLogic.parseFlexibleDate("4. 5. 2026"))
        assertEquals(LocalDate.of(2026, 5, 4), TransitPassLogic.parseFlexibleDate("04/05/2026"))
        assertNull(TransitPassLogic.parseFlexibleDate("not-a-date"))
        assertNull(TransitPassLogic.parseFlexibleDate(""))
    }

    @Test
    fun `storage persists, sorts by expiry, updates, and resets notification on renewal`() {
        val storage = TransitPassStorage(FakeKeyValueStore())
        val today = LocalDate.of(2026, 6, 10)

        storage.upsert(TransitPass("b", "Ročný PID", LocalDate.of(2027, 1, 1)))
        storage.upsert(TransitPass("a", "Mesačník MHD Trenčín", LocalDate.of(2026, 6, 12)))

        val loaded = storage.getAll()
        assertEquals(listOf("a", "b"), loaded.map { it.id })
        assertEquals("Mesačník MHD Trenčín", loaded[0].name)

        // Pass "a" has 2 days left -> due for notification
        assertEquals(listOf("a"), storage.passesDueForNotification(today).map { it.id })
        storage.markNotified("a", today)
        assertTrue(storage.passesDueForNotification(today).isEmpty())

        // Renewing pass "a" clears lastNotifiedDate
        storage.upsert(TransitPass("a", "Mesačník MHD Trenčín", LocalDate.of(2026, 7, 12)))
        assertNull(storage.getLastNotifiedDate("a"))

        // Deleting removes pass cleanly
        val afterDelete = storage.delete("a")
        assertEquals(listOf("b"), afterDelete.map { it.id })
    }

    @Test
    fun `serialization round-trips special characters and diacritics`() {
        val passes = listOf(
            TransitPass("id-1", "Električenka\tZóna 100+101\\Brno", LocalDate.of(2026, 9, 15)),
            TransitPass("id-2", "Žiak / Študent – Trenčín", LocalDate.of(2026, 8, 1)),
        )
        val raw = TransitPassLogic.serializePasses(passes)
        val decoded = TransitPassLogic.deserializePasses(raw)
        assertEquals(2, decoded.size)
        assertEquals("id-2", decoded[0].id)
        assertEquals("Žiak / Študent – Trenčín", decoded[0].name)
        assertEquals("id-1", decoded[1].id)
        assertEquals("Električenka\tZóna 100+101\\Brno", decoded[1].name)
    }
}
