package fi.vladi.mynest.core
import fi.vladi.mynest.data.*
import org.junit.Test
import org.junit.Assert.*
import java.time.LocalDate
import java.time.YearMonth
import java.math.BigInteger
class SmartShoppingTest {
 @Test fun recurrenceDeduplicatesDatesAndSkipsActiveItems(){
  val rows=listOf("2026-12-01","2026-12-01","2026-12-04","2026-12-07").mapIndexed{i,d->ConfirmedPurchase("$i","Milk",d,"2","L")}
  val today=LocalDate.parse("2026-12-11")
  fun get(items:List<ShoppingItem>)=shoppingSuggestions(emptyList(),emptyList(),emptyList(),emptyList(),rows,emptyList(),items,today)
  val s=get(emptyList()).single()
  assertEquals(3L,s.days);assertTrue(s.due);assertEquals("2",s.quantity)
  assertTrue(get(listOf(ShoppingItem(title=" milk "))).isEmpty())
 }
 @Test fun shortageAndNegativeMovements(){
  val p=StockProduct(id="p",title="Coffee",unit="kg",minimum="2")
  val s=shoppingSuggestions(listOf(p),listOf(StockBatch(productId="p",received="2026-12-01",quantity="0.5")),listOf(StockMovement(productId="p",batchId="b",date="2026-12-01",delta="-1")),emptyList(),emptyList(),emptyList(),emptyList(),LocalDate.parse("2026-12-11")).single()
  assertTrue(s.low);assertEquals("1.5",s.quantity);assertNull(s.days)
 }
 @Test fun receiptTotalsDoNotMixCurrencies(){
  val rows=listOf(ReceiptBundle(Receipt("a","Shop","2026-12-01","EUR",100),emptyList()),ReceiptBundle(Receipt("b","Shop","2026-12-01","USD",200),emptyList()))
  val m=purchaseMonths(rows,"EUR",YearMonth.parse("2026-12")).last()
  assertEquals(1,m.count);assertEquals(BigInteger.valueOf(100),m.total)
 }
}
