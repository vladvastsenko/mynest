package fi.vladi.mynest.data
import androidx.room.*
import fi.vladi.mynest.core.*
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.util.UUID

@Entity(tableName="vehicles")
data class Vehicle(@PrimaryKey val id:String=UUID.randomUUID().toString(),val title:String,val type:String="car",val make:String="",val model:String="",val year:Int?=null,val vin:String="",val registration:String="",val notes:String="")
@Entity(tableName="vehicle_logs",foreignKeys=[ForeignKey(entity=Vehicle::class,parentColumns=["id"],childColumns=["vehicleId"],onDelete=ForeignKey.CASCADE),ForeignKey(entity=NestDocument::class,parentColumns=["id"],childColumns=["documentId"],onDelete=ForeignKey.SET_NULL)],indices=[Index("vehicleId"),Index("documentId")])
data class VehicleLog(@PrimaryKey val id:String=UUID.randomUUID().toString(),val vehicleId:String,val kind:String,val date:String,val km:Long?,val title:String,val notes:String="",val quantity:String="",val full:Boolean=false,val costMinor:Long?=null,val currency:String="EUR",val documentId:String?=null)
@Entity(tableName="vehicle_plans",foreignKeys=[ForeignKey(entity=Vehicle::class,parentColumns=["id"],childColumns=["vehicleId"],onDelete=ForeignKey.CASCADE)],indices=[Index("vehicleId")])
data class VehiclePlan(@PrimaryKey val id:String=UUID.randomUUID().toString(),val vehicleId:String,val kind:String,val title:String,val dueDate:String="",val dueKm:Long?=null,val repeatMonths:Int?=null,val repeatKm:Long?=null,val reminderDays:Int=7,val notes:String="")
@Entity(tableName="vehicle_documents",primaryKeys=["vehicleId","documentId"],foreignKeys=[ForeignKey(entity=Vehicle::class,parentColumns=["id"],childColumns=["vehicleId"],onDelete=ForeignKey.CASCADE),ForeignKey(entity=NestDocument::class,parentColumns=["id"],childColumns=["documentId"],onDelete=ForeignKey.CASCADE)],indices=[Index("documentId")])
data class VehicleDocument(val vehicleId:String,val documentId:String)

@Dao interface TransportDao {
    @Query("SELECT * FROM vehicles ORDER BY title COLLATE NOCASE") fun vehicles():Flow<List<Vehicle>>
    @Query("SELECT * FROM vehicle_logs ORDER BY date, id") fun logs():Flow<List<VehicleLog>>
    @Query("SELECT * FROM vehicle_plans ORDER BY dueDate, id") fun plans():Flow<List<VehiclePlan>>
    @Query("SELECT * FROM vehicle_documents") fun links():Flow<List<VehicleDocument>>
    @Upsert suspend fun saveVehicle(v:Vehicle)
    @Query("DELETE FROM vehicles WHERE id=:id") suspend fun deleteVehicle(id:String)
    @Upsert suspend fun saveLog(log:VehicleLog)
    @Query("DELETE FROM vehicle_logs WHERE id=:id") suspend fun deleteLog(id:String)
    @Upsert suspend fun savePlan(plan:VehiclePlan)
    @Query("DELETE FROM vehicle_plans WHERE id=:id") suspend fun deletePlan(id:String)
    @Insert(onConflict=OnConflictStrategy.IGNORE) suspend fun link(link:VehicleDocument)
    @Query("DELETE FROM vehicle_documents WHERE vehicleId=:vehicle AND documentId=:document") suspend fun unlink(vehicle:String,document:String)
    @Transaction suspend fun complete(plan:VehiclePlan,log:VehicleLog){
        require(log.vehicleId==plan.vehicleId&&log.kind==plan.kind)
        require(plan.repeatKm==null||log.km!=null)
        val nextDate=nextServiceDate(LocalDate.parse(log.date),plan.repeatMonths)
        val nextKm=nextServiceKm(log.km,plan.repeatKm)
        saveLog(log)
        if(nextDate.isBlank()&&nextKm==null)deletePlan(plan.id)
        else savePlan(plan.copy(dueDate=nextDate,dueKm=nextKm))
    }
}
// The future expense module consumes these stable source IDs, not copied expense rows.
// A receipt is the authoritative monetary source when one is linked.
data class TransportExpenseSource(val sourceKey:String,val date:String,val currency:String,val minor:Long,val vehicleId:String)
fun transportExpenseSources(logs:List<VehicleLog>,receipts:List<Receipt>):List<TransportExpenseSource>{
    val byDoc=receipts.associateBy{it.documentId}
    return logs.mapNotNull{l->
        val receipt=l.documentId?.let{byDoc[it]}
        if(receipt!=null)receipt.totalMinor?.let{TransportExpenseSource("receipt:"+receipt.documentId,receipt.date,receipt.currency,it,l.vehicleId)}
        else l.costMinor?.let{TransportExpenseSource("vehicle-log:"+l.id,l.date,l.currency,it,l.vehicleId)}
    }.distinctBy{it.sourceKey}
}
fun mileageCrossing(plan:VehiclePlan,logs:List<VehicleLog>):String? =
    plan.dueKm?.let{target->logs.filter{it.vehicleId==plan.vehicleId&&(it.km?:-1)>=target}.minOfOrNull{it.date}}
