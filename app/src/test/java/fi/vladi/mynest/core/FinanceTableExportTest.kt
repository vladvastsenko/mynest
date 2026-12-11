package fi.vladi.mynest.core
import fi.vladi.mynest.feature.care.*
import org.junit.Test
import org.junit.Assert.*
import java.io.ByteArrayOutputStream
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
class FinanceTableExportTest{
 @Test fun csvEscapesFormulaAndQuotes(){assertEquals("\"'=2+2\"",csvCell("=2+2"));assertEquals("\"a\"\"b\"",csvCell("a\"b"))}
 @Test fun xlsxUsesInlineTextAndNumericAmount(){
  val out=ByteArrayOutputStream()
  writeFinanceTable(out,List(6){"header"},listOf(listOf("2026-12-01","=1+1","a","12.34","EUR","a&b")),true)
  val parts=mutableMapOf<String,String>()
  ZipInputStream(ByteArrayInputStream(out.toByteArray())).use{z->while(true){val e=z.nextEntry?:break;parts[e.name]=z.readBytes().toString(Charsets.UTF_8);z.closeEntry()}}
  val sheet=parts.getValue("xl/worksheets/sheet1.xml")
  assertTrue(sheet.contains("t=\"inlineStr\""));assertTrue(sheet.contains("<v>12.34</v>"));assertTrue(sheet.contains("a&amp;b"));assertFalse(sheet.contains("<f>"))
 }
}
