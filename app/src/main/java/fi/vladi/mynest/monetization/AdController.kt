package fi.vladi.mynest.monetization

import android.app.Activity
import android.util.Log
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.*
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.ump.*
import fi.vladi.mynest.BuildConfig
import fi.vladi.mynest.BalancedInterstitial

internal class AdController(private val activity:Activity){
    var ready by mutableStateOf(false);private set
    var privacyRequired by mutableStateOf(false);private set
    private var allowed=false
    private var generation=0
    private var initialized=false
    private var interstitial:InterstitialAd?=null
    private var loading=false
    private val frequency = BalancedInterstitial(activity)
    private var showing = false
    private val consent by lazy{UserMessagingPlatform.getConsentInformation(activity)}
    fun enable(value:Boolean){
        if(!value){frequency.clearActions();allowed=false;generation++;ready=false;interstitial=null;loading=false;return}
        if(allowed)return
        allowed=true
        val g=++generation
        consent.requestConsentInfoUpdate(activity,ConsentRequestParameters.Builder().build(),{
            if(allowed&&g==generation){
                privacyRequired=consent.privacyOptionsRequirementStatus==ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity){if(allowed&&g==generation)activate()}
            }
        },{if(allowed&&g==generation){privacyRequired=consent.privacyOptionsRequirementStatus==ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED;activate()}})
    }
    private fun activate(){
        if(!allowed||!consent.canRequestAds()||activity.isDestroyed)return
        if(initialized){ready=true;preload();return}
        val g=generation
        MobileAds.initialize(activity){activity.runOnUiThread{
            initialized=true
            if(allowed&&g==generation&&consent.canRequestAds()){ready=true;preload()}
        }}
    }
    fun privacy(){
        if(!allowed||activity.isDestroyed||!privacyRequired)return
        ready=false;interstitial=null;generation++;loading=false
        UserMessagingPlatform.showPrivacyOptionsForm(activity){
            if(allowed){privacyRequired=consent.privacyOptionsRequirementStatus==ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED;activate()}
        }
    }
    private fun preload(){
        if(!ready||loading||interstitial!=null||!hasInternet(activity))return
        loading=true;val g=generation
        InterstitialAd.load(activity,BuildConfig.ADMOB_INTERSTITIAL_ID,AdRequest.Builder().build(),object:InterstitialAdLoadCallback(){
            override fun onAdLoaded(ad:InterstitialAd){if(g==generation){loading=false;if(allowed&&ready)interstitial=ad}}
            override fun onAdFailedToLoad(error:LoadAdError){if(g==generation)loading=false}
        })
    }
    fun completedAction() { if (allowed) frequency.completed() }
    fun returnedHome(){
        val eligible = frequency.transition()
        if(!allowed||!ready||!eligible||showing||!consent.canRequestAds()||!hasInternet(activity))return
        if(activity.isFinishing||activity.isDestroyed||!activity.hasWindowFocus())return
        val ad=interstitial?:run{preload();return}
        interstitial=null
        showing=true
        ad.fullScreenContentCallback=object:FullScreenContentCallback(){
            override fun onAdShowedFullScreenContent(){frequency.displayed()}
            override fun onAdDismissedFullScreenContent(){showing=false;preload()}
            override fun onAdFailedToShowFullScreenContent(error:AdError){showing=false;preload()}
        }
        ad.show(activity)
    }
}
private const val BANNER_LOG_TAG = "MyNestAds"

@Composable internal fun HomeBanner(controller:AdController){
    if(!controller.ready)return
    val context=LocalContext.current
    BoxWithConstraints(Modifier.fillMaxWidth()){
        val width=maxWidth.value.toInt().coerceAtLeast(1)
        val view=remember(context,width){AdView(context).apply{
            adUnitId=BuildConfig.ADMOB_BANNER_ID
            setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context,width))
        }}
        var loaded by remember(view){mutableStateOf(false)}
        DisposableEffect(view){
            view.adListener=object:AdListener(){
                override fun onAdLoaded(){
                    loaded=true
                    Log.i(BANNER_LOG_TAG,"Home banner loaded")
                }
                override fun onAdFailedToLoad(error:LoadAdError){
                    loaded=false
                    val reason=when(error.code){
                        AdRequest.ERROR_CODE_INTERNAL_ERROR->"internal SDK error"
                        AdRequest.ERROR_CODE_INVALID_REQUEST->"invalid request"
                        AdRequest.ERROR_CODE_NETWORK_ERROR->"network error"
                        AdRequest.ERROR_CODE_NO_FILL->"no ad returned"
                        else->"other SDK error"
                    }
                    // Do not log the SDK response, creative, request/ad IDs or user data.
                    Log.w(BANNER_LOG_TAG,"Home banner load failed: ${error.code} ($reason)")
                }
            }
            view.loadAd(AdRequest.Builder().build())
            onDispose{
                view.adListener=object:AdListener(){}
                view.destroy()
            }
        }
        // Keep the SDK view mounted while a request is pending, but do not reserve
        // banner space until there is an ad to display.
        AndroidView(factory={view},modifier=Modifier.fillMaxWidth().height(if(loaded)view.adSize!!.height.dp else 0.dp))
    }
}
