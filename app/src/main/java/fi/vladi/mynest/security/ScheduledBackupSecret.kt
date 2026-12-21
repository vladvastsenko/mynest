package fi.vladi.mynest.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** The same storage envelope for each explicitly isolated scheduling namespace. */
internal class ScheduledBackupSecret(private val alias:String){
 private fun key(create:Boolean):SecretKey{
  val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
  (ks.getKey(alias,null) as? SecretKey)?.let{return it}
  check(create){"Backup key unavailable"}
  return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").run{
   init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());generateKey()
  }
 }
 private fun aad(c:BackupSchedule)=(c.generation+"|"+c.days+"|"+c.folder).toByteArray(Charsets.UTF_8)
 fun unwrap(c:BackupSchedule, wrapped:String):CharArray{
  val payload=Base64.decode(wrapped,Base64.NO_WRAP)
  require(payload.size in 29..4096)
  val cipher=Cipher.getInstance("AES/GCM/NoPadding")
  cipher.init(Cipher.DECRYPT_MODE,key(false),GCMParameterSpec(128,payload.copyOfRange(0,12)));cipher.updateAAD(aad(c))
  val bytes=cipher.doFinal(payload.copyOfRange(12,payload.size))
  return try{bytes.toString(Charsets.UTF_8).toCharArray().also{require(backupPasswordValid(it))}}finally{bytes.fill(0)}
 }
 fun wrap(cfg:BackupSchedule,password:CharArray):String{
  val cipher=Cipher.getInstance("AES/GCM/NoPadding")
  val raw=password.concatToString().toByteArray(Charsets.UTF_8)
  val encrypted=try{cipher.init(Cipher.ENCRYPT_MODE,key(true));cipher.updateAAD(aad(cfg));cipher.iv+cipher.doFinal(raw)}finally{raw.fill(0)}
  return Base64.encodeToString(encrypted,Base64.NO_WRAP)
 }
 fun delete(){KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry(alias)}}
}
