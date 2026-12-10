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

 @Test fun noAdsUntilVerifiedFreeAndOnboarded(){
  assertTrue(allowAdRequests(AccessMode.FREE_ONLINE,true,false,false,true))
  assertFalse(allowAdRequests(AccessMode.PREMIUM,true,false,false,true))
  assertFalse(allowAdRequests(AccessMode.FREE_OFFLINE,true,false,false,true))
  assertFalse(allowAdRequests(AccessMode.FREE_ONLINE,false,false,false,true))
  assertFalse(allowAdRequests(AccessMode.FREE_ONLINE,true,true,false,true))
  assertFalse(allowAdRequests(AccessMode.FREE_ONLINE,true,false,true,true))
  assertFalse(allowAdRequests(AccessMode.FREE_ONLINE,true,false,false,false))
 }
 @Test fun interstitialFrequencyBounded(){
  assertTrue(shouldShowInterstitial(20,300000,true))
  assertFalse(shouldShowInterstitial(19,300000,true))
  assertFalse(shouldShowInterstitial(20,299999,true))
  assertFalse(shouldShowInterstitial(20,300000,false))
 }
}
