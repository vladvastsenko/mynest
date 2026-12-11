package fi.vladi.mynest.core
import fi.vladi.mynest.data.*
import org.junit.Test
import org.junit.Assert.*
class HomeProfileRulesTest{
 @Test fun primaryFileIsPreserved(){
  assertEquals("mynest.db",homeDatabaseName(PRIMARY_HOME))
  val id="0123456789abcdef0123456789abcdef"
  assertEquals("mynest-home-"+id+".db",homeDatabaseName(id))
  assertFalse(validHomeId("../mynest.db"))
 }
 @Test fun notificationIdsRemainIsolated(){
  val id="0123456789abcdef0123456789abcdef"
  assertEquals("warranty:one",homeNotificationKey(PRIMARY_HOME,"warranty:one"))
  val key=homeNotificationKey(id,"warranty:one")
  assertNotEquals("warranty:one",key);assertEquals(id,homeFromNotificationKey(key+"|2026-12-11"))
  assertEquals(PRIMARY_HOME,homeFromNotificationKey("warranty:one"))
 }
}
