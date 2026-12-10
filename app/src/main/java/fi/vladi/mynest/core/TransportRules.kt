package fi.vladi.mynest.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

val vehicleTypes=listOf("car","motorcycle","moped","electric","other")
val transportKinds=listOf("mileage","service","repair","oil","filter","belt","tyres","insurance","inspection","fuel","charge","other")
val serviceKinds=transportKinds.filterNot{it in listOf("mileage","fuel","charge")}
fun parseOdometer(raw:String):Long?=if(raw.isBlank())null else raw.trim().toLong().also{require(it in 0..100_000_000)}
fun odometerHint(text:String,label:String):String {
    val pattern=Regex("""^\s*(?:"""+listOf(label,"ODO","Odometer").filter{it.isNotBlank()}.distinct().joinToString("|"){Regex.escape(it)}+""")\s*[:=]?\s*([0-9]{1,8})\s*(?:km)?\s*$""",RegexOption.IGNORE_CASE)
    return text.lineSequence().mapNotNull{pattern.matchEntire(it)?.groupValues?.get(1)}.distinct().toList().singleOrNull().orEmpty()
}
fun nextServiceDate(completed:LocalDate,months:Int?):String=months?.let{require(it in 1..1200);completed.plusMonths(it.toLong()).toString()}.orEmpty()
fun nextServiceKm(completed:Long?,interval:Long?):Long?=if(completed!=null&&interval!=null){require(interval>0);Math.addExact(completed,interval)}else null
fun parseFuelVolume(raw:String):String {
    if(raw.isBlank())return ""
    val value=BigDecimal(raw.trim().replace(',','.'))
    require(value.signum()>0 && value.scale()<=3 && value<=BigDecimal("100000"))
    return value.stripTrailingZeros().toPlainString()
}
data class FuelReading(val km:Long?,val quantity:String,val full:Boolean)
fun consumptionPer100(readings:List<FuelReading>):BigDecimal? {
    var start:Long?=null
    var volume=BigDecimal.ZERO
    var distance=0L
    var total=BigDecimal.ZERO
    for(r in readings){
        val km=r.km
        if(start!=null && (km==null||km<start)){start=null;volume=BigDecimal.ZERO}
        if(start!=null)volume=volume.add(r.quantity.toBigDecimalOrNull()?:return null)
        if(r.full&&km!=null){
            val previous=start
            if(previous!=null&&km>previous){distance+=km-previous;total=total.add(volume)}
            start=km;volume=BigDecimal.ZERO
        }
    }
    return if(distance>0)total.multiply(BigDecimal(100)).divide(BigDecimal(distance),2,RoundingMode.HALF_UP)else null
}

/** A single number on a user-selected odometer photo is only a review candidate. */
fun odometerPhotoCandidate(text:String,label:String):String =
    odometerHint(text,label).ifBlank {
        Regex("""^\s*([0-9]{1,8})\s*(?:km)?\s*$""",RegexOption.IGNORE_CASE)
            .matchEntire(text)?.groupValues?.get(1).orEmpty()
    }
