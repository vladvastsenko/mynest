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
 @Test fun noConfirmedTotalUsesOneLinkedCost(){
  val v=VehicleLog(id="v",vehicleId="car",kind="repair",date="2026-12-10",km=null,title="Repair",costMinor=100,documentId="d")
  val c=CareLog(id="c",planId=null,title="Care",assetId=null,date="2026-12-10",notes="",costMinor=200,currency="EUR",documentId="d")
  assertEquals(1,expenseEntries(listOf(Receipt("d","","","EUR",null)),listOf(v),listOf(c)).size)
 }
}
