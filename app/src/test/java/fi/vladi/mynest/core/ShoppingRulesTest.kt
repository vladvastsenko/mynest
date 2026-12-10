package fi.vladi.mynest.core
import fi.vladi.mynest.data.*
import org.junit.Assert.*
import org.junit.Test
class ShoppingRulesTest{
 @Test fun exactShortage(){assertEquals("0.25",shortage(stockAmount("0.75"),"1"));assertEquals("0",shortage(stockAmount("2"),"1"))}
 @Test fun receiptKey(){val line=ReceiptLine("doc",2,"Milk","1",null,null);assertEquals("doc:2",receiptLineKey(line));assertNotEquals(receiptLineKey(line),receiptLineKey(line.copy(position=3)))}
}
