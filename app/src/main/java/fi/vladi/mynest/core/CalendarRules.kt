package fi.vladi.mynest.core

import java.time.*
import java.time.temporal.ChronoUnit
import java.time.temporal.WeekFields
import java.util.Locale

val calendarModules = listOf("personal","assets","transport","supplies","care","documents","shopping","expenses","income","utilities","subscriptions","pets","medicine")
val calendarRepeats = listOf("none","daily","weekly","monthly","yearly")
const val MAX_REMINDER_MINUTES = 5_256_000
data class CalendarEntry(
    val id:String, val title:String, val date:LocalDate, val time:LocalTime,
    val module:String="personal", val recordId:String="", val repeat:String="none",
    val reminders:List<Int> = listOf(0), val notes:String="", val automatic:Boolean=false,
    val legacyKey:String?=null, val endsOn:LocalDate?=null
)
fun reminderOffsets(raw:String):List<Int> {
    if(raw.isBlank()) return emptyList()
    val values=raw.split(",").map { it.trim().toInt() }
    require(values.size<=10 && values.all { it in 0..MAX_REMINDER_MINUTES })
    return values.distinct().sortedDescending()
}
fun monthCells(month:YearMonth, locale:Locale):List<LocalDate?> {
    val first=month.atDay(1)
    val offset=Math.floorMod(first.dayOfWeek.value-WeekFields.of(locale).firstDayOfWeek.value,7)
    return List(42){ i -> (i-offset+1).takeIf { it in 1..month.lengthOfMonth() }?.let(month::atDay) }
}
fun occurrences(entry:CalendarEntry, from:LocalDate, through:LocalDate):List<LocalDate> {
    val to=entry.endsOn?.let{minOf(through,it)}?:through
    if(to<from || to<entry.date) return emptyList()
    val start=maxOf(from,entry.date)
    if(entry.repeat=="none") return listOf(entry.date).filter{it in start..to}
    fun at(i:Long):LocalDate=when(entry.repeat){
        "daily"->entry.date.plusDays(i)
        "weekly"->entry.date.plusWeeks(i)
        "monthly"->entry.date.plusMonths(i)
        "yearly"->entry.date.plusYears(i)
        else->error("Unsupported recurrence")
    }
    var index=when(entry.repeat){
        "daily"->ChronoUnit.DAYS.between(entry.date,start)
        "weekly"->ChronoUnit.WEEKS.between(entry.date,start)
        "monthly"->ChronoUnit.MONTHS.between(YearMonth.from(entry.date),YearMonth.from(start))
        "yearly"->(start.year-entry.date.year).toLong()
        else->return emptyList()
    }.coerceAtLeast(0)
    val result=mutableListOf<LocalDate>()
    var day=at(index)
    while(day<=to){if(day>=start)result.add(day);day=at(++index)}
    return result
}
/** Agenda for the selected day, including recurring and automatically projected entries. */
fun calendarEventsOn(entries:List<CalendarEntry>,day:LocalDate):List<CalendarEntry> =
    entries.filter{occurrences(it,day,day).isNotEmpty()}.sortedWith(compareBy({it.time},{it.title},{it.id}))

data class CalendarAlert(val key:String,val at:Instant,val legacyKey:String?)
fun alertsBetween(entry:CalendarEntry,from:Instant,to:Instant,zone:ZoneId):List<CalendarAlert> =
    entry.reminders.flatMap { minutes ->
        val lead=minutes.toLong()*60
        val first=from.plusSeconds(lead).atZone(zone).toLocalDate()
        val last=to.plusSeconds(lead).atZone(zone).toLocalDate()
        occurrences(entry,first,last).mapNotNull{ day ->
            val at=day.atTime(entry.time).atZone(zone).toInstant().minusSeconds(lead)
            if(at<from || at>to)null else CalendarAlert("${entry.id}|${day}|${entry.time}|$minutes",at,entry.legacyKey)
        }
    }

/** Mileage thresholds remain actionable until their source plan is completed or changed. */
fun pendingMileageAlerts(entries:List<CalendarEntry>,now:Instant,zone:ZoneId):List<CalendarAlert> =
    entries.filter{it.id.startsWith("vehicle-km:")}.flatMap{entry->
        entry.reminders.mapNotNull{minutes->
            val at=entry.date.atTime(entry.time).atZone(zone).toInstant().minusSeconds(minutes.toLong()*60)
            if(at>now)null else CalendarAlert("${entry.id}|${entry.date}|${entry.time}|$minutes",at,entry.legacyKey)
        }
    }
