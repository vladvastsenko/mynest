package fi.vladi.mynest.monetization

import android.app.Activity
import android.os.SystemClock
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
import fi.vladi.mynest.core.shouldShowInterstitial

internal class AdController(private val activity:Activity){
    var ready by mutableStateOf(false);private set
    var privacyRequired by mutableStateOf(false);private set
    private var allowed=false
    private var generation=0
    private var initialized=false
    private var interstitial:InterstitialAd?=null
    private var loading=false
    private var returns=0
    private var lastShown=SystemClock.elapsedRealtime()
    private val consent by lazy{UserMessagingPlatform.getConsentInformation(activity)}
    fun enable(value:Boolean){
        if(BuildConfig.TRIAL_QA)return
        if(!value){allowed=false;generation++;ready=false;interstitial=null;loading=false;return}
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
    fun returnedHome(){
        if(!allowed||!ready||!hasInternet(activity))return
        returns++
        val ad=interstitial
        if(!shouldShowInterstitial(returns,SystemClock.elapsedRealtime()-lastShown,ad!=null)||ad==null){preload();return}
        if(activity.isFinishing||activity.isDestroyed)return
        interstitial=null;returns=0;lastShown=SystemClock.elapsedRealtime()
        ad.fullScreenContentCallback=object:FullScreenContentCallback(){
            override fun onAdDismissedFullScreenContent(){preload()}
            override fun onAdFailedToShowFullScreenContent(error:AdError){preload()}
        }
        ad.show(activity)
    }
}
@Composable internal fun HomeBanner(controller:AdController){
    if(!controller.ready)return
    val context=LocalContext.current
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical=8.dp)){
        val width=maxWidth.value.toInt().coerceAtLeast(1)
        val view=remember(width){AdView(context).apply{
            adUnitId=BuildConfig.ADMOB_BANNER_ID
            setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context,width))
            loadAd(AdRequest.Builder().build())
        }}
        DisposableEffect(view){onDispose{view.destroy()}}
        AndroidView(factory={view},modifier=Modifier.fillMaxWidth().height(view.adSize!!.height.dp))
    }
}
