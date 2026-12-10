package fi.vladi.mynest.core
import fi.vladi.mynest.security.*
import org.junit.Assert.*
import org.junit.Test
import java.io.*
class SecurityRulesTest{
 @Test fun pinAndDelay(){assertFalse(validPin("1234".toCharArray()));assertTrue(validPin("123456".toCharArray()));assertFalse(validPin("12345a".toCharArray()));assertEquals(0L,pinDelayMillis(4));assertEquals(30000L,pinDelayMillis(5));assertEquals(900000L,pinDelayMillis(30))}
 @Test fun encryptedFramesRoundTripAndTamper(){
  val password="long test password".toCharArray()
  val data=ByteArray(150000){(it%251).toByte()}
  val out=ByteArrayOutputStream();writePortable(out,password){it.writeInt(data.size);it.write(data)}
  val encrypted=out.toByteArray()
  assertFalse(encrypted.copyOfRange(36,36+100).contentEquals(data.copyOfRange(0,100)))
  fun decode(bytes:ByteArray,p:CharArray=password)=readPortable(ByteArrayInputStream(bytes),p){input->ByteArray(input.readInt().also{require(it==data.size)}).also(input::readFully)}
  assertArrayEquals(data,decode(encrypted))
  assertTrue(runCatching{decode(encrypted,"wrong long password".toCharArray())}.isFailure)
  assertTrue(runCatching{decode(encrypted.copyOf(encrypted.size-20))}.isFailure)
  assertTrue(runCatching{decode(encrypted+byteArrayOf(1))}.isFailure)
  assertTrue(runCatching{decode(encrypted.copyOf().also{it[100]=(it[100].toInt() xor 1).toByte()})}.isFailure)
 }

 @Test fun settingsRoundTripAndValidation(){
  val original=BackupSettings(fi.vladi.mynest.data.Settings("dark",true,"FI","EUR","metric",DashboardLayout()),"ru")
  assertEquals(original,decodeSettings(encodeSettings(original)))
  assertTrue(runCatching{decodeSettings(encodeSettings(original.copy(language="xx")))}.isFailure)
  assertTrue(runCatching{decodeSettings(encodeSettings(original)+byteArrayOf(1))}.isFailure)
 }
 @Test fun backupRejectsShortPassword(){
  assertFalse(backupPasswordValid("123456".toCharArray()))
  assertTrue(backupPasswordValid("long password".toCharArray()))
 }
}
