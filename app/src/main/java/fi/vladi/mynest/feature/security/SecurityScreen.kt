package fi.vladi.mynest.feature.security

import android.app.Activity
import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import fi.vladi.mynest.R
import fi.vladi.mynest.data.*
import fi.vladi.mynest.security.*
import fi.vladi.mynest.reminders.WarrantyNotifications
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.time.LocalDate

internal suspend fun applyRestoreJournal(context:Context,db:NestDatabase,prefs:SettingsRepository,changeLanguage:(String)->Unit){
 val pending=db.restoreJournal().pending()?:return
 val snapshot=decodeSettings(pending.payload)
 prefs.restore(snapshot.settings)
 withContext(Dispatchers.IO){
  for(name in listOf("calendar-delivery","warranty-delivery","stock-delivery")){
   check(context.getSharedPreferences(name,Context.MODE_PRIVATE).edit().clear().commit())
  }
  val manager=context.getSystemService(NotificationManager::class.java);manager.cancelAll()
 }
 if(AppCompatDelegate.getApplicationLocales().toLanguageTags()!=snapshot.language)changeLanguage(snapshot.language)
 db.restoreJournal().clear()
 WarrantyNotifications.schedule(context)
}
@Composable private fun SecretField(value:String,change:(String)->Unit,label:Int,numeric:Boolean,enabled:Boolean=true){
 OutlinedTextField(value,{text->if(!numeric||text.all{it in '0'..'9'})change(text.take(if(numeric)12 else 256))},label={Text(stringResource(label))},
  singleLine=true,enabled=enabled,visualTransformation=PasswordVisualTransformation(),
  keyboardOptions=KeyboardOptions(keyboardType=if(numeric)KeyboardType.NumberPassword else KeyboardType.Password,autoCorrectEnabled=false),
  modifier=Modifier.fillMaxWidth())
}
@Composable internal fun DeleteDataDialog(activity:Activity,onClose:()->Unit){
 var confirmed by remember{mutableStateOf(false)}
 var failed by remember{mutableStateOf(false)}
 AlertDialog(onDismissRequest=onClose,title={Text(stringResource(R.string.sec_delete_all))},text={Column(Modifier.verticalScroll(rememberScrollState())){
  Text(stringResource(R.string.sec_delete_warning))
  Row(verticalAlignment=Alignment.CenterVertically){Checkbox(confirmed,{confirmed=it});Text(stringResource(R.string.sec_understand))}
  if(failed)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
 }},confirmButton={TextButton(enabled=confirmed,onClick={
  failed=!runCatching{activity.getSystemService(ActivityManager::class.java).clearApplicationUserData()}.getOrDefault(false)
 }){Text(stringResource(R.string.sec_delete_all),color=MaterialTheme.colorScheme.error)}},dismissButton={TextButton(onClick=onClose){Text(stringResource(R.string.back))}})
}
@Composable internal fun UnlockScreen(activity:AppCompatActivity,lock:AppLock,onUnlock:()->Unit){
 var pin by remember{mutableStateOf("")};var failed by remember{mutableStateOf(false)};var busy by remember{mutableStateOf(false)}
 var remaining by remember{mutableLongStateOf(runCatching{lock.remaining()}.getOrDefault(0))}
 var reset by remember{mutableStateOf(false)}
 val scope=rememberCoroutineScope()
 LaunchedEffect(Unit){while(true){remaining=runCatching{lock.remaining()}.getOrDefault(0);delay(500)}}
 if(reset)DeleteDataDialog(activity){reset=false}
 Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(14.dp,Alignment.CenterVertically)){
  Text("MyNest",style=MaterialTheme.typography.headlineLarge)
  Text(stringResource(R.string.sec_locked),style=MaterialTheme.typography.titleLarge)
  SecretField(pin,{pin=it;failed=false},R.string.sec_pin,true,!busy&&remaining==0L)
  if(remaining>0)Text(stringResource(R.string.sec_wait,(remaining+999)/1000))
  else if(failed)Text(stringResource(R.string.sec_wrong_pin),color=MaterialTheme.colorScheme.error)
  Button(enabled=!busy&&remaining==0L&&pin.length in 6..12,onClick={
   val chars=pin.toCharArray();pin="";busy=true
   scope.launch{try{
    val ok=withContext(Dispatchers.IO){lock.verify(chars)}
    if(ok)onUnlock()else failed=true
   }catch(e:CancellationException){throw e}catch(_:Exception){failed=true}finally{chars.fill('\u0000');busy=false}}
  },modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.sec_unlock))}
  if(lock.biometrics&&lock.available(activity))OutlinedButton(enabled=!busy,onClick={
   busy=true;lock.biometricPrompt(activity,false){ok->busy=false;if(ok)onUnlock()else failed=true}
  }){Text(stringResource(R.string.sec_biometric))}
  TextButton(onClick={reset=true},enabled=!busy){Text(stringResource(R.string.sec_forgot))}
  if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
 }
}
@Composable internal fun SecurityScreen(activity:AppCompatActivity,db:NestDatabase,prefs:SettingsRepository,lock:AppLock,modifier:Modifier=Modifier,onChanged:()->Unit,onLock:()->Unit,onRestored:()->Unit){
 val context=activity.applicationContext
 val store=remember(db){BackupStore(context,db)}
 val scope=rememberCoroutineScope()
 var revision by remember{mutableIntStateOf(0)}
 val enabled=remember(revision){lock.enabled};val biometric=remember(revision){lock.biometrics}
 var mode by remember{mutableStateOf("")};var busy by remember{mutableStateOf(false)}
 var result by remember{mutableIntStateOf(0)};var delete by remember{mutableStateOf(false)}
 var pendingPassword by remember{mutableStateOf<CharArray?>(null)}
 DisposableEffect(Unit){onDispose{pendingPassword?.fill('\u0000')}}
 fun runBackup(uri:Uri?,operation:String){
  val restore=operation=="restore"
  val password=pendingPassword;pendingPassword=null
  if(uri==null||password==null){password?.fill('\u0000');return}
  busy=true;result=0
  scope.launch{
   try{
    if(restore){store.restore(uri,password);onRestored()}
    else if(operation=="verify"){store.verify(uri,password);result=R.string.sec_verify_done}
    else{
     val settings=prefs.values.first()
     val language=AppCompatDelegate.getApplicationLocales().toLanguageTags().substringBefore(',')
     store.export(uri,password,BackupSettings(settings,language));result=R.string.sec_backup_done
    }
   }catch(e:CancellationException){throw e}catch(_:Exception){result=when(operation){"restore"->R.string.sec_restore_failed;"verify"->R.string.sec_verify_failed;else->R.string.sec_backup_failed}}
   finally{password.fill('\u0000');busy=false}
  }
 }
 val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){uri->runBackup(uri,"backup")}
 val load=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->runBackup(uri,"restore")}
 val verify=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->runBackup(uri,"verify")}
 if(delete)DeleteDataDialog(activity){delete=false}
 if(mode in setOf("pin","disable","bio","bio_off"))PinEditor(mode,enabled,lock,activity,{mode=""},{revision++;onChanged();mode=""})
 if(mode in setOf("backup","restore","verify"))BackupPasswordDialog(mode,{mode=""}){password->
  val operation=mode;mode="";result=0;pendingPassword?.fill('\u0000');pendingPassword=password
  try{when(operation){"restore"->load.launch(arrayOf("*/*"));"verify"->verify.launch(arrayOf("*/*"));else->save.launch("MyNest-"+LocalDate.now()+".mynest")}}
  catch(_:Exception){pendingPassword?.fill('\u0000');pendingPassword=null;result=R.string.operation_failed}
 }
 Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
  Text(stringResource(R.string.sec_access),style=MaterialTheme.typography.titleLarge)
  Text(stringResource(R.string.sec_pin_hint))
  Button(onClick={mode="pin"},enabled=!busy){Text(stringResource(if(enabled)R.string.sec_change_pin else R.string.sec_set_pin))}
  if(enabled){
   OutlinedButton(onClick={mode="disable"},enabled=!busy){Text(stringResource(R.string.sec_disable_pin))}
   OutlinedButton(onClick={mode=if(biometric)"bio_off" else "bio"},enabled=!busy&&(biometric||lock.available(activity))){Text(stringResource(if(biometric)R.string.sec_disable_bio else R.string.sec_biometric))}
   OutlinedButton(onClick=onLock,enabled=!busy){Text(stringResource(R.string.sec_lock_now))}
   Text(stringResource(R.string.sec_auto_lock),style=MaterialTheme.typography.bodySmall)
  }
  HorizontalDivider()
  Text(stringResource(R.string.sec_backup),style=MaterialTheme.typography.titleLarge)
  Text(stringResource(R.string.sec_backup_hint))
  Button(onClick={mode="backup"},enabled=!busy&&pendingPassword==null){Text(stringResource(R.string.sec_create_backup))}
  OutlinedButton(onClick={mode="restore"},enabled=!busy&&pendingPassword==null){Text(stringResource(R.string.sec_restore))}
  OutlinedButton(onClick={mode="verify"},enabled=!busy&&pendingPassword==null){Text(stringResource(R.string.sec_verify))}
  if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
  if(result!=0)Text(stringResource(result),color=if(result==R.string.sec_backup_done||result==R.string.sec_verify_done)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
  HorizontalDivider()
  OutlinedButton(onClick={delete=true},enabled=!busy&&pendingPassword==null){Text(stringResource(R.string.sec_delete_all),color=MaterialTheme.colorScheme.error)}
 }
}
@Composable private fun PinEditor(mode:String,enabled:Boolean,lock:AppLock,activity:AppCompatActivity,onClose:()->Unit,onDone:()->Unit){
 var current by remember{mutableStateOf("")};var pin by remember{mutableStateOf("")};var repeat by remember{mutableStateOf("")}
 var failed by remember{mutableStateOf(false)};var busy by remember{mutableStateOf(false)}
 var remaining by remember{mutableLongStateOf(runCatching{lock.remaining()}.getOrDefault(0))}
 val scope=rememberCoroutineScope()
 LaunchedEffect(Unit){while(true){remaining=runCatching{lock.remaining()}.getOrDefault(0);delay(500)}}
 val needsCurrent=enabled
 val valid=(!needsCurrent||current.length in 6..12)&&(mode!="pin"||(pin.length in 6..12&&pin==repeat))&&remaining==0L
 AlertDialog(onDismissRequest={if(!busy)onClose()},title={Text(stringResource(R.string.sec_access))},text={Column(Modifier.verticalScroll(rememberScrollState())){
  if(needsCurrent)SecretField(current,{current=it},R.string.sec_pin,true,!busy)
  if(mode=="pin"){SecretField(pin,{pin=it},R.string.sec_new_pin,true,!busy);SecretField(repeat,{repeat=it},R.string.sec_confirm,true,!busy);Text(stringResource(R.string.sec_pin_hint))}
  if(remaining>0)Text(stringResource(R.string.sec_wait,(remaining+999)/1000))
  if(failed)Text(stringResource(R.string.sec_wrong_pin),color=MaterialTheme.colorScheme.error)
 }},confirmButton={TextButton(enabled=valid&&!busy,onClick={
  val old=current.toCharArray();val fresh=pin.toCharArray();current="";pin="";repeat="";busy=true;failed=false
  scope.launch{
   try{
    withContext(Dispatchers.IO){when(mode){
     "pin"->lock.setPin(fresh,if(enabled)old else null)
     "disable"->lock.disable(old)
     "bio_off"->lock.disableBiometrics(old)
     "bio"->require(lock.verify(old))
    }}
    if(mode=="bio")lock.biometricPrompt(activity,true){ok->busy=false;if(ok)onDone()else failed=true}
    else{busy=false;onDone()}
   }catch(e:CancellationException){throw e}catch(_:Exception){failed=true;busy=false}
   finally{old.fill('\u0000');fresh.fill('\u0000')}
  }
 }){Text(stringResource(R.string.save))}},dismissButton={TextButton(enabled=!busy,onClick=onClose){Text(stringResource(R.string.back))}})
}
@Composable private fun BackupPasswordDialog(operation:String,onClose:()->Unit,onGo:(CharArray)->Unit){
 var password by remember{mutableStateOf("")};var repeat by remember{mutableStateOf("")};var confirmed by remember{mutableStateOf(false)}
 val restore=operation=="restore";val creating=operation=="backup"
 val valid=password.length in 12..256&&when(operation){"restore"->confirmed;"verify"->true;else->password==repeat}
 AlertDialog(onDismissRequest=onClose,title={Text(stringResource(when(operation){"restore"->R.string.sec_restore;"verify"->R.string.sec_verify;else->R.string.sec_create_backup}))},text={Column(Modifier.verticalScroll(rememberScrollState())){
  Text(stringResource(R.string.sec_password_hint))
  if(restore){Text(stringResource(R.string.sec_restore_warning));Row(verticalAlignment=Alignment.CenterVertically){Checkbox(confirmed,{confirmed=it});Text(stringResource(R.string.sec_understand))}}
  SecretField(password,{password=it},R.string.sec_password,false)
  if(creating)SecretField(repeat,{repeat=it},R.string.sec_confirm,false)
 }},confirmButton={TextButton(enabled=valid,onClick={val chars=password.toCharArray();password="";repeat="";onGo(chars)}){Text(stringResource(R.string.continue_action))}},dismissButton={TextButton(onClick=onClose){Text(stringResource(R.string.back))}})
}
