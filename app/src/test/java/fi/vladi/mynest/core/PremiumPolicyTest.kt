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
 @Test fun ownSubscriptionAction(){
  assertTrue(ownSubscriptionCanManage(AccessMode.PREMIUM,false))
  assertTrue(ownSubscriptionCanManage(AccessMode.FREE_ONLINE,true))
  assertTrue(ownSubscriptionCanManage(AccessMode.FREE_OFFLINE,true))
  assertFalse(ownSubscriptionCanManage(AccessMode.FREE_ONLINE,false))
  assertFalse(ownSubscriptionCanManage(AccessMode.FREE_OFFLINE,false))
 }
 @Test fun downgradeKeepsPreferenceButUsesBasicTheme(){
  assertEquals("system",effectiveTheme("ocean",false));assertEquals("ocean",effectiveTheme("ocean",true));assertEquals("dark",effectiveTheme("dark",false))
 }
}
