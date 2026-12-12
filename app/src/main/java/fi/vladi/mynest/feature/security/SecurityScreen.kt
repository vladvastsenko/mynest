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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import fi.vladi.mynest.R
import fi.vladi.mynest.monetization.LocalPremiumUi
import fi.vladi.mynest.data.*
import fi.vladi.mynest.security.*
import fi.vladi.mynest.reminders.WarrantyNotifications
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.time.LocalDate

internal suspend fun applyRestoreJournal(context:Context,db:NestDatabase,prefs:SettingsRepository,changeLanguage:(String)->Unit,homeId:String=PRIMARY_HOME){
 val pending=db.restoreJournal().pending()?:return
 val snapshot=decodeSettings(pending.payload)
 prefs.restore(snapshot.settings)
 withContext(Dispatchers.IO){
  val calendar=context.getSharedPreferences("calendar-delivery",Context.MODE_PRIVATE)
  val edit=calendar.edit();calendar.all.keys.filter{homeFromNotificationKey(it)==homeId}.forEach{edit.remove(it)};check(edit.commit())
  if(homeId==PRIMARY_HOME)check(context.getSharedPreferences("warranty-delivery",Context.MODE_PRIVATE).edit().clear().commit())
  val stock=context.getSharedPreferences("stock-delivery",Context.MODE_PRIVATE)
  check(stock.edit().putStringSet("delivered",stock.getStringSet("delivered",emptySet()).orEmpty().filterNot{homeFromNotificationKey(it)==homeId}.toSet()).commit())
  val manager=context.getSystemService(NotificationManager::class.java);manager.cancelAll()
 }
 if(AppCompatDelegate.getApplicationLocales().toLanguageTags()!=snapshot.language)changeLanguage(snapshot.language)
 db.restoreJournal().clear()
 WarrantyNotifications.schedule(context)
}
@Composable internal fun SecretField(value:String,change:(String)->Unit,label:Int,enabled:Boolean=true){
 var visible by remember{mutableStateOf(false)}
 val lifecycle=LocalLifecycleOwner.current.lifecycle
 DisposableEffect(lifecycle){
  val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_STOP)visible=false}
  lifecycle.addObserver(observer)
  onDispose{lifecycle.removeObserver(observer)}
 }
 LaunchedEffect(enabled){if(!enabled)visible=false}
 OutlinedTextField(value,{change(it.take(256))},label={Text(stringResource(label))},
  enabled=enabled,singleLine=true,visualTransformation=if(visible&&enabled)VisualTransformation.None else PasswordVisualTransformation(),
  keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password,autoCorrectEnabled=false),
  trailingIcon={IconButton(onClick={visible=!visible},enabled=enabled){
   Icon(if(visible&&enabled)Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
    contentDescription=stringResource(if(visible&&enabled)R.string.sec_hide_password else R.string.sec_show_password))
  }},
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
 var failed by remember{mutableStateOf(false)};var busy by remember{mutableStateOf(false)}
 var reset by remember{mutableStateOf(false)}
 if(reset)DeleteDataDialog(activity){reset=false}
 Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(14.dp,Alignment.CenterVertically)){
  Text("MyNest",style=MaterialTheme.typography.headlineLarge)
  Text(stringResource(R.string.sec_locked),style=MaterialTheme.typography.titleLarge)
  Text(stringResource(R.string.sec_device_hint))
  if(failed)Text(stringResource(R.string.sec_auth_failed),color=MaterialTheme.colorScheme.error)
  Button(enabled=!busy&&lock.available(),onClick={
   busy=true;failed=false
   lock.unlock{ok->busy=false;if(ok)onUnlock()else failed=true}
  },modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.sec_unlock))}
  TextButton(onClick={reset=true},enabled=!busy){Text(stringResource(R.string.sec_delete_all))}
  if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
 }
}
@Composable internal fun SecurityScreen(activity:AppCompatActivity,db:NestDatabase,prefs:SettingsRepository,lock:AppLock,modifier:Modifier=Modifier,onChanged:()->Unit,onLock:()->Unit,homeId:String=PRIMARY_HOME,onRestored:()->Unit){
 val premium=LocalPremiumUi.current
 val context=activity.applicationContext
 val store=remember(db){BackupStore(context,db)}
 val scope=rememberCoroutineScope()
 var revision by remember{mutableIntStateOf(0)}
 val enabled=remember(revision){lock.enabled}
 var authenticating by remember{mutableStateOf(false)}
 var authFailed by remember{mutableStateOf(false)}
 var mode by remember{mutableStateOf("")};var busy by remember{mutableStateOf(false)}
 var result by remember{mutableIntStateOf(0)};var delete by remember{mutableStateOf(false)}
 var pendingPassword by remember{mutableStateOf<CharArray?>(null)}
 DisposableEffect(Unit){onDispose{pendingPassword?.fill('\u0000')}}
 fun runBackup(uri:Uri?,operation:String){
  val restore=operation=="restore"
  val password=pendingPassword;pendingPassword=null
  if(uri==null||password==null||operation=="backup"&&!premium.allowed){password?.fill('\u0000');return}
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
 if(mode in setOf("backup","restore","verify")&&(mode!="backup"||premium.allowed))BackupPasswordDialog(mode,{mode=""}){password->
  val operation=mode;mode="";result=0;pendingPassword?.fill('\u0000');pendingPassword=password
  try{when(operation){"restore"->load.launch(arrayOf("*/*"));"verify"->verify.launch(arrayOf("*/*"));else->save.launch("MyNest-"+homeId.take(8)+"-"+LocalDate.now()+".mynest")}}
  catch(_:Exception){pendingPassword?.fill('\u0000');pendingPassword=null;result=R.string.operation_failed}
 }
 Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
  Text(stringResource(R.string.sec_access),style=MaterialTheme.typography.titleLarge)
  Text(stringResource(R.string.sec_device_hint))
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
   Text(stringResource(R.string.sec_biometric),modifier=Modifier.weight(1f))
   Switch(checked=enabled,onCheckedChange={value->
    authenticating=true;authFailed=false
    lock.configure(value){ok->authenticating=false;authFailed=!ok;if(ok){revision++;onChanged()}}
   },enabled=!busy&&!authenticating&&pendingPassword==null&&lock.available())
  }
  if(authenticating)LinearProgressIndicator(Modifier.fillMaxWidth())
  if(authFailed)Text(stringResource(R.string.sec_auth_failed),color=MaterialTheme.colorScheme.error)
  if(enabled){
   OutlinedButton(onClick=onLock,enabled=!busy&&!authenticating){Text(stringResource(R.string.sec_lock_now))}
   Text(stringResource(R.string.sec_auto_lock),style=MaterialTheme.typography.bodySmall)
  }
  HorizontalDivider()
  Text(stringResource(R.string.sec_backup),style=MaterialTheme.typography.titleLarge)
  Text(stringResource(R.string.sec_backup_hint))
  Text(stringResource(R.string.premium_home_backup_hint)+" · "+homeId.take(8),style=MaterialTheme.typography.bodySmall)
  Button(onClick={premium.run{mode="backup"}},enabled=!busy&&!authenticating&&pendingPassword==null){Text(stringResource(R.string.sec_create_backup)+premium.suffix)}
  OutlinedButton(onClick={mode="restore"},enabled=!busy&&!authenticating&&pendingPassword==null){Text(stringResource(R.string.sec_restore))}
  OutlinedButton(onClick={mode="verify"},enabled=!busy&&!authenticating&&pendingPassword==null){Text(stringResource(R.string.sec_verify))}
  if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
  if(result!=0)Text(stringResource(result),color=if(result==R.string.sec_backup_done||result==R.string.sec_verify_done)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
  ScheduledBackupPanel(context,enabled=!busy&&!authenticating&&pendingPassword==null)
  HorizontalDivider()
  OutlinedButton(onClick={delete=true},enabled=!busy&&!authenticating&&pendingPassword==null){Text(stringResource(R.string.sec_delete_all),color=MaterialTheme.colorScheme.error)}
 }
}
@Composable private fun BackupPasswordDialog(operation:String,onClose:()->Unit,onGo:(CharArray)->Unit){
 var password by remember{mutableStateOf("")};var repeat by remember{mutableStateOf("")};var confirmed by remember{mutableStateOf(false)}
 val restore=operation=="restore";val creating=operation=="backup"
 val valid=password.length in 4..256&&when(operation){"restore"->confirmed;"verify"->true;else->password==repeat}
 AlertDialog(onDismissRequest=onClose,title={Text(stringResource(when(operation){"restore"->R.string.sec_restore;"verify"->R.string.sec_verify;else->R.string.sec_create_backup}))},text={Column(Modifier.verticalScroll(rememberScrollState())){
  Text(stringResource(R.string.sec_password_hint))
  if(restore){Text(stringResource(R.string.sec_restore_warning));Row(verticalAlignment=Alignment.CenterVertically){Checkbox(confirmed,{confirmed=it});Text(stringResource(R.string.sec_understand))}}
  SecretField(password,{password=it},R.string.sec_password)
  if(creating)SecretField(repeat,{repeat=it},R.string.sec_confirm)
 }},confirmButton={TextButton(enabled=valid,onClick={val chars=password.toCharArray();password="";repeat="";onGo(chars)}){Text(stringResource(R.string.continue_action))}},dismissButton={TextButton(onClick=onClose){Text(stringResource(R.string.back))}})
}
