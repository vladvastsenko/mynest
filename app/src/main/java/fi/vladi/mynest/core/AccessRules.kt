package fi.vladi.mynest.core

const val OFFLINE_LEASE_MS = 7L * 24 * 60 * 60 * 1000
enum class AccessMode { FREE_ONLINE, FREE_OFFLINE, PREMIUM }
data class VerifiedLease(val wall:Long,val elapsed:Long,val boot:Int)
fun leaseValid(lease:VerifiedLease?,wall:Long,elapsed:Long,boot:Int):Boolean {
    if(lease==null||lease.wall<=0||wall<lease.wall)return false
    val age=wall-lease.wall
    if(age>=OFFLINE_LEASE_MS)return false
    // Same boot: monotonic time limits clock manipulation and a backwards wall clock fails closed.
    if(boot>=0&&boot==lease.boot){
        if(elapsed<lease.elapsed||elapsed-lease.elapsed>=OFFLINE_LEASE_MS)return false
    }
    return true
}
fun accessMode(online:Boolean,premium:Boolean)=when {
    premium->AccessMode.PREMIUM
    online->AccessMode.FREE_ONLINE
    else->AccessMode.FREE_OFFLINE
}

fun allowAdRequests(mode:AccessMode,checked:Boolean,error:Boolean,pending:Boolean,onboarded:Boolean):Boolean =
    mode==AccessMode.FREE_ONLINE&&checked&&!error&&!pending&&onboarded
fun shouldShowInterstitial(returns:Int,elapsedSinceLast:Long,available:Boolean):Boolean =
    returns>=20&&elapsedSinceLast>=300_000&&available

// QA choice is ignored in every non-debug build; never a paid lease.
enum class TestPlan { REAL, FREE, PREMIUM }
fun effectiveAccess(online:Boolean,paid:Boolean,debug:Boolean,test:TestPlan):AccessMode = when {
 debug&&test==TestPlan.PREMIUM->AccessMode.PREMIUM
 debug&&test==TestPlan.FREE->accessMode(online,false)
 else->accessMode(online,paid)
}
val premiumThemes=setOf("ocean","sand","lavender")
fun effectiveTheme(theme:String,premium:Boolean)=if(theme in premiumThemes&&!premium)"system" else theme

/** The MyNest card is always shown; active or pending subscriptions use the manage action. */
fun ownSubscriptionCanManage(mode:AccessMode,pending:Boolean):Boolean = mode==AccessMode.PREMIUM||pending
