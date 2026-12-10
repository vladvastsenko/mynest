package fi.vladi.mynest.core
import fi.vladi.mynest.data.*
import org.junit.Assert.*
import org.junit.Test
class ShoppingRulesTest{
 @Test fun exactShortage(){assertEquals("0.25",shortage(stockAmount("0.75"),"1"));assertEquals("0",shortage(stockAmount("2"),"1"))}
 @Test fun receiptKey(){val line=ReceiptLine("doc",2,"Milk","1",null,null);assertEquals("doc:2",receiptLineKey(line));assertNotEquals(receiptLineKey(line),receiptLineKey(line.copy(position=3)))}

 @Test fun lowStockClearsAfterReplenishment(){
  val p=StockProduct(id="p",title="Milk",unit="L",minimum="2")
  val b=StockBatch(productId="p",received="2026-12-10",quantity="1")
  assertEquals(setOf("p"),lowStockIds(listOf(p),listOf(b)))
  assertTrue(lowStockIds(listOf(p),listOf(b.copy(quantity="2"))).isEmpty())
 }
}
