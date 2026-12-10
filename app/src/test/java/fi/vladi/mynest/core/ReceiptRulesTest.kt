package fi.vladi.mynest.core
import org.junit.Assert.*
import org.junit.Test
class ReceiptRulesTest {
    @Test fun explicitFinnishReceipt(){
        val h=receiptHints("Myymälä: Test\n15.12.2026\nMaito 2 x 1,50 3,00\nYhteensä: 3,00 EUR",listOf("Yhteensä"),listOf("Myymälä"))
        assertEquals("Test",h.merchant);assertEquals("2026-12-15",h.date);assertEquals("EUR",h.currency);assertEquals("3.00",h.total)
        assertEquals(ReceiptItemHint("Maito","2","1.50","3.00"),h.items.single())
    }
    @Test fun ambiguousFieldsRemainEmpty(){
        val h=receiptHints("03/04/2026\nBread 2.00\nTOTAL 2.00 USD\nTOTAL 3.00 EUR",listOf("TOTAL"),listOf("Store"))
        assertEquals("",h.date);assertEquals("",h.currency);assertEquals("",h.total);assertEquals("",h.merchant)
        assertEquals("",h.items.single().quantity)
    }
    @Test fun quantityAndDiscountAreExact(){assertEquals("0.125",validateReceiptQuantity("0,125"));assertEquals("",validateReceiptQuantity(""));assertEquals(-150L,receiptMinor("-1,50","EUR"))}
}
