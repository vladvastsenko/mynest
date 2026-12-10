package fi.vladi.mynest.core
import fi.vladi.mynest.data.*
import java.time.*
import org.junit.Assert.*
import org.junit.Test
class CalendarProjectionTest {
    private val a=Asset(id="asset",title="Coffee maker")
    private val w=Warranty(id="w",assetId=a.id,months=24,endsOn="2028-12-10",reminderDays=30)
    private val d=NestDocument(id="d",title="Policy",mime="application/pdf",sha256="hash",byteCount=1,category="insurance",expiresOn="2027-01-01")
    @Test fun projectedSourcesHaveStableIdentityAndNoDuplicate(){
        val e=NestEvent(id="warranty:w",time="15:30",reminders="60,1440")
        val result=calendarEntries(listOf(e),listOf(a),listOf(w),listOf(d))
        assertEquals(2,result.size)
        val warranty=result.first{it.id=="warranty:w"}
        assertEquals(a.id,warranty.recordId)
        assertEquals(LocalDate.parse(w.endsOn),warranty.date)
        assertEquals(LocalTime.of(15,30),warranty.time)
        assertEquals(listOf(1440,60),warranty.reminders)
        assertEquals(1,calendarEntries(listOf(e),emptyList(),listOf(w),listOf(d)).size)
    }
    @Test fun changingSourceDateUpdatesCalendar(){
        assertEquals(LocalDate.parse("2028-12-11"),calendarEntries(emptyList(),listOf(a),listOf(w.copy(endsOn="2028-12-11")),emptyList()).single().date)
        assertTrue(calendarEntries(emptyList(),emptyList(),emptyList(),listOf(d.copy(expiresOn=""))).isEmpty())
    }
    @Test fun manualEventCanTargetEveryModule(){
        val events=calendarModules.map{NestEvent(title="Test",date="2026-12-10",module=it)}
        assertEquals(calendarModules.toSet(),calendarEntries(events,emptyList(),emptyList(),emptyList()).map{it.module}.toSet())
    }
}
