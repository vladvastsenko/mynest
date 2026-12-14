package fi.vladi.mynest.core
import fi.vladi.mynest.feature.inventory.shareFileName
import org.junit.Assert.*
import org.junit.Test
class ShareFilenameTest{
 @Test fun preservesExtensionAndSanitizesName(){
  assertEquals("Чек.pdf",shareFileName("Чек","pdf"))
  assertEquals("Report.PDF",shareFileName("Report.PDF","pdf"))
  assertEquals("Photo.jpeg",shareFileName("Photo.jpeg","jpg"))
  assertEquals("A_B.pdf",shareFileName("A/B","pdf"))
  assertEquals("MyNest.pdf",shareFileName("..","pdf"))
 }
}
