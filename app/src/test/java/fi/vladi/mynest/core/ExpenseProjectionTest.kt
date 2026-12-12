package fi.vladi.mynest.core
import fi.vladi.mynest.data.*
import org.junit.Assert.*
import org.junit.Test
class ExpenseProjectionTest{
 @Test fun crossModuleReceiptAuthoritative(){
  val receipt=Receipt("d","Store","2026-12-10","EUR",999)
  val v=VehicleLog(id="v",vehicleId="car",kind="repair",date="2026-12-10",km=null,title="Repair",costMinor=100,currency="EUR",documentId="d")
  val c=CareLog(id="c",planId="p",title="Care",assetId=null,date="2026-12-10",notes="",costMinor=200,currency="EUR",documentId="d")
  val rows=expenseEntries(listOf(receipt),listOf(v),listOf(c,c.copy(id="other",documentId=null,currency="USD")))
  assertEquals(2,rows.size)
  assertEquals(999L,rows.single{it.key=="receipt:d"}.minor)
  assertEquals("USD",rows.single{it.key=="care-log:other"}.currency)
 }
 @Test fun linkedCostIsExcludedUntilCheckedAndUpdatesByStableId(){
  val id=recordCostId("medicine","m")
  val first=ManualExpense(id=id,title="Medicine",date="2026-12-10",currency="EUR",minor=1234,category="medicine",module="medicine",recordId="m")
  val off=ExpenseLabel("manual:$id",excluded=true)
  assertTrue(expenseEntries(emptyList(),emptyList(),emptyList(),manual=listOf(first),labels=listOf(off)).isEmpty())
  val hidden=expenseEntries(emptyList(),emptyList(),emptyList(),manual=listOf(first),labels=listOf(off),includeHidden=true).single()
  assertTrue(hidden.hidden)
  val changed=first.copy(minor=2000)
  val rows=expenseEntries(emptyList(),emptyList(),emptyList(),manual=listOf(changed),labels=listOf(off.copy(excluded=false)))
  assertEquals(1,rows.size)
  assertEquals(2000L,rows.single().minor)
  assertEquals("medicine",rows.single().module)
  assertEquals("m",rows.single().recordId)
  assertNotEquals(id,recordCostId("pet","m"))
 }
 @Test fun linkedDocumentCostDoesNotDuplicateReceipt(){
  val receipt=Receipt("d","Store","2026-12-10","EUR",999)
  val manual=ManualExpense(id=recordCostId("document","d"),title="Invoice",date="2026-12-10",currency="EUR",minor=999,category="documents",documentId="d",module="documents",recordId="d")
  assertEquals(999L,expenseEntries(listOf(receipt),emptyList(),emptyList(),manual=listOf(manual)).single().minor)
 }
 @Test fun excludingVehicleSourceDoesNotExcludeSeparatelyConfirmedReceipt(){
  val receipt=Receipt("d","Store","2026-12-10","EUR",999)
  val vehicle=VehicleLog(id="v",vehicleId="car",kind="repair",date="2026-12-10",km=null,title="Repair",costMinor=999,documentId="d")
  val rows=expenseEntries(listOf(receipt),listOf(vehicle),emptyList(),labels=listOf(ExpenseLabel("vehicle-log:v",excluded=true)))
  assertEquals(listOf("receipt:d"),rows.map{it.key})
  assertEquals(999L,rows.single().minor)
 }
 @Test fun shoppingReceiptPhotoRetainsSeparateLineCostsUntilReviewed(){
  val items=listOf(ShoppingItem(id="a",title="Milk"),ShoppingItem(id="b",title="Bread"))
  val links=items.map{ExpenseLabel(shoppingReceiptKey(it.id),receiptId="d")}
  val costs=items.mapIndexed{i,p->ManualExpense(id=recordCostId("shopping",p.id),title=p.title,date="2026-12-10",currency="EUR",minor=100L*(i+1),category="shopping",module="shopping",recordId=p.id)}
  val unreviewed=expenseEntries(emptyList(),emptyList(),emptyList(),manual=costs,labels=links,shoppingItems=items)
  assertEquals(2,unreviewed.size)
  assertTrue(unreviewed.all{it.documentId=="d"})
  assertEquals(java.math.BigInteger.valueOf(300),expenseTotal(unreviewed))
  val receipt=Receipt("d","Store","2026-12-10","EUR",350)
  val reviewed=expenseEntries(listOf(receipt),emptyList(),emptyList(),manual=costs,labels=links,shoppingItems=items).single()
  assertEquals(350L,reviewed.minor)
  assertEquals("shopping",reviewed.category)
  assertEquals(setOf("a","b"),reviewed.origins.filter{it.module=="shopping"}.map{it.recordId}.toSet())
  val noCosts=expenseEntries(listOf(receipt),emptyList(),emptyList(),labels=links,shoppingItems=items).single()
  assertEquals(setOf("a","b"),noCosts.origins.filter{it.module=="shopping"}.map{it.recordId}.toSet())
  val excluded=expenseEntries(listOf(receipt),emptyList(),emptyList(),manual=costs,labels=links+ExpenseLabel("receipt:d",excluded=true),shoppingItems=items)
  assertEquals(java.math.BigInteger.valueOf(300),expenseTotal(excluded))
  val documentCost=ManualExpense(id=recordCostId("document","d"),title="Receipt",date="2026-12-10",currency="EUR",minor=350,category="documents",documentId="d",module="documents",recordId="d")
  assertEquals(350L,expenseEntries(emptyList(),emptyList(),emptyList(),manual=costs+documentCost,labels=links,shoppingItems=items).single().minor)
 }
 @Test fun noConfirmedTotalUsesOneLinkedCost(){
  val v=VehicleLog(id="v",vehicleId="car",kind="repair",date="2026-12-10",km=null,title="Repair",costMinor=100,documentId="d")
  val c=CareLog(id="c",planId=null,title="Care",assetId=null,date="2026-12-10",notes="",costMinor=200,currency="EUR",documentId="d")
  assertEquals(1,expenseEntries(listOf(Receipt("d","","","EUR",null)),listOf(v),listOf(c)).size)
 }
}
