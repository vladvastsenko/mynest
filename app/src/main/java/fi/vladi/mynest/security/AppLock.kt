package fi.vladi.mynest.security

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

internal fun validPin(pin:CharArray)=pin.size in 6..12&&pin.all{it in '0'..'9'}
internal fun pinDelayMillis(failures:Int):Long=if(failures<5)0 else (30_000L shl (failures-5).coerceIn(0,5)).coerceAtMost(900_000L)
internal const val LOCK_AFTER_MS=60_000L

internal class AppLock(context:Context){
 private val app=context.applicationContext
 private val prefs=app.getSharedPreferences("app-lock-v1",Context.MODE_PRIVATE)
 private val pepperAlias="mynest.pin.pepper.v1"
 private val bioAlias="mynest.biometric.v1"
 private fun store()=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
 val enabled get()=prefs.contains("verifier")
 val biometrics get()=enabled&&prefs.getBoolean("biometrics",false)
 private fun verifier(pin:CharArray,salt:ByteArray,create:Boolean):ByteArray {
  val ks=store()
  val key=ks.getKey(pepperAlias,null) as? SecretKey ?: run{
   check(create&&!enabled)
   KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256,"AndroidKeyStore").run{
    init(KeyGenParameterSpec.Builder(pepperAlias,KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY).build());generateKey()
   }
  }
  val derived=deriveSecret(pin,salt)
  return try{Mac.getInstance("HmacSHA256").run{init(key);doFinal(derived)}}finally{derived.fill(0)}
 }
 private fun decode(name:String)=Base64.decode(prefs.getString(name,null)?:error("Missing lock data"),Base64.NO_WRAP)
 fun remaining():Long {
  val delay=pinDelayMillis(prefs.getInt("failures",0))
  if(delay==0L)return 0
  val wall=prefs.getLong("wall",0);val elapsed=prefs.getLong("elapsed",0)
  val now=System.currentTimeMillis();val mono=SystemClock.elapsedRealtime()
  val boot=android.provider.Settings.Global.getInt(app.contentResolver,android.provider.Settings.Global.BOOT_COUNT,-1)
  val same=boot>=0&&boot==prefs.getInt("boot",-2)
  val age=if(same)minOf(now-wall,mono-elapsed) else now-wall
  return (delay-age.coerceAtLeast(0)).coerceAtLeast(0)
 }
 @Synchronized fun verify(pin:CharArray):Boolean{
  if(!enabled||remaining()>0||!validPin(pin))return false
  val actual=verifier(pin,decode("salt"),false)
  val ok=try{MessageDigest.isEqual(actual,decode("verifier"))}finally{actual.fill(0)}
  if(ok)clearFailures()else{
   val count=(prefs.getInt("failures",0)+1).coerceAtMost(30)
   val boot=android.provider.Settings.Global.getInt(app.contentResolver,android.provider.Settings.Global.BOOT_COUNT,-1)
   check(prefs.edit().putInt("failures",count).putLong("wall",System.currentTimeMillis()).putLong("elapsed",SystemClock.elapsedRealtime()).putInt("boot",boot).commit())
  }
  return ok
 }
 private fun clearFailures(){check(prefs.edit().remove("failures").remove("wall").remove("elapsed").remove("boot").commit())}
 @Synchronized fun setPin(pin:CharArray,current:CharArray?=null){
  require(validPin(pin))
  if(enabled)require(current!=null&&verify(current))
  val salt=ByteArray(16).also{SecureRandom().nextBytes(it)}
  val value=verifier(pin,salt,!enabled)
  try{check(prefs.edit().putString("salt",Base64.encodeToString(salt,Base64.NO_WRAP)).putString("verifier",Base64.encodeToString(value,Base64.NO_WRAP)).remove("failures").remove("wall").remove("elapsed").remove("boot").commit())}finally{value.fill(0)}
 }
 @Synchronized fun disable(pin:CharArray){
  require(verify(pin));check(prefs.edit().clear().commit())
  store().deleteEntry(bioAlias);store().deleteEntry(pepperAlias)
 }
 fun available(activity:AppCompatActivity)=BiometricManager.from(activity).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)==BiometricManager.BIOMETRIC_SUCCESS
 @Synchronized fun disableBiometrics(pin:CharArray){require(verify(pin));check(prefs.edit().putBoolean("biometrics",false).commit());store().deleteEntry(bioAlias)}
 private fun biometricCipher(create:Boolean):Cipher{
  val ks=store()
  if(create)ks.deleteEntry(bioAlias)
  val key=ks.getKey(bioAlias,null) as? SecretKey ?: run{
   check(create)
   KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").run{
    val builder=KeyGenParameterSpec.Builder(bioAlias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setKeySize(256)
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
      .setUserAuthenticationRequired(true).setInvalidatedByBiometricEnrollment(true)
    if(Build.VERSION.SDK_INT>=30)builder.setUserAuthenticationParameters(0,KeyProperties.AUTH_BIOMETRIC_STRONG)
    else @Suppress("DEPRECATION") builder.setUserAuthenticationValidityDurationSeconds(-1)
    init(builder.build());generateKey()
   }
  }
  return Cipher.getInstance("AES/GCM/NoPadding").apply{init(Cipher.ENCRYPT_MODE,key)}
 }
 fun biometricPrompt(activity:AppCompatActivity,enroll:Boolean,onResult:(Boolean)->Unit){
  if(!enabled||!available(activity)||(!enroll&&!biometrics)){onResult(false);return}
  val cipher=runCatching{biometricCipher(enroll)}.getOrElse{onResult(false);return}
  val prompt=BiometricPrompt(activity,ContextCompat.getMainExecutor(activity),object:BiometricPrompt.AuthenticationCallback(){
   override fun onAuthenticationSucceeded(result:BiometricPrompt.AuthenticationResult){
    val ok=runCatching{
     result.cryptoObject?.cipher?.doFinal(ByteArray(32).also{SecureRandom().nextBytes(it)})?:error("No crypto")
     if(enroll)check(prefs.edit().putBoolean("biometrics",true).commit())
     clearFailures();true
    }.getOrDefault(false)
    onResult(ok)
   }
   override fun onAuthenticationError(errorCode:Int,errString:CharSequence){onResult(false)}
  })
  val info=BiometricPrompt.PromptInfo.Builder().setTitle("MyNest").setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
    .setNegativeButtonText(activity.getString(fi.vladi.mynest.R.string.back)).build()
  prompt.authenticate(info,BiometricPrompt.CryptoObject(cipher))
 }
}
