package fi.vladi.mynest.core
import java.time.*
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test
class CalendarRulesTest {
    private val event=CalendarEntry("a","A",LocalDate.parse("2026-01-31"),LocalTime.of(9,0),repeat="monthly",reminders=listOf(0,60))
    @Test fun monthlyKeepsOriginalAnchor(){
        assertEquals(listOf(LocalDate.parse("2026-02-28"),LocalDate.parse("2026-03-31")),occurrences(event,LocalDate.parse("2026-02-01"),LocalDate.parse("2026-03-31")))
    }
    @Test fun localeWeekStart(){
        assertEquals(LocalDate.parse("2026-02-01"),monthCells(YearMonth.of(2026,2),Locale.US).first())
        assertNull(monthCells(YearMonth.of(2026,2),Locale.UK).first())
    }
    @Test fun reminderOffsetsAndDst(){
        assertEquals(listOf(1440,60,0),reminderOffsets("0,1440,60,60"))
        val zone=ZoneId.of("Europe/Helsinki")
        val alerts=alertsBetween(event,Instant.parse("2026-03-30T00:00:00Z"),Instant.parse("2026-03-31T12:00:00Z"),zone)
        assertEquals(setOf(Instant.parse("2026-03-31T05:00:00Z"),Instant.parse("2026-03-31T06:00:00Z")),alerts.map{it.at}.toSet())
    }
    @Test fun selectedDayShowsAllExistingEventsInTimeOrder(){
        val selected=LocalDate.parse("2026-03-31")
        val medicine=CalendarEntry("med","Medicine",selected.minusDays(2),LocalTime.of(8,0),module="medicine",repeat="daily",automatic=true,endsOn=selected)
        val personal=CalendarEntry("personal","Appointment",selected,LocalTime.of(10,0))
        val other=personal.copy(id="other",date=selected.plusDays(2))
        val entries=listOf(other,personal,event,medicine)
        assertEquals(listOf("med","a","personal"),calendarEventsOn(entries,selected).map{it.id})
        assertTrue(calendarEventsOn(entries,selected.plusDays(1)).isEmpty())
        assertEquals(listOf("other"),calendarEventsOn(entries,selected.plusDays(2)).map{it.id})
    }
    @Test(expected=IllegalArgumentException::class) fun invalidOffset(){reminderOffsets("-1")}
}
