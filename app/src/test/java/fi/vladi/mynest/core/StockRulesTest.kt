package fi.vladi.mynest.core
import org.junit.Assert.*
import org.junit.Test
import fi.vladi.mynest.data.*
class StockRulesTest {
 @Test fun firstExpiryFirstOut(){
  val lots=listOf(StockLot("a","2026-12-20","2026-12-01","1.5"),StockLot("b","2026-12-15","2026-12-10","0.75"))
  assertEquals(listOf("b" to "0.75","a" to "0.25"),allocateStock(lots,stockAmount("1")))
 }
 @Test(expected=IllegalArgumentException::class) fun cannotConsumeMoreThanAvailable(){allocateStock(emptyList(),stockAmount("1"))}
 @Test fun depletedBatchDisappearsFromCalendar(){
  val p=StockProduct(id="p",title="Milk",unit="L")
  val b=StockBatch(id="b",productId="p",received="2026-12-10",expires="2026-12-20",quantity="1")
  fun entries(batch:StockBatch)=calendarEntries(emptyList(),emptyList(),emptyList(),emptyList(),products=listOf(p),batches=listOf(batch))
  assertEquals("stock-batch:b",entries(b).single().id)
  assertTrue(entries(b.copy(quantity="0")).isEmpty())
 }
}
