package fi.vladi.mynest.monetization

import android.app.Activity
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Base64
import com.android.billingclient.api.*
import fi.vladi.mynest.BuildConfig
import fi.vladi.mynest.core.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

internal data class PricePhase(val price:String,val period:String,val cycles:Int)
internal data class PlanOffer(val token:String,val phases:List<PricePhase>,val trial:Boolean)
internal data class AccessState(val mode:AccessMode=AccessMode.FREE_OFFLINE,val checked:Boolean=false,val busy:Boolean=false,val error:Boolean=false,val pending:Boolean=false,val offers:List<PlanOffer> = emptyList(),val testPlan:TestPlan=TestPlan.REAL,val localTrial:LocalTrial=LocalTrial.HIDDEN,val paid:Boolean=false)
internal fun hasInternet(context:Context):Boolean {
    val cm=context.getSystemService(ConnectivityManager::class.java)
    val caps=cm.getNetworkCapabilities(cm.activeNetwork)?:return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)&&caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}
internal class PlayAccess(private val context:Context):PurchasesUpdatedListener {
    private val cache=LeaseStore(context)
    private val trial=LocalTrialStore(context)
    // Persist only the debug QA choice, never a paid lease or backup credential.
    companion object {
        private fun testPreference(context:Context)=context.getSharedPreferences("debug-qa-plan-v1",Context.MODE_PRIVATE)
        private fun test(context:Context):TestPlan=if(!BuildConfig.DEBUG||BuildConfig.TRIAL_QA)TestPlan.REAL else
            runCatching{TestPlan.valueOf(testPreference(context).getString("mode",TestPlan.REAL.name)?:TestPlan.REAL.name)}.getOrDefault(TestPlan.REAL)
        fun permitsScheduledBackup(context:Context):Boolean=accessWithTrial(hasInternet(context),LeaseStore(context).valid(),BuildConfig.DEBUG,test(context),LocalTrialStore(context).status())==AccessMode.PREMIUM
    }
    private fun test()=test(context)
    private fun initial():AccessState{
        val t=test()
        val paid=cache.valid()
        val local=if(t==TestPlan.REAL&&!paid)trial.status() else LocalTrial.HIDDEN
        return AccessState(mode=accessWithTrial(hasInternet(context),paid,BuildConfig.DEBUG,t,local),checked=t!=TestPlan.REAL,testPlan=t,localTrial=local,paid=paid)
    }
    private val mutable=MutableStateFlow(initial())
    fun selectTest(plan:TestPlan){
        if(!BuildConfig.DEBUG||BuildConfig.TRIAL_QA||closed)return
        check(testPreference(context).edit().putString("mode",plan.name).commit())
        generation++;details=null
        mutable.value=initial()
        if(plan==TestPlan.REAL)refresh()
    }
    val state=mutable.asStateFlow()
    private var details:ProductDetails?=null
    private var connecting=false
    private var closed=false
    private var generation=0
    private val client=BillingClient.newBuilder(context).setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection().build()
    fun startLocalTrial(): Boolean {
        if(closed||test()!=TestPlan.REAL||cache.valid()||mutable.value.pending) return false
        val started=trial.start()
        tick()
        return started
    }
    fun tick(){
        if(closed)return
        val old=mutable.value
        val fresh=initial()
        val mode=fresh.mode
        if(test()!=TestPlan.REAL){mutable.value=AccessState(mode=mode,checked=true,testPlan=test());return}
        val recheck=(old.mode==AccessMode.PREMIUM && mode!=AccessMode.PREMIUM)||(old.mode==AccessMode.FREE_OFFLINE && mode==AccessMode.FREE_ONLINE)
        mutable.value=old.copy(mode=mode,checked=if(recheck)false else old.checked,localTrial=fresh.localTrial,paid=fresh.paid)
    }
    fun refresh(){
        tick()
        if(closed||BuildConfig.TRIAL_QA||test()!=TestPlan.REAL||!hasInternet(context)||connecting||mutable.value.busy)return
        mutable.value=mutable.value.copy(busy=true,error=false)
        if(client.isReady){query();return}
        connecting=true
        client.startConnection(object:BillingClientStateListener{
            override fun onBillingSetupFinished(result:BillingResult){
                connecting=false
                if(closed||test()!=TestPlan.REAL)return
                if(result.responseCode==BillingClient.BillingResponseCode.OK)query()
                else mutable.value=mutable.value.copy(busy=false,error=true)
            }
            override fun onBillingServiceDisconnected(){connecting=false;mutable.value=mutable.value.copy(busy=false)}
        })
    }
    private fun query(){
        if(closed||test()!=TestPlan.REAL)return
        val request=++generation
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()){result,purchases->
            if(closed||request!=generation)return@queryPurchasesAsync
            if(result.responseCode!=BillingClient.BillingResponseCode.OK){
                mutable.value=mutable.value.copy(busy=false,error=true);tick();return@queryPurchasesAsync
            }
            val candidates=purchases.filter{BuildConfig.PREMIUM_PRODUCT_ID in it.products}
            val active=candidates.firstOrNull{it.purchaseState==Purchase.PurchaseState.PURCHASED&&verify(it)}
            val pending=candidates.any{it.purchaseState==Purchase.PurchaseState.PENDING}
            if(active==null){
                // Only an authoritative successful query may revoke an existing lease.
                cache.revoke()
                tick()
                mutable.value=mutable.value.copy(checked=true,pending=pending,busy=false,error=candidates.any{it.purchaseState==Purchase.PurchaseState.PURCHASED})
                loadOffers()
            }else if(active.isAcknowledged){
                finishGrant(pending);loadOffers()
            }else{
                client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(active.purchaseToken).build()){ack->
                    if(closed||request!=generation)return@acknowledgePurchase
                    if(ack.responseCode==BillingClient.BillingResponseCode.OK)finishGrant(pending)
                    else mutable.value=mutable.value.copy(busy=false,error=true,pending=pending)
                    loadOffers()
                }
            }
        }
    }
    private fun finishGrant(pending:Boolean){
        val success=cache.grant()
        mutable.value=mutable.value.copy(checked=true,busy=false,error=!success,pending=pending)
        tick()
    }
    private fun verify(p:Purchase):Boolean=runCatching{
        require(BuildConfig.PLAY_LICENSE_KEY.isNotBlank())
        val key=KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.decode(BuildConfig.PLAY_LICENSE_KEY,Base64.DEFAULT)))
        Signature.getInstance("SHA1withRSA").run{initVerify(key);update(p.originalJson.toByteArray(Charsets.UTF_8));verify(Base64.decode(p.signature,Base64.DEFAULT))}
    }.getOrDefault(false)
    private fun loadOffers(){
        val product=QueryProductDetailsParams.Product.newBuilder().setProductId(BuildConfig.PREMIUM_PRODUCT_ID).setProductType(BillingClient.ProductType.SUBS).build()
        val request=generation
        client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(listOf(product)).build()){result,response->
            if(closed||request!=generation||test()!=TestPlan.REAL)return@queryProductDetailsAsync
            details=response.productDetailsList.firstOrNull()
            val offers=details?.subscriptionOfferDetails.orEmpty().filter{it.basePlanId=="monthly"}.map{offer->
                PlanOffer(offer.offerToken,offer.pricingPhases.pricingPhaseList.map{PricePhase(it.formattedPrice,it.billingPeriod,it.billingCycleCount)},offer.pricingPhases.pricingPhaseList.any{it.priceAmountMicros==0L})
            }
            mutable.value=mutable.value.copy(offers=offers,error=mutable.value.error||result.responseCode!=BillingClient.BillingResponseCode.OK)
        }
    }
    fun buy(activity:Activity,token:String){
        if(BuildConfig.TRIAL_QA||test()!=TestPlan.REAL)return
        val p=details?:return
        if(!hasInternet(context)||mutable.value.mode==AccessMode.PREMIUM||!client.isReady||BuildConfig.PLAY_LICENSE_KEY.isBlank()){mutable.value=mutable.value.copy(error=true);return}
        if(mutable.value.offers.none{it.token==token})return
        val params=BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(p).setOfferToken(token).build()
        val result=client.launchBillingFlow(activity,BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(params)).build())
        if(result.responseCode!=BillingClient.BillingResponseCode.OK)mutable.value=mutable.value.copy(error=true)
    }
    override fun onPurchasesUpdated(result:BillingResult,purchases:MutableList<Purchase>?){
        if(closed||BuildConfig.TRIAL_QA||test()!=TestPlan.REAL)return
        if(result.responseCode==BillingClient.BillingResponseCode.OK||result.responseCode==BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED){
            mutable.value=mutable.value.copy(busy=true);query()
        }else if(result.responseCode!=BillingClient.BillingResponseCode.USER_CANCELED)mutable.value=mutable.value.copy(error=true,busy=false)
    }
    fun close(){closed=true;client.endConnection()}
}
