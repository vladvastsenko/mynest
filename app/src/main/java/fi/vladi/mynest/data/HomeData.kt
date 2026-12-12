package fi.vladi.mynest.data

import androidx.room.*
import fi.vladi.mynest.core.*
import kotlinx.coroutines.flow.Flow
import java.time.*
import java.math.BigDecimal
import java.util.UUID

@Entity(tableName="shopping_preferences")
data class ShoppingPreference(@PrimaryKey val id:String,val title:String,val category:String="",val favorite:Boolean=false,val quantity:String="",val unit:String="")
@Entity(tableName="home_meters")
data class HomeMeter(@PrimaryKey val id:String=UUID.randomUUID().toString(),val title:String,val unit:String,val notes:String="")
@Entity(tableName="meter_readings",foreignKeys=[ForeignKey(entity=HomeMeter::class,parentColumns=["id"],childColumns=["meterId"],onDelete=ForeignKey.CASCADE)],indices=[Index(value=["meterId","date"],unique=true)])
data class MeterReading(@PrimaryKey val id:String=UUID.randomUUID().toString(),val meterId:String,val date:String,val value:String)
@Entity(tableName="home_payments")
data class HomePayment(@PrimaryKey val id:String=UUID.randomUUID().toString(),val module:String,val title:String,val due:String,val currency:String,val minor:Long,val months:Int,val anchor:Int,val reminderDays:Int=3,val active:Boolean=true,val notes:String="")
@Entity(tableName="pets")
data class Pet(@PrimaryKey val id:String=UUID.randomUUID().toString(),val title:String,val species:String,val birthday:String="",val notes:String="")
@Entity(tableName="pet_records",foreignKeys=[ForeignKey(entity=Pet::class,parentColumns=["id"],childColumns=["petId"],onDelete=ForeignKey.CASCADE)],indices=[Index("petId")])
data class PetRecord(@PrimaryKey val id:String=UUID.randomUUID().toString(),val petId:String,val kind:String,val title:String,val date:String,val nextDate:String="",val repeat:String="none",val reminderDays:Int=1,val notes:String="")
val paymentModules=setOf("utilities","subscriptions")
val petKinds=listOf("vaccine","feeding","vet")
@Dao interface HomeDao{
 @Query("SELECT * FROM shopping_preferences ORDER BY title COLLATE NOCASE") fun preferences():Flow<List<ShoppingPreference>>
 @Upsert suspend fun upsertPreference(p:ShoppingPreference)
 @Transaction suspend fun savePreference(p:ShoppingPreference){require(p.title.isNotBlank()&&p.id==purchaseKey(p.title));require(p.quantity.isBlank()||stockAmount(p.quantity).signum()>0);upsertPreference(p)}
 @Query("DELETE FROM shopping_preferences WHERE id=:id") suspend fun deletePreference(id:String)
 @Query("SELECT * FROM home_meters ORDER BY title COLLATE NOCASE") fun meters():Flow<List<HomeMeter>>
 @Upsert suspend fun upsertMeter(m:HomeMeter)
 @Query("SELECT * FROM home_meters WHERE id=:id") suspend fun meter(id:String):HomeMeter?
 @Transaction suspend fun saveMeter(m:HomeMeter){require(m.title.isNotBlank()&&m.unit.isNotBlank());val old=meter(m.id);require(old==null||old.unit==m.unit||readingsFor(m.id).isEmpty());upsertMeter(m)}
 @Query("DELETE FROM home_meters WHERE id=:id") suspend fun deleteMeter(id:String)
 @Query("SELECT * FROM meter_readings ORDER BY date DESC,id") fun readings():Flow<List<MeterReading>>
 @Query("SELECT * FROM meter_readings WHERE meterId=:id") suspend fun readingsFor(id:String):List<MeterReading>
 @Upsert suspend fun upsertReading(r:MeterReading)
 @Transaction suspend fun saveReading(r:MeterReading){require(meter(r.meterId)!=null);val normalized=r.copy(value=stockText(stockAmount(r.value)));validateMeterReadings(readingsFor(r.meterId).filterNot{it.id==r.id}+normalized);upsertReading(normalized)}
 @Query("DELETE FROM meter_readings WHERE id=:id") suspend fun deleteReading(id:String)
 @Query("SELECT * FROM home_payments ORDER BY active DESC,due,id") fun payments():Flow<List<HomePayment>>
 @Query("SELECT * FROM home_payments WHERE id=:id") suspend fun payment(id:String):HomePayment?
 @Upsert suspend fun upsertPayment(p:HomePayment)
 @Transaction suspend fun savePayment(p:HomePayment){validateHomePayment(p);upsertPayment(p)}
 @Query("DELETE FROM home_payments WHERE id=:id") suspend fun deletePayment(id:String)
 @Query("SELECT * FROM pets ORDER BY title COLLATE NOCASE") fun pets():Flow<List<Pet>>
 @Query("SELECT * FROM pets WHERE id=:id") suspend fun pet(id:String):Pet?
 @Upsert suspend fun upsertPet(p:Pet)
 @Transaction suspend fun savePet(p:Pet){require(p.title.isNotBlank()&&p.species.isNotBlank());require(parseIsoDate(p.birthday)?.let{it<=LocalDate.now()}!=false);upsertPet(p)}
 @Query("DELETE FROM pets WHERE id=:id") suspend fun deletePet(id:String)
 @Query("SELECT * FROM pet_records ORDER BY date DESC,id") fun petRecords():Flow<List<PetRecord>>
 @Upsert suspend fun upsertPetRecord(p:PetRecord)
 @Transaction suspend fun savePetRecord(p:PetRecord){require(pet(p.petId)!=null);validatePetRecord(p);upsertPetRecord(p)}
 @Query("DELETE FROM pet_records WHERE id=:id") suspend fun deletePetRecord(id:String)
}
fun validateMeterReadings(rows:List<MeterReading>,today:LocalDate=LocalDate.now()){
 val sorted=rows.sortedBy{LocalDate.parse(it.date)}
 require(sorted.map{it.date}.distinct().size==sorted.size)
 require(sorted.all{LocalDate.parse(it.date)<=today})
 require(sorted.map{stockAmount(it.value)}.zipWithNext().all{(a,b)->b>=a})
}
fun meterConsumption(rows:List<MeterReading>):List<Pair<MeterReading,BigDecimal?>>{
 val sorted=rows.sortedBy{it.date}
 return sorted.mapIndexed{i,r->r to if(i==0)null else stockAmount(r.value)-stockAmount(sorted[i-1].value)}.asReversed()
}
fun validateHomePayment(p:HomePayment){
 require(p.title.isNotBlank()&&p.module in paymentModules&&p.minor>=0&&p.months in 0..120&&p.anchor in 1..31&&p.reminderDays in 0..3650)
 LocalDate.parse(p.due);validateExpenseCurrency(p.currency)
}
fun nextHomePayment(p:HomePayment):HomePayment{
 validateHomePayment(p)
 if(p.months==0)return p.copy(active=false)
 val month=YearMonth.from(LocalDate.parse(p.due)).plusMonths(p.months.toLong())
 return p.copy(due=month.atDay(minOf(p.anchor,month.lengthOfMonth())).toString())
}
fun paymentExpenseId(p:HomePayment)="home-payment:"+p.id+":"+p.due
suspend fun NestDatabase.confirmHomePayment(expected:HomePayment,paidDate:String,actualMinor:Long,includeExpense:Boolean=true)=withTransaction{
 val p=home().payment(expected.id)?:error("Missing payment")
 require(p==expected&&p.active&&actualMinor>=0&&LocalDate.parse(paidDate)<=LocalDate.now())
 val key=paymentExpenseId(p)
 require(finance().expense(key)==null)
 finance().save(ManualExpense(id=key,title=p.title,date=paidDate,currency=p.currency,minor=actualMinor,category=p.module,notes=p.notes,module=p.module,recordId=p.id))
 finance().setSourceIncluded("manual:$key",includeExpense)
 home().savePayment(nextHomePayment(p))
}
fun validatePetRecord(p:PetRecord){
 require(p.kind in petKinds&&p.title.isNotBlank()&&p.repeat in calendarRepeats&&p.reminderDays in 0..3650)
 val date=LocalDate.parse(p.date)
 require(parseIsoDate(p.nextDate)?.let{it>=date}!=false)
 require(p.repeat=="none"||p.nextDate.isNotBlank())
}
fun homeRecordLinks(payments:List<HomePayment>,pets:List<Pet>)=mapOf("utilities" to payments.filter{it.module=="utilities"}.map{it.id to it.title},"subscriptions" to payments.filter{it.module=="subscriptions"}.map{it.id to it.title},"pets" to pets.map{it.id to it.title})
fun homeCalendarEntries(overrides:List<NestEvent>,payments:List<HomePayment>,pets:List<Pet>,records:List<PetRecord>):List<CalendarEntry>{
 val byId=overrides.associateBy{it.id};val names=pets.associateBy{it.id}
 fun entry(id:String,title:String,date:String,module:String,record:String,days:Int,repeat:String="none")=runCatching{
  val o=byId[id]
  CalendarEntry(id,title,LocalDate.parse(date),o?.let{LocalTime.parse(it.time)}?:LocalTime.of(9,0),module,record,repeat,o?.let{reminderOffsets(it.reminders)}?:listOf(days*1440,0).distinct(),automatic=true)
 }.getOrNull()
 return payments.filter{it.active}.mapNotNull{p->entry("home-payment:"+p.id,p.title,p.due,p.module,p.id,p.reminderDays)}+
 records.mapNotNull{r->names[r.petId]?.let{pet->val date=r.nextDate.ifBlank{r.date.takeIf{LocalDate.parse(it)>=LocalDate.now()}.orEmpty()};if(date.isBlank())null else entry("pet-record:"+r.id,pet.title+" · "+r.title,date,"pets",pet.id,r.reminderDays,r.repeat)}}
}
