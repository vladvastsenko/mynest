package fi.vladi.mynest.core
import java.time.*
import org.junit.Assert.*
import org.junit.Test
class WarrantyReminderTest {
    @Test fun boundaries() {
        val end="2027-01-31"
        assertFalse(warrantyDue(LocalDate.parse("2026-12-31"),end,30))
        assertTrue(warrantyDue(LocalDate.parse("2027-01-01"),end,30))
        assertTrue(warrantyDue(LocalDate.parse("2027-01-31"),end,30))
        assertFalse(warrantyDue(LocalDate.parse("2027-02-01"),end,30))
        assertFalse(warrantyDue(LocalDate.now(),"bad",30))
    }
    @Test fun scheduleFollowsLocalZoneAcrossDst() {
        val zone=ZoneId.of("Europe/Helsinki")
        val now=ZonedDateTime.of(2026,3,28,12,0,0,0,zone)
        val next=nextWarrantyCheck(now)
        assertEquals(LocalDate.of(2026,3,29),next.toLocalDate())
        assertEquals(LocalTime.of(9,0),next.toLocalTime())
        assertEquals(ZoneOffset.ofHours(3),next.offset)
        assertEquals(LocalDate.of(2026,3,29),nextWarrantyCheck(next.minusHours(1)).toLocalDate())
    }
    @Test fun keyChangesWhenWarrantyChanges() {
        val a=warrantyReminderKey("a","2027-01-31",30)
        assertEquals(a,warrantyReminderKey("a","2027-01-31",30))
        assertNotEquals(a,warrantyReminderKey("a","2027-01-31",10))
        assertNotEquals(a,warrantyReminderKey("b","2027-01-31",30))
    }
}
