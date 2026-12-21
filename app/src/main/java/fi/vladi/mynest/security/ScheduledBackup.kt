package fi.vladi.mynest.security

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.annotation.Keep
import androidx.core.app.LocaleManagerCompat
import androidx.work.*
import fi.vladi.mynest.data.NestDatabase
import fi.vladi.mynest.data.HomeProfiles
import fi.vladi.mynest.data.SettingsRepository
import fi.vladi.mynest.monetization.PlayAccess
import fi.vladi.mynest.review.ReviewExternalFolder
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.TimeUnit

internal data class BackupSchedule(val folder:String,val days:Int,val generation:String)
internal class ScheduledBackup(private val context:Context){
 private val prefs=context.getSharedPreferences("scheduled-backup-v1",Context.MODE_PRIVATE)
 private val secret=ScheduledBackupSecret("mynest.scheduled-backup.wrap.v1")
 fun config():BackupSchedule?=prefs.getString("folder",null)?.let{folder->
  val days=prefs.getInt("days",0);val generation=prefs.getString("generation","").orEmpty()
  if(days in setOf(1,7)&&generation.isNotBlank())BackupSchedule(folder,days,generation)else null
 }
 fun lastSuccess()=prefs.getString("lastSuccess","").orEmpty()
 fun failed()=prefs.getBoolean("failed",false)
 fun password(c:BackupSchedule):CharArray{
  check(config()==c)
  return secret.unwrap(c,prefs.getString("password","").orEmpty())
 }
 suspend fun configure(folder:Uri,days:Int,password:CharArray)=withContext(Dispatchers.IO){
  // DocumentsUI roots are system-global during the brief reviewer picker window.
  val treeId=if(DocumentsContract.isTreeUri(folder)) DocumentsContract.getTreeDocumentId(folder) else null
  require(folder.authority != context.packageName + ".review-samples" &&
      !ReviewExternalFolder.isReserved(folder.authority,treeId)) { "Reviewer sample folder is not a production backup destination" }
  require(PlayAccess.permitsScheduledBackup(context)&&days in setOf(1,7)&&backupPasswordValid(password)&&folder.scheme=="content"&&DocumentsContract.isTreeUri(folder))
  val resolver=context.contentResolver
  val old=config()
  val flags=Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
  resolver.takePersistableUriPermission(folder,flags)
  require(resolver.persistedUriPermissions.any{it.uri==folder&&it.isReadPermission&&it.isWritePermission})
  val cfg=BackupSchedule(folder.toString(),days,UUID.randomUUID().toString())
  val encrypted=secret.wrap(cfg,password)
  check(prefs.edit().clear().putString("folder",cfg.folder).putInt("days",days).putString("generation",cfg.generation).putString("password",encrypted).commit())
  val manager=WorkManager.getInstance(context)
  val request=PeriodicWorkRequestBuilder<ScheduledBackupWorker>(days.toLong(),TimeUnit.DAYS).setInitialDelay(days.toLong(),TimeUnit.DAYS).build()
  manager.enqueueUniquePeriodicWork(PERIODIC,ExistingPeriodicWorkPolicy.UPDATE,request)
  if(old!=null&&old.folder!=cfg.folder)runCatching{resolver.releasePersistableUriPermission(Uri.parse(old.folder),flags)}
 }
 fun runNow(){
  require(config()!=null&&PlayAccess.permitsScheduledBackup(context))
  WorkManager.getInstance(context).enqueueUniqueWork(NOW,ExistingWorkPolicy.KEEP,OneTimeWorkRequestBuilder<ScheduledBackupWorker>().build())
 }
 fun disable(){
  val old=config()
  check(prefs.edit().clear().commit())
  WorkManager.getInstance(context).cancelUniqueWork(PERIODIC);WorkManager.getInstance(context).cancelUniqueWork(NOW)
  runCatching{secret.delete()}
  old?.let{runCatching{context.contentResolver.releasePersistableUriPermission(Uri.parse(it.folder),Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)}}
 }
 fun permitted(c:BackupSchedule)=config()==c&&PlayAccess.permitsScheduledBackup(context)
 fun status(c:BackupSchedule,ok:Boolean){
  if(config()!=c)return
  val edit=prefs.edit().putBoolean("failed",!ok)
  if(ok)edit.putString("lastSuccess",LocalDateTime.now().withNano(0).toString())
  edit.apply()
 }
 companion object{
  const val PERIODIC="mynest-periodic-backup"
  const val NOW="mynest-backup-now"
  val mutex=Mutex()
 }
}
@Keep class ScheduledBackupWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params){
 override suspend fun doWork():Result=withContext(Dispatchers.IO){
  ScheduledBackup.mutex.withLock{
   val store=ScheduledBackup(applicationContext)
   val cfg=store.config()?:return@withLock Result.success()
   if(!store.permitted(cfg))return@withLock Result.success()
   var password:CharArray?=null
   try{
    password=store.password(cfg)
    val profiles=HomeProfiles.read(applicationContext).homes
    val settings=SettingsRepository(applicationContext).values.first()
    val language=LocaleManagerCompat.getApplicationLocales(applicationContext).toLanguageTags().substringBefore(',')
    val tree=Uri.parse(cfg.folder)
    val parent=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree))
    for(profile in profiles){
    val db=NestDatabase.get(applicationContext,profile.id)
    val filename="MyNest-auto-"+profile.id.take(8)+"-"+LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))+"-"+UUID.randomUUID().toString().take(8)+".mynest"
    writeScheduledBackupDocument(applicationContext,parent,filename,db,password,BackupSettings(settings,language)){
     store.permitted(cfg)
    }
    }
    store.status(cfg,true)
    Result.success()
   }catch(e:CancellationException){throw e}
   catch(_:Exception){store.status(cfg,false);Result.failure()}
   finally{
    password?.fill('\u0000')
   }
  }
 }
}

/** One verified document through the native selected tree; remove only our incomplete output on failure. */
internal suspend fun writeScheduledBackupDocument(
 context:Context,parent:Uri,filename:String,db:NestDatabase,password:CharArray,settings:BackupSettings,
 onCreated:(Uri)->Unit={},permitted:()->Boolean
):Uri{
 check(permitted())
 val uri=DocumentsContract.createDocument(context.contentResolver,parent,"application/octet-stream",filename)?:error("Cannot create backup")
 var complete=false
 try{
  onCreated(uri)
  BackupStore(context,db).export(uri,password,settings)
  currentCoroutineContext().ensureActive()
  check(permitted())
  complete=true
  return uri
 }finally{
  if(!complete)withContext(NonCancellable){runCatching{DocumentsContract.deleteDocument(context.contentResolver,uri)}}
 }
}
