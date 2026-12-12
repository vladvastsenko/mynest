package fi.vladi.mynest.data
import androidx.room.*
import fi.vladi.mynest.core.*
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.util.UUID
import java.math.BigDecimal

@Entity(tableName="shopping_items",indices=[Index(value=["productId"],unique=true)],foreignKeys=[ForeignKey(entity=StockProduct::class,parentColumns=["id"],childColumns=["productId"],onDelete=ForeignKey.SET_NULL)])
data class ShoppingItem(@PrimaryKey val id:String=UUID.randomUUID().toString(),val title:String,val quantity:String="",val unit:String="",val productId:String?=null,val done:Boolean=false,@ColumnInfo(defaultValue="''") val listName:String="")
@Entity(tableName="stock_receipt_imports",indices=[Index("documentId"),Index("documentHash")])
data class StockReceiptImport(@PrimaryKey val lineKey:String,val documentId:String,val position:Int,val batchId:String,val documentHash:String)
@Entity(tableName="confirmed_purchases")
data class ConfirmedPurchase(@PrimaryKey val id:String,val title:String,val date:String,val quantity:String,val unit:String)
@Dao interface ShoppingDao{
 @Query("SELECT * FROM confirmed_purchases ORDER BY date DESC,id") fun purchases():Flow<List<ConfirmedPurchase>>
 @Insert(onConflict=OnConflictStrategy.IGNORE) suspend fun insertPurchase(p:ConfirmedPurchase)
 @Query("DELETE FROM confirmed_purchases WHERE id=:id") suspend fun deletePurchase(id:String)
 @Query("SELECT * FROM shopping_items") suspend fun currentItems():List<ShoppingItem>
 @Query("SELECT * FROM shopping_items ORDER BY done,title COLLATE NOCASE") fun items():Flow<List<ShoppingItem>>
 @Query("SELECT * FROM shopping_items WHERE id=:id") suspend fun get(id:String):ShoppingItem?
 @Query("SELECT * FROM shopping_items WHERE productId=:id") suspend fun linked(id:String):ShoppingItem?
 @Query("SELECT * FROM stock_receipt_imports") fun imports():Flow<List<StockReceiptImport>>
 @Query("SELECT * FROM stock_receipt_imports WHERE documentId=:id") suspend fun imported(id:String):List<StockReceiptImport>
 @Upsert suspend fun save(item:ShoppingItem)
 @Query("DELETE FROM shopping_items WHERE id=:id") suspend fun delete(id:String)
 @Query("SELECT COUNT(*) FROM stock_receipt_imports WHERE documentHash=:hash") suspend fun countHash(hash:String):Int
 @Insert suspend fun markImport(record:StockReceiptImport)
}
fun shortage(total:BigDecimal,minimum:String):String=stockText((stockAmount(minimum)-total).max(BigDecimal.ZERO))
fun receiptLineKey(line:ReceiptLine):String {
 // Position alone is unsafe after a receipt is edited/reordered. An entire receipt is imported once.
 return line.documentId+":"+line.position
}
suspend fun NestDatabase.addShortage(productId:String)=withTransaction {
 val p=stock().product(productId)?:error("Missing product")
 val total=stockTotal(stock().lots(productId),productId)
 val q=shortage(total,p.minimum)
 if(stockAmount(q).signum()>0){
  val old=shopping().linked(productId)
  val target=if(old!=null&&!old.done&&old.quantity.isNotBlank())stockText(stockAmount(q).max(stockAmount(old.quantity)))else q
  if(old?.done==true)shopping().delete(old.id)
  shopping().save(ShoppingItem(old?.takeUnless{it.done}?.id?:UUID.randomUUID().toString(),p.title,target,p.unit,p.id,false,old?.listName.orEmpty()))
 }
}
data class ReceiptStockChoice(val position:Int,val productId:String,val quantity:String,val expiry:String,val newProduct:StockProduct?=null)
suspend fun NestDatabase.importReceiptStock(expected:ReceiptBundle,choices:List<ReceiptStockChoice>)=withTransaction{
 val documentId=expected.receipt.documentId
 require(choices.isNotEmpty()&&choices.map{it.position}.distinct().size==choices.size)
 val doc=inventory().document(documentId)?:error("Missing document")
 require(shopping().imported(documentId).isEmpty()&&shopping().countHash(doc.sha256)==0) // Prevent replay, including reimport of the same original file.
 val bundle=receipts().get(documentId)?:error("Missing receipt")
 require(bundle.receipt==expected.receipt&&bundle.lines.sortedBy{it.position}==expected.lines.sortedBy{it.position})
 val received=LocalDate.parse(bundle.receipt.date).toString()
 for(choice in choices){
  val line=bundle.lines.single{it.position==choice.position}
  choice.newProduct?.let{p->require(p.id==choice.productId&&stock().product(p.id)==null);stock().saveProduct(p)}
  val product=stock().product(choice.productId)?:error("Missing product")
  val batch=StockBatch(productId=choice.productId,received=received,expires=parseIsoDate(choice.expiry)?.toString().orEmpty(),quantity=stockText(stockAmount(choice.quantity)))
  stock().receive(batch)
  shopping().markImport(StockReceiptImport(receiptLineKey(line),documentId,line.position,batch.id,doc.sha256))
  reduceShopping(product.id,stockAmount(batch.quantity))
 }
}

fun shoppingAfterReceipt(item:ShoppingItem,received:BigDecimal):ShoppingItem{
 require(received.signum()>0)
 if(item.done||item.quantity.isBlank())return item
 val remaining=(stockAmount(item.quantity)-received).max(BigDecimal.ZERO)
 return if(remaining.signum()==0)item.copy(done=true)else item.copy(quantity=stockText(remaining))
}
private suspend fun NestDatabase.reduceShopping(productId:String,received:BigDecimal){
 val item=shopping().linked(productId)?:return
 val product=stock().product(productId)?:error("Missing product")
 require(item.unit==product.unit)
 val updated=shoppingAfterReceipt(item,received)
 if(updated!=item)shopping().save(updated)
}
suspend fun NestDatabase.receivePurchase(expected:ShoppingItem,quantity:String,expiry:String)=withTransaction{
 val item=shopping().get(expected.id)?:error("Missing purchase")
 require(item==expected&&!item.done&&item.productId!=null)
 val p=stock().product(item.productId)?:error("Missing product")
 require(item.unit==p.unit)
 val q=stockAmount(quantity);require(q.signum()>0)
 stock().receive(StockBatch(productId=p.id,received=LocalDate.now().toString(),expires=parseIsoDate(expiry)?.toString().orEmpty(),quantity=stockText(q)))
 reduceShopping(p.id,q)
}

suspend fun NestDatabase.confirmUnlinkedPurchase(expected:ShoppingItem)=withTransaction{
 val item=shopping().get(expected.id)?:error("Missing item")
 require(item==expected&&item.productId==null&&!item.done)
 shopping().insertPurchase(ConfirmedPurchase(item.id,item.title,LocalDate.now().toString(),item.quantity,item.unit))
 shopping().save(item.copy(done=true))
}
suspend fun NestDatabase.addSmartPurchases(suggestions:List<ShoppingSuggestion>,listName:String)=withTransaction{
 val dao=shopping()
 for(s in suggestions){
  val p=s.productId?.let{stock().product(it)}
  if(s.productId!=null&&p==null)continue
  val old=dao.currentItems()
  val active=old.any{!it.done&&(if(p!=null)it.productId==p.id||it.productId==null&&purchaseKey(it.title)==purchaseKey(p.title) else purchaseKey(it.title)==purchaseKey(s.title))}
  if(active)continue
  val prior=p?.let{dao.linked(it.id)}
  if(prior?.done==true)dao.delete(prior.id)
  dao.save(ShoppingItem(prior?.takeUnless{it.done}?.id?:UUID.randomUUID().toString(),p?.title?:s.title,s.quantity,p?.unit?:s.unit,p?.id,false,listName))
 }
}
