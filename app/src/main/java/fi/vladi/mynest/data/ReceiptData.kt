package fi.vladi.mynest.data
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName="receipts",foreignKeys=[ForeignKey(entity=NestDocument::class,parentColumns=["id"],childColumns=["documentId"],onDelete=ForeignKey.CASCADE)])
data class Receipt(@PrimaryKey val documentId:String,val merchant:String,val date:String,val currency:String,val totalMinor:Long?)
@Entity(tableName="receipt_lines",primaryKeys=["documentId","position"],foreignKeys=[ForeignKey(entity=Receipt::class,parentColumns=["documentId"],childColumns=["documentId"],onDelete=ForeignKey.CASCADE)])
data class ReceiptLine(val documentId:String,val position:Int,val name:String,val quantity:String,val unitMinor:Long?,val amountMinor:Long?)
data class ReceiptBundle(@Embedded val receipt:Receipt,@Relation(parentColumn="documentId",entityColumn="documentId")val lines:List<ReceiptLine>)
@Dao interface ReceiptDao {
    @Query("SELECT * FROM receipts") fun all():Flow<List<Receipt>>
    @Transaction @Query("SELECT * FROM receipts") fun bundles():Flow<List<ReceiptBundle>>
    @Transaction @Query("SELECT * FROM receipts WHERE documentId=:id") fun observe(id:String):Flow<ReceiptBundle?>
    @Transaction @Query("SELECT * FROM receipts WHERE documentId=:id") suspend fun get(id:String):ReceiptBundle?
    @Upsert suspend fun upsert(receipt:Receipt)
    @Query("DELETE FROM receipt_lines WHERE documentId=:id") suspend fun clearLines(id:String)
    @Insert suspend fun insertLines(lines:List<ReceiptLine>)
    @Transaction suspend fun save(receipt:Receipt,lines:List<ReceiptLine>){
        require(lines.all{it.documentId==receipt.documentId})
        upsert(receipt);clearLines(receipt.documentId);insertLines(lines)
    }
}
