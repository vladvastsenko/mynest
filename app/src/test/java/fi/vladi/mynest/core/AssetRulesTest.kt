package fi.vladi.mynest.core
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
class AssetRulesTest {
    @Test fun warrantyDates() {
        assertEquals(LocalDate.of(2025,2,28), warrantyEnd(LocalDate.of(2024,2,29),12))
        assertEquals(LocalDate.of(2026,2,28), warrantyEnd(LocalDate.of(2026,1,31),1))
        assertNull(warrantyEnd(null,12))
        assertNull(warrantyEnd(LocalDate.of(2026,1,1),null))
    }
    @Test fun exactMoney() {
        assertEquals(29999L, parseMoneyMinor("299,99","EUR"))
        assertEquals(1234L, parseMoneyMinor("1.234","KWD"))
        assertEquals("299.99",formatMoneyMinor(29999,"EUR"))
        assertNull(parseMoneyMinor("","EUR"))
    }
    @Test(expected = ArithmeticException::class) fun rejectFractionalMinorUnit() { parseMoneyMinor("1.001","EUR") }
    @Test(expected = IllegalArgumentException::class) fun rejectNegativeMoney() { parseMoneyMinor("-1","EUR") }
}
