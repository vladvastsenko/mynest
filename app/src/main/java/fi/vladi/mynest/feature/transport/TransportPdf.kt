package fi.vladi.mynest.feature.transport
import android.content.Context
import android.net.Uri
import android.graphics.pdf.PdfDocument
import android.text.TextPaint
import android.text.StaticLayout
import android.text.Layout
import fi.vladi.mynest.R
import fi.vladi.mynest.core.formatMoneyMinor
import fi.vladi.mynest.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun exportVehicle(context:Context,v:Vehicle,logs:List<VehicleLog>,plans:List<VehiclePlan>,docs:List<NestDocument>,uri:Uri,receipts:List<Receipt>)=withContext(Dispatchers.IO){
    val lines=mutableListOf("MyNest — "+context.getString(R.string.transport),v.title,context.getString(typeLabels.getValue(v.type)),listOf(v.make,v.model,v.year?.toString().orEmpty(),v.registration,v.vin,v.notes).filter{it.isNotBlank()}.joinToString(" · "),context.getString(R.string.v_plans))
    plans.forEach{p->lines.add(listOf(p.title,p.dueDate,p.dueKm?.let{"$it km"}.orEmpty(),p.notes).filter{it.isNotBlank()}.joinToString(" · "))}
    lines.add(context.getString(R.string.v_history))
    logs.forEach{l->lines.add(listOf(l.date,context.getString(kindLabels.getValue(l.kind)),l.title,l.km?.let{"$it km"}.orEmpty(),l.quantity.takeIf{it.isNotBlank()}?.let{it+if(l.kind=="charge")" kWh" else " L"}.orEmpty(),formatMoneyMinor(l.costMinor,l.currency).takeIf{it.isNotBlank()}?.let{it+" "+l.currency}.orEmpty(),l.notes).filter{it.isNotBlank()}.joinToString(" · "))}
    lines.add(context.getString(R.string.v_statistics))
    transportExpenseSources(logs,receipts).groupBy{it.currency}.forEach{(cur,values)->
        val minor=values.fold(java.math.BigInteger.ZERO){s,v->s+java.math.BigInteger.valueOf(v.minor)}
        lines.add(context.getString(R.string.expenses)+": "+java.math.BigDecimal(minor,java.util.Currency.getInstance(cur).defaultFractionDigits).toPlainString()+" "+cur)
    }
    lines.add(context.getString(R.string.documents));lines.addAll(docs.map{it.title})
    val pdf=PdfDocument();var page:PdfDocument.Page?=null
    try{
        val paint=TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply{textSize=12f;color=android.graphics.Color.BLACK}
        var y=40f;var count=0
        fun next(){page?.let{pdf.finishPage(it)};page=null;count++;page=pdf.startPage(PdfDocument.PageInfo.Builder(595,842,count).create());y=40f;page!!.canvas.drawText(count.toString(),535f,815f,paint)}
        next()
        for(text in lines.filter{it.isNotBlank()}){
            val layout=StaticLayout.Builder.obtain(text,0,text.length,paint,515).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
            var start=0
            while(start<layout.lineCount){
                if(y+layout.getLineBottom(start)-layout.getLineTop(start)>790f)next()
                var end=start
                val top=layout.getLineTop(start)
                while(end<layout.lineCount&&y+layout.getLineTop(end+1)-top<=790f)end++
                check(end>start)
                val height=layout.getLineTop(end)-top
                val canvas=page!!.canvas;canvas.save();canvas.clipRect(40f,y,555f,y+height);canvas.translate(40f,y-top);layout.draw(canvas);canvas.restore();y+=height+5;start=end
            }
        }
        page?.let{pdf.finishPage(it)};page=null
        context.contentResolver.openOutputStream(uri,"wt")?.use{pdf.writeTo(it)}?:error("No output")
    }finally{try{page?.let{pdf.finishPage(it)}}finally{pdf.close()}}
}
