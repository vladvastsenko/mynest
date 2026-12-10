package fi.vladi.mynest.core
import fi.vladi.mynest.data.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test
class CareRulesTest{
 @Test fun repeatFromCompletion(){
  val d=LocalDate.parse("2026-08-31")
  assertEquals("2027-02-28",nextCareDate(d,null,6))
  assertEquals("2026-09-07",nextCareDate(d,7,null))
  assertNull(nextCareDate(d,null,null))
 }
 @Test fun activePlanCalendar(){
  val p=CarePlan(id="p",title="Filter",dueDate="2027-01-01")
  fun entries(plan:CarePlan)=calendarEntries(emptyList(),emptyList(),emptyList(),emptyList(),carePlans=listOf(plan))
  assertEquals("care-plan:p",entries(p).single().id)
  assertTrue(entries(p.copy(active=false)).isEmpty())
 }
 @Test fun receiptCostNotDuplicated(){
  val l=CareLog(id="a",planId=null,title="Filter",assetId=null,date="2026-12-10",notes="",costMinor=100,currency="EUR",documentId="d")
  val values=careExpenseSources(listOf(l,l.copy(id="b")),listOf(Receipt("d","Shop","2026-12-10","EUR",200)))
  assertEquals(1,values.size);assertEquals(200L,values.single().minor)
 }
}
