package fi.vladi.mynest.core
import org.junit.Test
import org.junit.Assert.*
class PremiumPolicyTest{
 @Test fun releaseIgnoresTestPlan(){
  assertEquals(AccessMode.FREE_OFFLINE,effectiveAccess(false,false,false,TestPlan.PREMIUM))
  assertEquals(AccessMode.PREMIUM,effectiveAccess(false,true,false,TestPlan.FREE))
 }
 @Test fun debugSimulationDoesNotDependOnLease(){
  assertEquals(AccessMode.PREMIUM,effectiveAccess(false,false,true,TestPlan.PREMIUM))
  assertEquals(AccessMode.FREE_OFFLINE,effectiveAccess(false,true,true,TestPlan.FREE))
  assertEquals(AccessMode.FREE_ONLINE,effectiveAccess(true,true,true,TestPlan.FREE))
 }
 @Test fun ownSubscriptionVisibility(){
  assertTrue(showOwnSubscription(AccessMode.PREMIUM,false))
  assertTrue(showOwnSubscription(AccessMode.FREE_ONLINE,true))
  assertFalse(showOwnSubscription(AccessMode.FREE_ONLINE,false))
  assertFalse(showOwnSubscription(AccessMode.FREE_OFFLINE,false))
 }
 @Test fun downgradeKeepsPreferenceButUsesBasicTheme(){
  assertEquals("system",effectiveTheme("ocean",false));assertEquals("ocean",effectiveTheme("ocean",true));assertEquals("dark",effectiveTheme("dark",false))
 }
}
