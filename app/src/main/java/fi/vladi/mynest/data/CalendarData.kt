package fi.vladi.mynest.data

import androidx.room.*
import fi.vladi.mynest.core.*
import kotlinx.coroutines.flow.*
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

@Entity(tableName="calendar_events")
data class NestEvent(
    @PrimaryKey val id:String=UUID.randomUUID().toString(),
    val title:String="",val date:String="",val time:String="09:00",
    val module:String="personal",val recordId:String="",val repeat:String="none",
    val reminders:String="0",val notes:String=""
)
@Dao interface CalendarDao {
    @Query("SELECT * FROM calendar_events") fun observe():Flow<List<NestEvent>>
    @Upsert suspend fun save(event:NestEvent)
    @Query("DELETE FROM calendar_events WHERE id=:id") suspend fun delete(id:String)
}
fun NestEvent.entry():CalendarEntry? = runCatching {
    require(title.isNotBlank() && module in calendarModules && repeat in calendarRepeats)
    CalendarEntry(id,title,LocalDate.parse(date),LocalTime.parse(time),module,recordId,repeat,reminderOffsets(reminders),notes)
}.getOrNull()

// Source dates/titles are projected, never copied. Overrides only contain reminder settings.
fun calendarEntries(events:List<NestEvent>,assets:List<Asset>,warranties:List<Warranty>,documents:List<NestDocument>):List<CalendarEntry> {
    val overrides=events.associateBy{it.id}
    fun auto(id:String,title:String,date:String,module:String,record:String,defaultOffsets:List<Int>,legacy:String?=null):CalendarEntry? = runCatching {
        val override=overrides[id]
        CalendarEntry(id,title,LocalDate.parse(date),override?.let{LocalTime.parse(it.time)}?:LocalTime.of(9,0),
            module,record,"none",override?.let{reminderOffsets(it.reminders)}?:defaultOffsets,automatic=true,
            legacyKey=if(override==null)legacy else null)
    }.getOrNull()
    val byId=assets.associateBy{it.id}
    return events.filterNot{it.id.startsWith("warranty:")||it.id.startsWith("document:")}.mapNotNull{it.entry()}+
        warranties.mapNotNull{ w -> byId[w.assetId]?.let{a -> auto("warranty:"+w.id,a.title,w.endsOn,"assets",a.id,listOf(w.reminderDays*1440),warrantyReminderKey(w.id,w.endsOn,w.reminderDays))} }+
        documents.filter{it.expiresOn.isNotBlank()}.mapNotNull{d -> auto("document:"+d.id,d.title,d.expiresOn,"documents",d.id,listOf(7*1440)) }
}
fun NestDatabase.calendarEntriesFlow():Flow<List<CalendarEntry>> = combine(calendar().observe(),inventory().assets(),inventory().allWarranties(),inventory().documents(),::calendarEntries)
