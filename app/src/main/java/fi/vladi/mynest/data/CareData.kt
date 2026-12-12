package fi.vladi.mynest.data
import androidx.room.*
import fi.vladi.mynest.core.*
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.util.UUID

@Entity(tableName="care_plans",foreignKeys=[ForeignKey(entity=Asset::class,parentColumns=["id"],childColumns=["assetId"],onDelete=ForeignKey.SET_NULL)],indices=[Index("assetId")])
data class CarePlan(@PrimaryKey val id:String=UUID.randomUUID().toString(),val title:String,val category:String="",val location:String="",val assetId:String?=null,val dueDate:String,val repeatDays:Int?=null,val repeatMonths:Int?=null,val reminderDays:Int=7,val notes:String="",val active:Boolean=true)
@Entity(tableName="care_materials",primaryKeys=["planId","productId"],foreignKeys=[ForeignKey(entity=CarePlan::class,parentColumns=["id"],childColumns=["planId"],onDelete=ForeignKey.CASCADE),ForeignKey(entity=StockProduct::class,parentColumns=["id"],childColumns=["productId"],onDelete=ForeignKey.CASCADE)],indices=[Index("productId")])
data class CareMaterial(val planId:String,val productId:String,val quantity:String)
@Entity(tableName="care_logs",foreignKeys=[ForeignKey(entity=CarePlan::class,parentColumns=["id"],childColumns=["planId"],onDelete=ForeignKey.SET_NULL),ForeignKey(entity=Asset::class,parentColumns=["id"],childColumns=["assetId"],onDelete=ForeignKey.SET_NULL),ForeignKey(entity=NestDocument::class,parentColumns=["id"],childColumns=["documentId"],onDelete=ForeignKey.SET_NULL)],indices=[Index("planId"),Index("assetId"),Index("documentId")])
data class CareLog(@PrimaryKey val id:String=UUID.randomUUID().toString(),val planId:String?,val title:String,val assetId:String?,val date:String,val notes:String,val costMinor:Long?,val currency:String,val documentId:String?,val materialsUsed:String="")
@Dao interface CareDao{
 @Query("SELECT * FROM care_plans ORDER BY active DESC,dueDate,title") fun plans():Flow<List<CarePlan>>
 @Query("SELECT * FROM care_plans WHERE id=:id") suspend fun get(id:String):CarePlan?
 @Query("SELECT * FROM care_materials") fun materials():Flow<List<CareMaterial>>
 @Query("SELECT * FROM care_materials WHERE planId=:id") suspend fun materialsFor(id:String):List<CareMaterial>
 @Query("SELECT * FROM care_logs ORDER BY date DESC,id") fun logs():Flow<List<CareLog>>
 @Upsert suspend fun upsert(plan:CarePlan)
 @Transaction suspend fun save(plan:CarePlan){validateCarePlan(plan);upsert(plan)}
 @Upsert suspend fun upsertMaterial(material:CareMaterial)
 @Transaction suspend fun saveMaterial(material:CareMaterial){require(stockAmount(material.quantity).signum()>0);upsertMaterial(material)}
 @Query("DELETE FROM care_materials WHERE planId=:plan AND productId=:product") suspend fun removeMaterial(plan:String,product:String)
 @Query("DELETE FROM care_plans WHERE id=:id") suspend fun deletePlan(id:String)
 @Query("DELETE FROM care_logs WHERE id=:id") suspend fun deleteLog(id:String)
 @Insert suspend fun insertLog(log:CareLog)
}
fun validateCarePlan(p:CarePlan){
 require(p.title.isNotBlank())
 LocalDate.parse(p.dueDate)
 require(p.reminderDays in 0..3650)
 require(p.repeatDays==null||p.repeatDays in 1..36500)
 require(p.repeatMonths==null||p.repeatMonths in 1..1200)
 require(p.repeatDays==null||p.repeatMonths==null)
}
fun nextCareDate(completed:LocalDate,days:Int?,months:Int?):String? =
 when { days!=null->completed.plusDays(days.toLong()).toString();months!=null->completed.plusMonths(months.toLong()).toString();else->null }
suspend fun NestDatabase.completeCare(expected:CarePlan,log:CareLog,consume:Boolean,expectedMaterials:List<CareMaterial>)=withTransaction{
 val p=care().get(expected.id)?:error("Missing plan")
 require(p==expected&&p.active&&log.planId==p.id&&log.title==p.title&&log.assetId==p.assetId)
 val date=LocalDate.parse(log.date);require(!date.isAfter(LocalDate.now()))
 require(log.costMinor==null||log.costMinor>=0)
 require(java.util.Currency.getInstance(log.currency).defaultFractionDigits in 0..4)
 val materials=care().materialsFor(p.id).sortedBy{it.productId}
 require(materials==expectedMaterials.sortedBy{it.productId})
 val used=mutableListOf<String>()
 if(consume)for(m in materials){
  val product=stock().product(m.productId)?:error("Missing material")
  stock().consume(product.id,m.quantity,log.date)
  used.add(product.title+" · "+m.quantity+" "+product.unit)
 }
 care().insertLog(log.copy(materialsUsed=used.joinToString("\n")))
 val next=nextCareDate(date,p.repeatDays,p.repeatMonths)
 care().save(p.copy(dueDate=next?:p.dueDate,active=next!=null))
}
data class CareExpenseSource(val sourceKey:String,val date:String,val currency:String,val minor:Long)
fun careExpenseSources(logs:List<CareLog>,receipts:List<Receipt>):List<CareExpenseSource>{
 val byDoc=receipts.associateBy{it.documentId}
 return logs.sortedWith(compareBy({it.date},{it.id})).mapNotNull{l->
  val receipt=l.documentId?.let{byDoc[it]}
  if(receipt?.totalMinor!=null)CareExpenseSource("receipt:"+receipt.documentId,receipt.date.ifBlank{l.date},receipt.currency,receipt.totalMinor)
  else l.costMinor?.let{CareExpenseSource(l.documentId?.let{"receipt:"+it}?:"care-log:"+l.id,l.date,l.currency,it)}
 }.distinctBy{it.sourceKey}
}
suspend fun NestDatabase.addCareMaterialToShopping(planId:String,productId:String)=withTransaction{
 val m=care().materialsFor(planId).single{it.productId==productId}
 val p=stock().product(productId)?:error("Missing product")
 val needed=shortage(stockTotal(stock().lots(productId),productId),m.quantity)
 if(stockAmount(needed).signum()>0){
  val old=shopping().linked(productId)
  val q=if(old!=null&&!old.done&&old.quantity.isNotBlank())stockText(stockAmount(needed).max(stockAmount(old.quantity)))else needed
  if(old?.done==true)shopping().delete(old.id)
  shopping().save(ShoppingItem(old?.takeUnless{it.done}?.id?:UUID.randomUUID().toString(),p.title,q,p.unit,p.id,false,old?.listName.orEmpty()))
 }
}
