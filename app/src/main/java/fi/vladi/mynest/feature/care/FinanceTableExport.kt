package fi.vladi.mynest.feature.care
import android.content.Context
import android.net.Uri
import fi.vladi.mynest.R
import fi.vladi.mynest.data.ExpenseEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.math.BigDecimal
import java.util.Currency
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal fun csvCell(value:String):String{
 // Protect spreadsheet readers against formula injection from user-entered text.
 val safe=if(value.trimStart().firstOrNull() in listOf('=','+','-','@','\t','\r','\n'))"'"+value else value
 return "\""+safe.replace("\"","\"\"")+"\""
}
internal fun xmlCell(value:String):String=value.filter{it=='\t'||it=='\r'||it=='\n'||it.code>=32&&it.code!=0xfffe&&it.code!=0xffff}.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;")
internal fun writeFinanceTable(out:OutputStream,headers:List<String>,rows:List<List<String>>,xlsx:Boolean){
 require(headers.size==6&&rows.all{it.size==6})
 if(!xlsx){
  out.write(byteArrayOf(0xef.toByte(),0xbb.toByte(),0xbf.toByte()))
  out.bufferedWriter(Charsets.UTF_8).use{w->(listOf(headers)+rows).forEach{row->w.append(row.joinToString(","){csvCell(it)}).append("\r\n")}}
  return
 }
 ZipOutputStream(out).use{zip->
  fun put(name:String,body:String){zip.putNextEntry(ZipEntry(name));zip.write(body.toByteArray(Charsets.UTF_8));zip.closeEntry()}
  put("[Content_Types].xml","""<?xml version="1.0" encoding="UTF-8"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/></Types>""")
  put("_rels/.rels","""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
  put("xl/workbook.xml","""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Expenses" sheetId="1" r:id="rId1"/></sheets></workbook>""")
  put("xl/_rels/workbook.xml.rels","""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>""")
  zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
  fun write(s:String)=zip.write(s.toByteArray(Charsets.UTF_8))
  write("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
  (listOf(headers)+rows).forEachIndexed{i,row->
   val r=i+1;write("<row r=\"$r\">")
   row.forEachIndexed{j,value->
    val ref="${('A'+j)}$r"
    if(i>0&&j==3&&value.toBigDecimalOrNull()!=null)write("<c r=\"$ref\"><v>${value.toBigDecimal().toPlainString()}</v></c>")
    else write("<c r=\"$ref\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${xmlCell(value)}</t></is></c>")
   }
   write("</row>")
  }
  write("</sheetData></worksheet>");zip.closeEntry()
 }
}
internal suspend fun exportFinanceTable(context:Context,uri:Uri,entries:List<ExpenseEntry>,xlsx:Boolean)=withContext(Dispatchers.IO){
 val headers=listOf(R.string.event_date,R.string.item_title,R.string.item_category,R.string.price,R.string.currency,R.string.notes).map(context::getString)
 val rows=entries.filterNot{it.hidden}.map{e->listOf(e.date,e.title,categoryName(context,e.category),BigDecimal.valueOf(e.minor,Currency.getInstance(e.currency).defaultFractionDigits).toPlainString(),e.currency,e.notes)}
 val out=context.contentResolver.openOutputStream(uri,"wt")?:error("Output unavailable")
 out.use{writeFinanceTable(it,headers,rows,xlsx)}
}
