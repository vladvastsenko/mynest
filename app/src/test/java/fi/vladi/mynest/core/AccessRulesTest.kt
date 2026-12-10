package fi.vladi.mynest.core
import org.junit.Assert.*
import org.junit.Test
class AccessRulesTest{
 @Test fun freeRequiresNetwork(){
  assertEquals(AccessMode.FREE_OFFLINE,accessMode(false,false))
  assertEquals(AccessMode.FREE_ONLINE,accessMode(true,false))
  assertEquals(AccessMode.PREMIUM,accessMode(false,true))
 }
 @Test fun leaseBoundedByWallAndMonotonic(){
  val l=VerifiedLease(10000,5000,3)
  assertTrue(leaseValid(l,10001,5001,3))
  assertFalse(leaseValid(l,9999,5001,3))
  assertFalse(leaseValid(l,10001,5000+OFFLINE_LEASE_MS,3))
  assertFalse(leaseValid(l,10000+OFFLINE_LEASE_MS,5001,4))
  assertTrue(leaseValid(l,10001,10,4))
 }
}
