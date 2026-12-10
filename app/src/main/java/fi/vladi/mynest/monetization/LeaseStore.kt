package fi.vladi.mynest.monetization

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import fi.vladi.mynest.core.*
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

internal class LeaseStore(private val context:Context) {
    private val prefs=context.getSharedPreferences("premium-lease",Context.MODE_PRIVATE)
    private fun boot()=runCatching{Settings.Global.getInt(context.contentResolver,Settings.Global.BOOT_COUNT,-1)}.getOrDefault(-1)
    private fun mac(raw:String):ByteArray {
        val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        val key=ks.getKey("mynest-premium-lease-v1",null) as? SecretKey ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256,"AndroidKeyStore").run{
            init(KeyGenParameterSpec.Builder("mynest-premium-lease-v1",KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY).build());generateKey()
        }
        return Mac.getInstance("HmacSHA256").run{init(key);doFinal(raw.toByteArray(Charsets.UTF_8))}
    }
    fun valid():Boolean=runCatching{
        val raw=prefs.getString("lease",null)?:return false
        val signature=Base64.decode(prefs.getString("mac",""),Base64.NO_WRAP)
        if(!MessageDigest.isEqual(signature,mac(raw)))return false
        val p=raw.split(":")
        leaseValid(VerifiedLease(p[0].toLong(),p[1].toLong(),p[2].toInt()),System.currentTimeMillis(),SystemClock.elapsedRealtime(),boot())
    }.getOrDefault(false)
    fun grant():Boolean=runCatching {
        val raw="${System.currentTimeMillis()}:${SystemClock.elapsedRealtime()}:${boot()}"
        prefs.edit().putString("lease",raw).putString("mac",Base64.encodeToString(mac(raw),Base64.NO_WRAP)).commit()
    }.getOrDefault(false)
    fun revoke(){prefs.edit().clear().commit()}
}
