package fi.vladi.mynest.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import fi.vladi.mynest.monetization.PlayAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

const val PRIMARY_HOME="default"
internal const val MAX_HOMES=20
fun validHomeId(id:String)=id==PRIMARY_HOME||id.matches(Regex("[a-f0-9]{32}"))
fun homeDatabaseName(id:String):String{
 require(validHomeId(id))
 return if(id==PRIMARY_HOME)"mynest.db" else "mynest-home-"+id+".db"
}
internal data class HomeProfile(val id:String,val title:String)
internal data class ProfileSnapshot(val homes:List<HomeProfile>,val activeId:String){
 val active get()=homes.single{it.id==activeId}
}
internal fun homeNotificationKey(id:String,key:String)=if(id==PRIMARY_HOME)key else "home@"+id+":"+key
internal fun homeFromNotificationKey(key:String):String=if(key.startsWith("home@"))key.substringAfter("home@").substringBefore(":").takeIf(::validHomeId)?:PRIMARY_HOME else PRIMARY_HOME
internal fun homeNotificationNumber(index:Int,stock:Boolean):Int{require(index in 0 until MAX_HOMES);return if(index==0){if(stock)104 else 102}else 1000+index*10+if(stock)4 else 2}
internal object HomeProfiles{
 private val current=MutableStateFlow<ProfileSnapshot?>(null)
 private const val ALIAS="mynest.household-registry.v1"
 private fun file(c:Context)=AtomicFile(File(c.noBackupFilesDir,"households-v1"))
 private fun key(create:Boolean):SecretKey{
  val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
  (ks.getKey(ALIAS,null) as? SecretKey)?.let{return it}
  check(create){"Household registry key missing"}
  return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").run{
   init(KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());generateKey()
  }
 }
 private fun validate(s:ProfileSnapshot):ProfileSnapshot{
  require(s.homes.size in 1..MAX_HOMES&&s.homes.first().id==PRIMARY_HOME)
  require(s.homes.all{validHomeId(it.id)&&it.title.length<=100&&(it.id==PRIMARY_HOME||it.title.isNotBlank())})
  require(s.homes.map{it.id}.distinct().size==s.homes.size&&s.homes.any{it.id==s.activeId})
  return s
 }
 @Synchronized fun read(context:Context):ProfileSnapshot{
  current.value?.let{return it}
  val f=file(context)
  val bytes=try{f.readFully()}catch(e:FileNotFoundException){
   if(f.baseFile.exists()||File(f.baseFile.path+".bak").exists()||context.databaseList().any{it.startsWith("mynest-home-")})throw e
   null
  }
  val s=if(bytes==null)ProfileSnapshot(listOf(HomeProfile(PRIMARY_HOME,"")),PRIMARY_HOME)else{
   require(bytes.size in 29..65536)
   val cipher=Cipher.getInstance("AES/GCM/NoPadding")
   cipher.init(Cipher.DECRYPT_MODE,key(false),GCMParameterSpec(128,bytes.copyOfRange(0,12)))
   val raw=cipher.doFinal(bytes.copyOfRange(12,bytes.size))
   try{
    val json=JSONObject(raw.toString(Charsets.UTF_8));val rows=json.getJSONArray("homes")
    ProfileSnapshot((0 until rows.length()).map{i->val o=rows.getJSONObject(i);HomeProfile(o.getString("id"),o.getString("title"))},json.getString("active"))
   }finally{raw.fill(0)}
  }
  return validate(s).also{current.value=it}
 }
 private fun write(context:Context,value:ProfileSnapshot){
  val s=validate(value);val f=file(context)
  val rows=JSONArray();s.homes.forEach{rows.put(JSONObject().put("id",it.id).put("title",it.title))}
  val raw=JSONObject().put("active",s.activeId).put("homes",rows).toString().toByteArray(Charsets.UTF_8)
  val cipher=Cipher.getInstance("AES/GCM/NoPadding")
  val encrypted=try{cipher.init(Cipher.ENCRYPT_MODE,key(true));cipher.iv+cipher.doFinal(raw)}finally{raw.fill(0)}
  val stream=f.startWrite()
  try{stream.write(encrypted);f.finishWrite(stream)}catch(e:Exception){f.failWrite(stream);throw e}
  current.value=s
 }
 fun observe(context:Context):Flow<ProfileSnapshot> = flow{
  read(context);emitAll(current.filterNotNull())
 }.flowOn(Dispatchers.IO)
 @Synchronized fun select(context:Context,id:String){
  val s=read(context);require(s.homes.any{it.id==id});if(s.activeId!=id)write(context,s.copy(activeId=id))
 }
 @Synchronized fun create(context:Context,title:String){
  require(PlayAccess.permitsScheduledBackup(context))
  val s=read(context);require(s.homes.size<MAX_HOMES&&title.trim().isNotBlank()&&title.trim().length<=100)
  val id=UUID.randomUUID().toString().replace("-","")
  // The registry is committed first. A failed database open can be retried without losing metadata.
  write(context,ProfileSnapshot(s.homes+HomeProfile(id,title.trim()),id))
 }
 @Synchronized fun rename(context:Context,id:String,title:String){
  val s=read(context);require(s.homes.any{it.id==id}&&title.trim().isNotBlank()&&title.trim().length<=100)
  write(context,s.copy(homes=s.homes.map{if(it.id==id)it.copy(title=title.trim())else it}))
 }
}
