package fi.vladi.mynest.data
import java.time.LocalDate

data class ExpenseOrigin(val key:String,val title:String,val module:String,val recordId:String)
data class ExpenseEntry(val key:String,val date:String,val currency:String,val minor:Long,val title:String,val documentId:String?=null,val module:String="",val recordId:String="",val category:String="other",val notes:String="",val sourceKeys:List<String> = listOf(key),val hidden:Boolean=false,val origins:List<ExpenseOrigin> = listOf(ExpenseOrigin(key,title,module,recordId)))
fun expenseEntries(receipts:List<Receipt>,vehicles:List<VehicleLog>,care:List<CareLog>,assets:List<Asset> = emptyList(),assetLinks:List<AssetDocument> = emptyList(),manual:List<ManualExpense> = emptyList(),labels:List<ExpenseLabel> = emptyList(),includeHidden:Boolean=false,stockImports:List<StockReceiptImport> = emptyList(),stockBatches:List<StockBatch> = emptyList(),shoppingItems:List<ShoppingItem> = emptyList()):List<ExpenseEntry>{
 val result=linkedMapOf<String,ExpenseEntry>()
 val byDoc=receipts.associateBy{it.documentId}
 val stockDocuments=stockImports.map{it.documentId}.toSet()
 val byLabel=labels.associateBy{it.sourceKey}
 val shoppingReceiptLinks=labels.filter{it.sourceKey.startsWith(SHOPPING_RECEIPT_PREFIX)&&it.receiptId!=null}.associate{it.sourceKey.removePrefix(SHOPPING_RECEIPT_PREFIX) to it.receiptId!!}
 val shoppingTitles=shoppingItems.associate{it.id to it.title}
 // A document cost explicitly included in expenses is also a reviewed total.
 val documentTotals=manual.filter{m->m.module=="documents"&&m.documentId!=null&&m.recordId==m.documentId&&m.minor>=0&&runCatching{validateExpenseCurrency(m.currency)}.isSuccess&&byLabel["manual:"+m.id]?.excluded!=true&&byLabel["receipt:"+m.documentId]?.excluded!=true&&byLabel["manual:"+m.id]?.receiptId.let{it==null||it==m.documentId}}.mapNotNull{it.documentId}.toSet()

 fun validDate(s:String)=runCatching{LocalDate.parse(s)}.isSuccess
 fun add(e:ExpenseEntry,sourceKey:String=e.key){
  if(e.minor<0||runCatching{validateExpenseCurrency(e.currency)}.isFailure)return
  val label=byLabel[sourceKey]
  val doc=label?.receiptId?:e.documentId
  val key=doc?.let{"receipt:"+it}?:e.key
  val canonical=byLabel[key]
  val excluded=label?.excluded==true||canonical?.excluded==true
  if(excluded&&!includeHidden)return
  val candidate=e.copy(key=key,documentId=doc,category=canonical?.category?.takeIf{it.isNotBlank()}?:label?.category?.takeIf{it.isNotBlank()}?:e.category,sourceKeys=listOf(sourceKey),hidden=excluded,origins=listOf(ExpenseOrigin(sourceKey,e.title,e.module,e.recordId)))
  val old=result[key]
  if(old==null){result[key]=candidate;return}
  // Confirmed receipt is inserted first and its amount is authoritative. A linked source
  // supplies context/category, not a second amount. Hidden candidates never replace visible ones.
  val preferred=if(old.hidden&&!candidate.hidden)candidate else old
  val category=canonical?.category?.takeIf{it.isNotBlank()}?:preferred.category.takeUnless{it=="documents"||it=="other"}?:candidate.category
  result[key]=preferred.copy(category=category,sourceKeys=(old.sourceKeys+candidate.sourceKeys).distinct(),hidden=old.hidden&&candidate.hidden,origins=(old.origins+candidate.origins).distinctBy{it.key})
 }
 receipts.sortedBy{it.documentId}.forEach{r->r.totalMinor?.let{add(ExpenseEntry("receipt:"+r.documentId,r.date,r.currency,it,r.merchant,r.documentId,"documents",r.documentId,if(r.documentId in stockDocuments)"supplies" else "documents"))}}
 vehicles.sortedWith(compareBy({it.date},{it.id})).forEach{v->
  val receipt=v.documentId?.let{byDoc[it]};(v.costMinor?:receipt?.totalMinor)?.let{add(ExpenseEntry("vehicle-log:"+v.id,v.date,v.currency,it,v.title,v.documentId,"transport",v.vehicleId,"transport",v.notes))}
 }
 care.sortedWith(compareBy({it.date},{it.id})).forEach{c->
  val receipt=c.documentId?.let{byDoc[it]};(c.costMinor?:receipt?.totalMinor)?.let{add(ExpenseEntry("care-log:"+c.id,c.date,c.currency,it,c.title,c.documentId,"care",c.planId.orEmpty(),"care",c.notes))}
 }
 assets.sortedBy{it.id}.forEach{a->if(validDate(a.purchased))a.priceMinor?.let{price->
  val possible=assetLinks.filter{it.assetId==a.id}.mapNotNull{byDoc[it.documentId]}.filter{it.date==a.purchased&&it.currency==a.currency&&it.totalMinor==price}.distinctBy{it.documentId}
  val match=possible.singleOrNull()?.documentId
  add(ExpenseEntry("asset:"+a.id,a.purchased,a.currency,price,a.title,match,"assets",a.id,"assets",a.notes))
 }}
 manual.sortedWith(compareBy<ManualExpense>({if(it.module=="documents"&&it.documentId in documentTotals)0 else 1},{it.id})).forEach{m->
  val source="manual:"+m.id
  val attached=shoppingReceiptLinks[m.recordId].takeIf{m.module=="shopping"&&m.id==recordCostId("shopping",m.recordId)}
  val confirmed=attached?.takeIf{doc->doc in documentTotals||byDoc[doc]?.let{r->r.totalMinor!=null&&r.totalMinor>=0&&runCatching{validateExpenseCurrency(r.currency)}.isSuccess&&byLabel["receipt:"+r.documentId]?.excluded!=true}==true}
  val explicit=byLabel[source]?.receiptId?:m.documentId
  add(ExpenseEntry(source,m.date,m.currency,m.minor,m.title,explicit?:confirmed,m.module,m.recordId,m.category,m.notes))
  // An unreviewed photo is a document attachment, not a financial total.
  // Distinct line-item amounts remain separate until a reviewed receipt is included.
  if(explicit==null&&confirmed==null&&attached!=null)result[source]?.let{result[source]=it.copy(documentId=attached)}
 }
 shoppingReceiptLinks.forEach{(itemId,doc)->
  val key="receipt:"+doc
  val e=result[key]?:return@forEach
  val title=shoppingTitles[itemId]?:manual.firstOrNull{it.module=="shopping"&&it.recordId==itemId}?.title?:return@forEach
  val origin=ExpenseOrigin(shoppingReceiptKey(itemId),title,"shopping",itemId)
  val category=byLabel[key]?.category?.takeIf{it.isNotBlank()}?:if(e.category=="documents"||e.category=="other")"shopping" else e.category
  result[key]=e.copy(category=category,origins=(e.origins+origin).distinctBy{it.key})
 }
 val productByBatch=stockBatches.associateBy{it.id}
 stockImports.forEach{imp->
  val key="receipt:"+imp.documentId;val e=result[key];val product=productByBatch[imp.batchId]?.productId
  if(e!=null&&product!=null){val origin=ExpenseOrigin("stock-import:"+imp.lineKey,e.title,"supplies",product);result[key]=e.copy(origins=(e.origins+origin).distinctBy{it.key})}
 }
 return result.values.sortedWith(compareByDescending<ExpenseEntry>{it.date}.thenBy{it.key})
}
