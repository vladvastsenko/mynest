package fi.vladi.mynest.core
import java.math.BigDecimal
import java.time.LocalDate
fun stockAmount(raw:String):BigDecimal=BigDecimal(raw.trim().replace(',','.')).also{require(it.signum()>=0&&it.scale()<=6&&it.precision()<=15)}
fun stockText(value:BigDecimal):String=value.stripTrailingZeros().toPlainString()
fun validStockBarcode(raw:String):String=raw.trim().also{require(it.length<=128&&it.none{c->c.isISOControl()})}
data class StockLot(val id:String,val expires:String,val received:String,val quantity:String)
fun allocateStock(lots:List<StockLot>,amount:BigDecimal):List<Pair<String,String>>{
    require(amount.signum()>0)
    var left=amount
    val result=mutableListOf<Pair<String,String>>()
    for(lot in lots.sortedWith(compareBy<StockLot>{it.expires.ifBlank{"9999-12-31"}}.thenBy{it.received}.thenBy{it.id})){
        val available=stockAmount(lot.quantity)
        val take=available.min(left)
        if(take.signum()>0)result.add(lot.id to stockText(take))
        left=left.subtract(take)
        if(left.signum()==0)break
    }
    require(left.signum()==0)
    return result
}
fun stockLow(total:BigDecimal,minimum:String)=total<stockAmount(minimum)
