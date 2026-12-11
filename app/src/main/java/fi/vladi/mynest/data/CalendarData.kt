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
fun calendarEntries(events:List<NestEvent>,assets:List<Asset>,warranties:List<Warranty>,documents:List<NestDocument>,vehicles:List<Vehicle> = emptyList(),plans:List<VehiclePlan> = emptyList(),logs:List<VehicleLog> = emptyList(),products:List<StockProduct> = emptyList(),batches:List<StockBatch> = emptyList(),carePlans:List<CarePlan> = emptyList()):List<CalendarEntry> {
    val overrides=events.associateBy{it.id}
    fun auto(id:String,title:String,date:String,module:String,record:String,defaultOffsets:List<Int>,legacy:String?=null):CalendarEntry? = runCatching {
        val override=overrides[id]
        CalendarEntry(id,title,LocalDate.parse(date),override?.let{LocalTime.parse(it.time)}?:LocalTime.of(9,0),
            module,record,"none",override?.let{reminderOffsets(it.reminders)}?:defaultOffsets,automatic=true,
            legacyKey=if(override==null)legacy else null)
    }.getOrNull()
    val byId=assets.associateBy{it.id}
    return events.filterNot{it.id.startsWith("warranty:")||it.id.startsWith("document:")||it.id.startsWith("vehicle-plan:")||it.id.startsWith("vehicle-km:")||it.id.startsWith("stock-batch:")||it.id.startsWith("care-plan:")||it.id.startsWith("home-payment:")||it.id.startsWith("pet-record:")}.mapNotNull{it.entry()}+
        warranties.mapNotNull{ w -> byId[w.assetId]?.let{a -> auto("warranty:"+w.id,a.title,w.endsOn,"assets",a.id,listOf(w.reminderDays*1440),warrantyReminderKey(w.id,w.endsOn,w.reminderDays))} }+
        documents.filter{it.expiresOn.isNotBlank()}.mapNotNull{d -> auto("document:"+d.id,d.title,d.expiresOn,"documents",d.id,listOf(7*1440)) }+
        plans.flatMap { p -> vehicles.firstOrNull{it.id==p.vehicleId}?.let{v ->
            val title=v.title+" · "+p.title
            listOfNotNull(auto("vehicle-plan:"+p.id,title,p.dueDate,"transport",v.id,listOf(p.reminderDays*1440)),
                mileageCrossing(p,logs)?.let{auto("vehicle-km:"+p.id,title,it,"transport",v.id,listOf(0))})
        }.orEmpty() }+
        batches.filter{it.expires.isNotBlank()&&stockAmount(it.quantity).signum()>0}.mapNotNull{b->products.firstOrNull{it.id==b.productId}?.let{p->auto("stock-batch:"+b.id,p.title,b.expires,"supplies",p.id,listOf(b.reminderDays*1440))}}+
        carePlans.filter{it.active}.mapNotNull{p->auto("care-plan:"+p.id,p.title,p.dueDate,"care",p.id,listOf(p.reminderDays*1440))}
}
fun NestDatabase.calendarEntriesFlow():Flow<List<CalendarEntry>> {
 val base=combine(combine(calendar().observe(),inventory().assets(),inventory().allWarranties(),inventory().documents()){e,a,w,d-> CalendarSources(e,a,w,d)},combine(transport().vehicles(),transport().plans(),transport().logs()){v,p,l->Triple(v,p,l)},combine(stock().products(),stock().batches()){p,b->p to b},care().plans()){s,t,stock,care->calendarEntries(s.events,s.assets,s.warranties,s.documents,t.first,t.second,t.third,stock.first,stock.second,care)}
 val homeEvents=combine(calendar().observe(),home().payments(),home().pets(),home().petRecords()){e,p,pets,records->homeCalendarEntries(e,p,pets,records)}
 return combine(base,homeEvents,medicine().observe()){a,b,m->a+b+medicineCalendarEntries(m)}
}
private data class CalendarSources(val events:List<NestEvent>,val assets:List<Asset>,val warranties:List<Warranty>,val documents:List<NestDocument>)
