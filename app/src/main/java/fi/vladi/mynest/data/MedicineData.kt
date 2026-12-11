package fi.vladi.mynest.data

import androidx.room.*
import fi.vladi.mynest.core.CalendarEntry
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

@Entity(tableName="medicines")
data class Medicine(@PrimaryKey val id:String=UUID.randomUUID().toString(),val title:String="",val quantity:String="",val expires:String="",val reminderDays:Int=30,val person:String="",val dose:String="",val startDate:String="",val endDate:String="",val times:String="",val notes:String="",val active:Boolean=true)
@Entity(tableName="medicine_photos",primaryKeys=["medicineId","documentId"],foreignKeys=[
 ForeignKey(entity=Medicine::class,parentColumns=["id"],childColumns=["medicineId"],onDelete=ForeignKey.CASCADE),
 ForeignKey(entity=NestDocument::class,parentColumns=["id"],childColumns=["documentId"],onDelete=ForeignKey.CASCADE)
],indices=[Index("documentId")])
data class MedicinePhoto(val medicineId:String,val documentId:String)
@Dao interface MedicineDao {
 @Query("SELECT * FROM medicines ORDER BY title COLLATE NOCASE") fun observe():Flow<List<Medicine>>
 @Upsert suspend fun save(value:Medicine)
 @Query("DELETE FROM medicines WHERE id=:id") suspend fun delete(id:String)
 @Query("SELECT * FROM medicine_photos") fun photos():Flow<List<MedicinePhoto>>
 @Insert(onConflict=OnConflictStrategy.IGNORE) suspend fun link(value:MedicinePhoto)
 @Query("DELETE FROM medicine_photos WHERE medicineId=:medicineId AND documentId=:documentId") suspend fun unlink(medicineId:String,documentId:String)
}
fun medicineTimes(raw:String):List<LocalTime> = if(raw.isBlank())emptyList() else raw.split(",").map{LocalTime.parse(it.trim())}.also{require(it.size<=12)}.distinct().sorted()
fun validateMedicine(m:Medicine){
 require(m.title.isNotBlank()&&m.reminderDays in 0..365)
 if(m.expires.isNotBlank())LocalDate.parse(m.expires)
 val times=medicineTimes(m.times)
 if(times.isNotEmpty()){
  val start=LocalDate.parse(m.startDate)
  if(m.endDate.isNotBlank())require(LocalDate.parse(m.endDate)>=start)
 }
}
fun medicineCalendarEntries(items:List<Medicine>):List<CalendarEntry> = items.flatMap{m->
 runCatching {
  validateMedicine(m)
  val expiry=if(m.expires.isBlank())emptyList() else listOf(CalendarEntry("medicine-expiry:"+m.id,m.title,LocalDate.parse(m.expires),LocalTime.of(9,0),"medicine",m.id,reminders=listOf(m.reminderDays*1440,0).distinct(),automatic=true))
  val doses=if(!m.active)emptyList() else medicineTimes(m.times).map{t->CalendarEntry("medicine-dose:"+m.id+":"+t,m.title+if(m.dose.isBlank())"" else " · "+m.dose,LocalDate.parse(m.startDate),t,"medicine",m.id,"daily",listOf(0),automatic=true,endsOn=m.endDate.takeIf{it.isNotBlank()}?.let(LocalDate::parse))}
  expiry+doses
 }.getOrDefault(emptyList())
}
