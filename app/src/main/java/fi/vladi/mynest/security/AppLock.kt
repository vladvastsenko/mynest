package fi.vladi.mynest.security

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import fi.vladi.mynest.R
import java.security.KeyStore

internal const val LOCK_AFTER_MS=60_000L
internal fun protectionEnabled(saved:Boolean,legacy:Boolean)=saved||legacy
internal fun combinedDeviceAuthentication(api:Int)=api>=30
internal fun shouldAutoLock(enabled:Boolean,screenOff:Boolean,elapsed:Long)=enabled&&(screenOff||elapsed>=LOCK_AFTER_MS)

/** The OS verifies biometrics or its own screen-lock credential. MyNest never
 * requests, stores or verifies a separate PIN. This is a UI gate, not a DB key. */
internal class AppLock(private val activity:AppCompatActivity){
 private val prefs=activity.getSharedPreferences("app-lock-v1",Context.MODE_PRIVATE)
 private val keyguard=activity.getSystemService(KeyguardManager::class.java)
 val enabled get()=protectionEnabled(prefs.getBoolean("device_auth",false),prefs.contains("verifier"))
 fun available()=keyguard.isDeviceSecure
 private var generation=0L
 private var callback:((Boolean)->Unit)?=null
 private var prompt:BiometricPrompt?=null
 private var credentialInFlight=false
 private var credentialToken=0L
 private val credential=activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()){result->
  val token=credentialToken;credentialInFlight=false
  finish(token,result.resultCode==Activity.RESULT_OK)
 }
 private fun finish(token:Long,success:Boolean){
  if(token!=generation)return
  val done=callback?:return
  callback=null;prompt=null
  done(success)
 }
 fun cancelAuthentication(){
  generation++
  val previous=callback;callback=null
  val old=prompt;prompt=null;runCatching{old?.cancelAuthentication()}
  previous?.invoke(false)
 }
 @Suppress("DEPRECATION")
 private fun launchCredential(token:Long){
  if(token!=generation||callback==null)return
  if(credentialInFlight){finish(token,false);return}
  val intent=keyguard.createConfirmDeviceCredentialIntent("MyNest",activity.getString(R.string.sec_device_hint))
  if(intent==null){finish(token,false);return}
  credentialToken=token;credentialInFlight=true
  try{credential.launch(intent)}catch(_:Exception){credentialInFlight=false;finish(token,false)}
 }
 private fun authenticate(done:(Boolean)->Unit){
  if(callback!=null||credentialInFlight||!available()){done(false);return}
  val token=++generation;callback=done
  val combined=combinedDeviceAuthentication(Build.VERSION.SDK_INT)
  val strong=BiometricManager.Authenticators.BIOMETRIC_STRONG
  if(!combined&&BiometricManager.from(activity).canAuthenticate(strong)!=BiometricManager.BIOMETRIC_SUCCESS){launchCredential(token);return}
  val auth=object:BiometricPrompt.AuthenticationCallback(){
   override fun onAuthenticationSucceeded(result:BiometricPrompt.AuthenticationResult){finish(token,true)}
   override fun onAuthenticationError(errorCode:Int,errString:CharSequence){
    if(token!=generation||callback==null)return
    if(!combined&&errorCode in setOf(BiometricPrompt.ERROR_NEGATIVE_BUTTON,BiometricPrompt.ERROR_LOCKOUT,BiometricPrompt.ERROR_LOCKOUT_PERMANENT,BiometricPrompt.ERROR_NO_BIOMETRICS,BiometricPrompt.ERROR_HW_UNAVAILABLE)){
     prompt=null;launchCredential(token)
    }else finish(token,false)
   }
  }
  try{
   val p=BiometricPrompt(activity,ContextCompat.getMainExecutor(activity),auth);prompt=p
   val info=BiometricPrompt.PromptInfo.Builder().setTitle("MyNest")
   if(combined)info.setAllowedAuthenticators(strong or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
   else info.setAllowedAuthenticators(strong).setNegativeButtonText(activity.getString(R.string.sec_device_unlock))
   p.authenticate(info.build())
  }catch(_:Exception){finish(token,false)}
 }
 private fun persist(value:Boolean){
  // Upgrade a prerelease PIN configuration only after successful device auth.
  // Never touch the SQLCipher key or the database during this cleanup.
  check(prefs.edit().clear().putBoolean("device_auth",value).commit())
  runCatching{
   val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
   ks.deleteEntry("mynest.pin.pepper.v1");ks.deleteEntry("mynest.biometric.v1")
  }
 }
 fun unlock(done:(Boolean)->Unit){
  if(!enabled){done(true);return}
  authenticate{ok->done(ok&&runCatching{if(prefs.contains("verifier"))persist(true);true}.getOrDefault(false))}
 }
 fun authenticateTester(done:(Boolean)->Unit){authenticate(done)}
 fun configure(value:Boolean,done:(Boolean)->Unit){
  if(value==enabled){done(true);return}
  authenticate{ok->done(ok&&runCatching{persist(value);true}.getOrDefault(false))}
 }
}
