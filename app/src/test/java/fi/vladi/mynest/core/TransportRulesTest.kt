package fi.vladi.mynest.core
import fi.vladi.mynest.data.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test
class TransportRulesTest {
    @Test fun intervalAndOcr(){
        assertEquals("2027-02-28",nextServiceDate(LocalDate.parse("2026-02-28"),12))
        assertEquals(11000L,nextServiceKm(1000,10000))
        assertEquals("12345",odometerHint("ODO: 12345 km","Mileage"))
        assertEquals("",odometerHint("12345","Mileage"))
        assertEquals("",odometerHint("ODO: 123\nODO: 456","Mileage"))
    }
    @Test fun fullTankConsumption(){
        assertEquals("5.00",consumptionPer100(listOf(FuelReading(1000,"40",true),FuelReading(1200,"10",false),FuelReading(1400,"10",true))).toString())
        assertNull(consumptionPer100(listOf(FuelReading(1000,"40",true))))
    }
    @Test fun projectionAndExpenseDedup(){
        val v=Vehicle(id="v",title="Car")
        val p=VehiclePlan(id="p",vehicleId="v",kind="oil",title="Oil",dueDate="2027-01-01",dueKm=100)
        val log=VehicleLog(id="l",vehicleId="v",kind="fuel",date="2026-12-10",km=120,title="Fuel",costMinor=400,currency="EUR",documentId="d")
        assertEquals("2026-12-10",mileageCrossing(p,listOf(log)))
        val entries=calendarEntries(emptyList(),emptyList(),emptyList(),emptyList(),listOf(v),listOf(p),listOf(log))
        assertEquals(setOf("vehicle-plan:p","vehicle-km:p"),entries.map{it.id}.toSet())
        val receipt=Receipt("d","Shop","2026-12-10","EUR",350)
        val costs=transportExpenseSources(listOf(log,log.copy(id="l2")),listOf(receipt))
        assertEquals(1,costs.size);assertEquals(350L,costs.single().minor)
    }

    @Test fun validatesHistoricalOdometer(){
        val first=VehicleLog(id="a",vehicleId="v",kind="mileage",date="2026-01-01",km=100,title="Read")
        val last=first.copy(id="b",date="2026-03-01",km=300)
        val middle=first.copy(id="c",date="2026-02-01",km=200)
        assertTrue(odometerConsistent(middle,listOf(first,last)))
        assertFalse(odometerConsistent(middle.copy(km=350),listOf(first,last)))
        assertFalse(odometerConsistent(middle.copy(km=99),listOf(first,last)))
    }
    @Test fun incompleteReceiptFallsBackToEnteredAmountWithoutDuplicating(){
        val log=VehicleLog(id="a",vehicleId="v",kind="fuel",date="2026-01-01",km=100,title="Fuel",costMinor=500,documentId="d")
        val receipt=Receipt("d","","","",null)
        val values=transportExpenseSources(listOf(log,log.copy(id="b")),listOf(receipt))
        assertEquals(1,values.size);assertEquals(500L,values.single().minor);assertEquals("receipt:d",values.single().sourceKey)
    }

    @Test fun isolatedOdometerPhotoIsOnlyCandidate(){
        assertEquals("45678",odometerPhotoCandidate("45678 km","Mileage"))
        assertEquals("",odometerPhotoCandidate("45678\n123.4","Mileage"))
    }
    @Test fun missedMileageAlertRemainsPendingUntilSourceRemoved(){
        val e=CalendarEntry("vehicle-km:p","Oil",LocalDate.parse("2026-01-01"),java.time.LocalTime.of(9,0),reminders=listOf(0))
        val now=java.time.Instant.parse("2026-02-01T10:00:00Z")
        val zone=java.time.ZoneOffset.UTC
        assertEquals(1,pendingMileageAlerts(listOf(e),now,zone).size)
        assertTrue(pendingMileageAlerts(listOf(e.copy(reminders=emptyList())),now,zone).isEmpty())
        assertTrue(pendingMileageAlerts(emptyList(),now,zone).isEmpty())
    }
}
