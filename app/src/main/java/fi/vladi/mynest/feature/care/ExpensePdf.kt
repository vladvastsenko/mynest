package fi.vladi.mynest.feature.care
import android.content.Context
import android.net.Uri
import android.graphics.pdf.PdfDocument
import android.graphics.Paint
import android.graphics.Color
import android.text.TextPaint
import android.text.StaticLayout
import android.text.Layout
import fi.vladi.mynest.R
import fi.vladi.mynest.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.math.BigInteger

internal suspend fun exportExpenses(context:Context,uri:Uri,entries:List<ExpenseEntry>,budgets:List<ExpenseBudget>,all:List<ExpenseEntry>,filter:ExpenseFilter)=withContext(Dispatchers.IO){
 val lines=mutableListOf("MyNest — "+context.getString(R.string.expenses),listOf(filter.month,filter.currency,filter.category.takeIf{it.isNotBlank()}?.let{categoryName(context,it)}.orEmpty(),filter.query).filter{it.isNotBlank()}.joinToString(" · "),context.getString(R.string.receipt_total))
 entries.groupBy{it.currency}.toSortedMap().forEach{(cur,rows)->lines.add(moneyText(expenseTotal(rows),cur))}
 lines.add(context.getString(R.string.v_statistics))
 entries.map{it.currency}.distinct().sorted().forEach{cur->
  lines.add(cur+" — "+context.getString(R.string.item_category))
  categorySeries(entries,cur).forEach{(cat,minor)->lines.add(categoryName(context,cat)+": "+moneyText(minor,cur))}
  lines.add(cur+" — "+context.getString(R.string.f_month))
  entries.filter{it.currency==cur}.groupBy{it.date.take(7).ifBlank{"—"}}.toSortedMap().forEach{(m,rows)->lines.add(m+": "+moneyText(expenseTotal(rows),cur))}
 }
 lines.add(context.getString(R.string.f_budget))
 budgets.forEach{b->val spent=budgetSpent(b,all);val limit=BigInteger.valueOf(b.limitMinor);lines.add(b.month+" · "+categoryName(context,b.category)+" · "+moneyText(spent,b.currency)+" / "+moneyText(limit,b.currency))}
 lines.add(context.getString(R.string.v_history))
 entries.forEach{e->lines.add(listOf(e.date,e.title,categoryName(context,e.category),moneyText(BigInteger.valueOf(e.minor),e.currency),e.notes).filter{it.isNotBlank()}.joinToString(" · "))}
 val pdf=PdfDocument();var page:PdfDocument.Page?=null
 try{
  val paint=TextPaint(Paint.ANTI_ALIAS_FLAG).apply{textSize=12f;color=Color.BLACK}
  var y=40f;var count=0
  fun next(){page?.let{pdf.finishPage(it)};page=null;count++;page=pdf.startPage(PdfDocument.PageInfo.Builder(595,842,count).create());y=40f;page!!.canvas.drawText(count.toString(),535f,815f,paint)}
  next()
  for(text in lines.filter{it.isNotBlank()}){
   val layout=StaticLayout.Builder.obtain(text,0,text.length,paint,515).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
   var start=0
   while(start<layout.lineCount){
    if(y+layout.getLineBottom(start)-layout.getLineTop(start)>790f)next()
    var end=start;val top=layout.getLineTop(start)
    while(end<layout.lineCount&&y+layout.getLineTop(end+1)-top<=790f)end++
    check(end>start);val height=layout.getLineTop(end)-top
    val canvas=page!!.canvas;canvas.save();canvas.clipRect(40f,y,555f,y+height);canvas.translate(40f,y-top);layout.draw(canvas);canvas.restore();y+=height+5;start=end
   }
  }
  page?.let{pdf.finishPage(it)};page=null
  context.contentResolver.openOutputStream(uri,"wt")?.use{pdf.writeTo(it)}?:error("No output")
 }finally{try{page?.let{pdf.finishPage(it)}}finally{pdf.close()}}
}
