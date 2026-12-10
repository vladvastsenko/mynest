package fi.vladi.mynest.data
import androidx.room.*
import fi.vladi.mynest.core.*
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.util.UUID
import java.math.BigDecimal
@Entity(tableName="stock_products",indices=[Index(value=["barcode"],unique=true)])
data class StockProduct(@PrimaryKey val id:String=UUID.randomUUID().toString(),val title:String,val category:String="",val location:String="",val unit:String="",val minimum:String="0",val barcode:String?=null)
@Entity(tableName="stock_batches",foreignKeys=[ForeignKey(entity=StockProduct::class,parentColumns=["id"],childColumns=["productId"],onDelete=ForeignKey.CASCADE)],indices=[Index("productId")])
data class StockBatch(@PrimaryKey val id:String=UUID.randomUUID().toString(),val productId:String,val received:String,val expires:String="",val quantity:String,val reminderDays:Int=3)
@Entity(tableName="stock_movements",foreignKeys=[ForeignKey(entity=StockProduct::class,parentColumns=["id"],childColumns=["productId"],onDelete=ForeignKey.CASCADE)],indices=[Index("productId")])
data class StockMovement(@PrimaryKey val id:String=UUID.randomUUID().toString(),val productId:String,val batchId:String,val date:String,val delta:String)
@Dao interface StockDao{
    @Query("SELECT * FROM stock_products ORDER BY title COLLATE NOCASE") fun products():Flow<List<StockProduct>>
    @Query("SELECT * FROM stock_batches") fun batches():Flow<List<StockBatch>>
    @Query("SELECT * FROM stock_movements ORDER BY date DESC,id") fun movements():Flow<List<StockMovement>>
    @Query("SELECT * FROM stock_batches WHERE productId=:id") suspend fun lots(id:String):List<StockBatch>
    @Query("SELECT * FROM stock_products WHERE barcode=:code") suspend fun byBarcode(code:String):StockProduct?
    @Query("SELECT * FROM stock_products WHERE id=:id") suspend fun product(id:String):StockProduct?
    @Upsert suspend fun upsertProduct(p:StockProduct)
    @Query("DELETE FROM stock_products WHERE id=:id") suspend fun deleteProduct(id:String)
    @Insert suspend fun insertBatch(b:StockBatch)
    @Update suspend fun updateBatch(b:StockBatch)
    @Insert suspend fun movement(m:StockMovement)
    @Transaction suspend fun saveProduct(p:StockProduct){
        require(p.title.isNotBlank()&&p.unit.isNotBlank())
        stockAmount(p.minimum)
        require(p.barcode==null||validStockBarcode(p.barcode).isNotBlank())
        val old=product(p.id)
        require(old==null||old.unit==p.unit||lots(p.id).isEmpty())
        upsertProduct(p)
    }
    @Transaction suspend fun receive(b:StockBatch){
        val q=stockAmount(b.quantity);require(q.signum()>0&&b.reminderDays in 0..3650)
        LocalDate.parse(b.received);parseIsoDate(b.expires)
        insertBatch(b.copy(quantity=stockText(q)))
        movement(StockMovement(productId=b.productId,batchId=b.id,date=b.received,delta=stockText(q)))
    }
    @Transaction suspend fun consume(id:String,quantity:String,date:String){
        LocalDate.parse(date)
        val batches=lots(id).filter{it.received<=date}
        val allocation=allocateStock(batches.map{StockLot(it.id,it.expires,it.received,it.quantity)},stockAmount(quantity))
        for((batchId,amount) in allocation){
            val b=batches.first{it.id==batchId};val q=stockAmount(amount)
            updateBatch(b.copy(quantity=stockText(stockAmount(b.quantity)-q)))
            movement(StockMovement(productId=id,batchId=batchId,date=date,delta=stockText(q.negate())))
        }
    }
}
fun stockTotal(batches:List<StockBatch>,id:String):BigDecimal=batches.filter{it.productId==id}.fold(BigDecimal.ZERO){s,b->s+stockAmount(b.quantity)}

fun lowStockIds(products:List<StockProduct>,batches:List<StockBatch>):Set<String> =
    products.filter{stockLow(stockTotal(batches,it.id),it.minimum)}.map{it.id}.toSet()
