package fi.vladi.mynest.core
import fi.vladi.mynest.data.*
import org.junit.Test
import org.junit.Assert.*
import java.time.LocalDate
class MedicineRulesTest {
 @Test fun scheduleAndExpiry(){
  val m=Medicine(title="Example",expires="2027-02-01",startDate="2027-01-01",endDate="2027-01-03",times="08:00,20:00,08:00")
  val entries=medicineCalendarEntries(listOf(m))
  assertEquals(3,entries.size)
  val dose=entries.first{it.repeat=="daily"}
  assertEquals(3,occurrences(dose,LocalDate.parse("2027-01-01"),LocalDate.parse("2027-01-10")).size)
  assertEquals(1,medicineCalendarEntries(listOf(m.copy(active=false))).size)
 }
 @Test fun invalidSchedule(){assertTrue(runCatching{validateMedicine(Medicine(title="X",startDate="2027-01-02",endDate="2027-01-01",times="08:00"))}.isFailure)}
}
