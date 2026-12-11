package fi.vladi.mynest.core
import fi.vladi.mynest.data.*
import java.math.BigInteger
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Test
import org.junit.Assert.*
class PremiumForecastTest{
 @Test fun consumptionNeedsHistory(){
  val today=LocalDate.parse("2026-12-10")
  val rows=listOf(StockMovement(productId="p",batchId="b",date="2026-12-01",delta="-2"),StockMovement(productId="p",batchId="b",date="2026-12-06",delta="-3"),StockMovement(productId="p",batchId="b",date="2026-12-09",delta="100"))
  assertEquals(20L,stockDepletionDays("p",BigDecimal.TEN,rows,today))
  assertNull(stockDepletionDays("p",BigDecimal.TEN,rows.take(1),today))
 }
 @Test fun monthlyForecastNoDoubleScheduledCharge(){
  val rows=listOf(ExpenseEntry("a","2026-11-01","EUR",1000,"Groceries",category="shopping"),ExpenseEntry("b","2026-11-01","EUR",900,"Water",category="utilities"))
  val plan=HomePayment(id="p",module="utilities",title="Water",due="2026-12-31",currency="EUR",minor=1200,months=1,anchor=31)
  val result=monthlyForecast(rows,listOf(plan),"EUR",LocalDate.parse("2026-12-11"))
  assertEquals(BigInteger.valueOf(2200),result.total)
 }
 @Test fun estimateDoesNotMixUnits(){
  val items=listOf(ShoppingItem(title="Milk",quantity="2"),ShoppingItem(title="Milk",quantity="2",unit="L"))
  val prices=listOf(PurchasePrice("milk","A","2026-12-01","EUR",100))
  val e=basketEstimate(items,prices,"EUR")
  assertEquals(BigInteger.valueOf(200),e.total);assertEquals(1,e.matched);assertEquals(2,e.items)
 }
}
