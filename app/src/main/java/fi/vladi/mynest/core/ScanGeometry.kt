package fi.vladi.mynest.core
import kotlin.math.hypot
import kotlin.math.roundToInt
data class ScanPoint(val x:Float,val y:Float)
val fullQuad=listOf(ScanPoint(0f,0f),ScanPoint(1f,0f),ScanPoint(1f,1f),ScanPoint(0f,1f))
fun validQuad(p:List<ScanPoint>):Boolean {
    if(p.size!=4||p.any{it.x !in 0f..1f||it.y !in 0f..1f})return false
    return p.indices.all{i->
        val a=p[i];val b=p[(i+1)%4];val c=p[(i+2)%4]
        (b.x-a.x)*(c.y-b.y)-(b.y-a.y)*(c.x-b.x)>0.005f
    }
}
fun rectifiedSize(p:List<ScanPoint>,width:Int,height:Int,maxSide:Int=2400):Pair<Int,Int>{
    require(validQuad(p)&&width>0&&height>0&&maxSide>0)
    fun distance(a:ScanPoint,b:ScanPoint)=hypot((a.x-b.x)*width,(a.y-b.y)*height)
    val w=maxOf(distance(p[0],p[1]),distance(p[3],p[2]))
    val h=maxOf(distance(p[0],p[3]),distance(p[1],p[2]))
    val scale=minOf(1f,maxSide/maxOf(w,h))
    return (w*scale).roundToInt().coerceAtLeast(1) to (h*scale).roundToInt().coerceAtLeast(1)
}
