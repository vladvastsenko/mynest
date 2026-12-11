package fi.vladi.mynest.data

import fi.vladi.mynest.core.*
import java.math.BigDecimal
import java.math.BigInteger
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.util.Locale

fun purchaseKey(title:String)=title.trim().replace(Regex("\\s+")," ").lowercase(Locale.ROOT)
data class ShoppingSuggestion(val key:String,val title:String,val productId:String?,val quantity:String,val unit:String,val days:Long?,val last:LocalDate?,val low:Boolean,val due:Boolean)
private data class Observation(val key:String,val title:String,val date:LocalDate,val quantity:BigDecimal?,val unit:String)
fun shoppingSuggestions(products:List<StockProduct>,batches:List<StockBatch>,moves:List<StockMovement>,receipts:List<ReceiptBundle>,manual:List<ConfirmedPurchase>,imports:List<StockReceiptImport>,items:List<ShoppingItem>,today:LocalDate):List<ShoppingSuggestion>{
 val productById=products.associateBy{it.id}
 val batchById=batches.associateBy{it.id}
 val imported=imports.associateBy{it.documentId to it.position}
 val byName=products.groupBy{purchaseKey(it.title)}
 val observations=mutableListOf<Observation>()
 fun date(raw:String)=runCatching{LocalDate.parse(raw)}.getOrNull()?.takeIf{it<=today&&it>=today.minusDays(365)}
 fun add(title:String,rawDate:String,p:StockProduct?,quantity:BigDecimal?,unit:String){
  val d=date(rawDate)?:return
  if(title.isBlank())return
  observations.add(Observation(p?.let{"p:"+it.id}?:("n:"+purchaseKey(title)),p?.title?:title,d,quantity?.takeIf{it.signum()>0},unit))
 }
 for(m in moves){
  val p=productById[m.productId]?:continue
  val q=runCatching{stockAmount(m.delta)}.getOrNull()?.takeIf{it.signum()>0}?:continue
  add(p.title,m.date,p,q,p.unit)
 }
 for(b in receipts){
  for(l in b.lines){
   if(l.amountMinor!=null&&l.amountMinor<0)continue
   val p=imported[b.receipt.documentId to l.position]?.let{batchById[it.batchId]}?.let{productById[it.productId]}?:byName[purchaseKey(l.name)]?.singleOrNull()
   // Receipt units are not normalized. Use only dates here, not a guessed stock quantity.
   add(l.name,b.receipt.date,p,null,"")
  }
 }
 for(m in manual){
  val p=byName[purchaseKey(m.title)]?.singleOrNull()
  val q=runCatching{stockAmount(m.quantity)}.getOrNull()
  add(m.title,m.date,p,q?.takeIf{p==null||m.unit==p.unit},m.unit)
 }
 val groups=observations.groupBy{it.key}
 val keys=(groups.keys+products.map{"p:"+it.id}).distinct()
 return keys.mapNotNull{key->
  val p=if(key.startsWith("p:"))productById[key.removePrefix("p:")] else null
  val records=groups[key].orEmpty()
  val title=p?.title?:records.lastOrNull()?.title?:return@mapNotNull null
  if(items.any{!it.done&&(it.productId!=null&&it.productId==p?.id||purchaseKey(it.title)==purchaseKey(title))})return@mapNotNull null
  val dates=records.map{it.date}.distinct().sorted()
  val gaps=dates.zipWithNext{a,b->ChronoUnit.DAYS.between(a,b)}.sorted()
  val interval=if(gaps.size>=2)gaps[gaps.size/2].coerceAtLeast(1)else null
  val last=dates.lastOrNull()
  val due=interval!=null&&last!=null&&today>=last.plusDays(interval)
  val low=p!=null&&stockLow(stockTotal(batches,p.id),p.minimum)
  if(!low&&interval==null)return@mapNotNull null
  val unit=p?.unit?:records.filter{it.quantity!=null}.map{it.unit}.distinct().singleOrNull().orEmpty()
  val qty=records.filter{it.quantity!=null&&it.unit==unit}.sortedByDescending{it.date}.firstOrNull()?.quantity
  val shortage=if(low&&p!=null)stockAmount(shortage(stockTotal(batches,p.id),p.minimum))else BigDecimal.ZERO
  val q=(qty?:BigDecimal.ZERO).max(shortage)
  ShoppingSuggestion(key,title,p?.id,if(q.signum()>0)stockText(q)else "",unit,interval,last,low,due)
 }.sortedWith(compareByDescending<ShoppingSuggestion>{it.low}.thenByDescending{it.due}.thenBy{purchaseKey(it.title)})
}
data class ReceiptMonth(val month:String,val currency:String,val count:Int,val total:BigInteger)
fun purchaseMonths(receipts:List<ReceiptBundle>,currency:String,end:YearMonth)=
 (5L downTo 0L).map{offset->
  val month=end.minusMonths(offset).toString()
  val rows=receipts.map{it.receipt}.filter{it.currency==currency&&it.date.startsWith(month+"-")&&it.totalMinor!=null}
  ReceiptMonth(month,currency,rows.size,rows.fold(BigInteger.ZERO){a,b->a+BigInteger.valueOf(b.totalMinor!!)})
 }
data class PurchasePrice(val title:String,val merchant:String,val date:String,val currency:String,val minor:Long)
fun purchasePrices(receipts:List<ReceiptBundle>):List<PurchasePrice> =
 receipts.flatMap{b->b.lines.mapNotNull{l->l.unitMinor?.takeIf{it>=0&&l.name.isNotBlank()}?.let{PurchasePrice(l.name,b.receipt.merchant,b.receipt.date,b.receipt.currency,it)}}}.sortedByDescending{it.date}

/** Signed receipt lines plus residual reconcile exactly to known receipt totals, per currency. */
fun purchaseCategoryTotals(receipts:List<ReceiptBundle>,currency:String,month:String,preferences:List<ShoppingPreference>,products:List<StockProduct>,batches:List<StockBatch>,imports:List<StockReceiptImport>):List<Pair<String,BigInteger>>{
 val prefs=preferences.associateBy{it.id}
 val byName=products.groupBy{purchaseKey(it.title)}
 val byProduct=products.associateBy{it.id}
 val byBatch=batches.associateBy{it.id}
 val imported=imports.associateBy{it.documentId to it.position}
 val totals=linkedMapOf<String,BigInteger>()
 fun add(key:String,value:BigInteger){totals[key]=(totals[key]?:BigInteger.ZERO)+value}
 receipts.filter{it.receipt.currency==currency&&it.receipt.date.startsWith(month+"-")&&it.receipt.totalMinor!=null}.forEach{b->
  var sum=BigInteger.ZERO
  b.lines.forEach{line->
   val amount=line.amountMinor?:return@forEach
   val p=imported[b.receipt.documentId to line.position]?.let{byBatch[it.batchId]}?.let{byProduct[it.productId]}?:byName[purchaseKey(line.name)]?.singleOrNull()
   val category=prefs[purchaseKey(line.name)]?.category?.trim()?.takeIf{it.isNotBlank()}?:p?.let{prefs[purchaseKey(it.title)]?.category?.trim()?.takeIf{c->c.isNotBlank()}?:it.category.trim()}.orEmpty()
   val n=BigInteger.valueOf(amount)
   sum+=n;add(category,n)
  }
  val residual=BigInteger.valueOf(b.receipt.totalMinor!!)-sum
  if(residual.signum()!=0)add("",residual)
 }
 return totals.entries.filter{it.value.signum()!=0}.map{it.key to it.value}.sortedByDescending{it.second}
}
fun favoriteSuggestions(preferences:List<ShoppingPreference>,products:List<StockProduct>,items:List<ShoppingItem>):List<ShoppingSuggestion>{
 val grouped=products.groupBy{purchaseKey(it.title)}
 return preferences.filter{it.favorite}.mapNotNull{f->
  val p=grouped[f.id]?.singleOrNull()
  if(items.any{!it.done&&(purchaseKey(it.title)==f.id||p!=null&&it.productId==p.id)})return@mapNotNull null
  ShoppingSuggestion("f:"+f.id,p?.title?:f.title,p?.id,if(p==null||p.unit==f.unit)f.quantity else "",p?.unit?:f.unit,null,null,false,false)
 }.sortedBy{purchaseKey(it.title)}
}
