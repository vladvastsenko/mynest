package fi.vladi.mynest.data
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import fi.vladi.mynest.core.stockAmount

// Rate from the recent observed consumption window; never infer consumption from purchases.
fun stockDepletionDays(productId:String,total:BigDecimal,moves:List<StockMovement>,today:LocalDate):Long?{
 if(total.signum()<=0)return 0
 val use=moves.filter{it.productId==productId}.mapNotNull{m->runCatching{
  val d=LocalDate.parse(m.date);val q=BigDecimal(m.delta)
  if(d in today.minusDays(89)..today&&q.signum()<0)d to q.negate() else null
 }.getOrNull()}
 if(use.map{it.first}.distinct().size<2)return null
 val span=ChronoUnit.DAYS.between(use.minOf{it.first},today)+1
 if(span<7)return null
 val qty=use.fold(BigDecimal.ZERO){a,b->a+b.second}
 val days=total.multiply(BigDecimal.valueOf(span)).divide(qty,0,RoundingMode.CEILING)
 return if(days>BigDecimal.valueOf(3650))null else days.toLong()
}
data class MonthlyForecast(val month:YearMonth,val currency:String,val categories:Map<String,BigInteger>,val historyMonths:Int){
 val total get()=categories.values.fold(BigInteger.ZERO,BigInteger::add)
}
// Only completed months with any recorded expenses count as observations. Scheduled categories
// use active payment schedules rather than historical charges, to avoid adding them twice.
fun monthlyForecast(entries:List<ExpenseEntry>,payments:List<HomePayment>,currency:String,today:LocalDate):MonthlyForecast{
 val next=YearMonth.from(today).plusMonths(1)
 val current=YearMonth.from(today)
 val history=entries.filter{!it.hidden&&it.currency==currency&&runCatching{YearMonth.parse(it.date.take(7)) in current.minusMonths(3)..current.minusMonths(1)}.getOrDefault(false)}
 val months=history.map{it.date.take(7)}.distinct().size
 val scheduled=setOf("utilities","subscriptions")
 val values=linkedMapOf<String,BigInteger>()
 if(months>0)history.filter{it.category !in scheduled&&it.origins.none{o->o.module in scheduled}}.groupBy{it.category}.forEach{(cat,rows)->
  values[cat]=expenseTotal(rows).divide(BigInteger.valueOf(months.toLong()))
 }
 for(p in payments.filter{it.active&&it.currency==currency}){
  var date=runCatching{LocalDate.parse(p.due)}.getOrNull()?:continue
  if(p.months>0&&YearMonth.from(date)<next){
   val gap=ChronoUnit.MONTHS.between(YearMonth.from(date),next)
   val step=(gap+p.months-1)/p.months
   val m=YearMonth.from(date).plusMonths(step*p.months)
   date=m.atDay(minOf(p.anchor,m.lengthOfMonth()))
  }
  if(YearMonth.from(date)==next)values[p.module]=(values[p.module]?:BigInteger.ZERO)+BigInteger.valueOf(p.minor)
 }
 return MonthlyForecast(next,currency,values.filterValues{it.signum()>0},months)
}
data class BasketEstimate(val currency:String,val total:BigInteger,val matched:Int,val items:Int)
// A receipt price is per recorded purchase unit, not per kg/litre. Only estimate
// rows with no physical unit; quantities must be explicit, positive and integral.
fun basketEstimate(items:List<ShoppingItem>,prices:List<PurchasePrice>,currency:String):BasketEstimate{
 val active=items.filterNot{it.done}
 val byName=prices.filter{it.currency==currency}.groupBy{purchaseKey(it.title)}
 var sum=BigInteger.ZERO;var matched=0
 for(item in active){
  if(item.unit.isNotBlank())continue
  val q=runCatching{stockAmount(item.quantity).toBigIntegerExact()}.getOrNull()?.takeIf{it.signum()>0}?:continue
  val price=byName[purchaseKey(item.title)]?.maxByOrNull{it.date}?:continue
  sum+=q*BigInteger.valueOf(price.minor);matched++
 }
 return BasketEstimate(currency,sum,matched,active.size)
}
fun latestPricesByStore(prices:List<PurchasePrice>,title:String,currency:String)=prices.filter{purchaseKey(it.title)==purchaseKey(title)&&it.currency==currency&&it.merchant.isNotBlank()}.groupBy{purchaseKey(it.merchant)}.mapNotNull{(_,rows)->rows.maxByOrNull{it.date}}.sortedBy{it.minor}
