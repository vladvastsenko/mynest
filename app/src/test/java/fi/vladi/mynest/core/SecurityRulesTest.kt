package fi.vladi.mynest.core
import fi.vladi.mynest.security.*
import org.junit.Assert.*
import org.junit.Test
import java.io.*
class SecurityRulesTest{
 @Test fun protectionDefaultsAndLegacyMigration(){
  assertFalse(protectionEnabled(false,false));assertTrue(protectionEnabled(true,false));assertTrue(protectionEnabled(false,true))
 }
 @Test fun platformAuthenticationPolicy(){
  for(api in 26..29)assertFalse(combinedDeviceAuthentication(api))
  for(api in 30..36)assertTrue(combinedDeviceAuthentication(api))
 }
 @Test fun automaticLockPolicy(){
  assertFalse(shouldAutoLock(false,true,100000));assertFalse(shouldAutoLock(true,false,59999))
  assertTrue(shouldAutoLock(true,false,60000));assertTrue(shouldAutoLock(true,true,0))
 }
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
  assertFalse(backupPasswordValid("123".toCharArray()))
  assertTrue(backupPasswordValid("1234".toCharArray()))
  assertTrue(backupPasswordValid("123456".toCharArray()))
  assertTrue(backupPasswordValid(CharArray(256){'a'}))
  assertFalse(backupPasswordValid(CharArray(257){'a'}))
  assertTrue(backupPasswordValid("long password".toCharArray()))
 }

 @Test fun terminalFrameAndEmptyPayload(){
  val password="long test password".toCharArray()
  val a=ByteArrayOutputStream();writePortable(a,password){}
  assertEquals(42,readPortable(ByteArrayInputStream(a.toByteArray()),password){42})
  assertTrue(runCatching{readPortable(ByteArrayInputStream(a.toByteArray().copyOf(36)),password){42}}.isFailure)
  val b=ByteArrayOutputStream();writePortable(b,password){}
  assertFalse(a.toByteArray().contentEquals(b.toByteArray()))
 }
 @Test fun rejectsReorderedAuthenticatedFrames(){
  val password="long test password".toCharArray()
  val a=ByteArrayOutputStream();writePortable(a,password){it.write(ByteArray(131072){(it%251).toByte()})}
  val raw=a.toByteArray();val n=65536+20
  val swapped=raw.copyOfRange(0,36)+raw.copyOfRange(36+n,36+2*n)+raw.copyOfRange(36,36+n)+raw.copyOfRange(36+2*n,raw.size)
  assertTrue(runCatching{readPortable(ByteArrayInputStream(swapped),password){it.readFully(ByteArray(131072))}}.isFailure)
 }
}
