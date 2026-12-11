package fi.vladi.mynest.feature.security
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import fi.vladi.mynest.R
import fi.vladi.mynest.monetization.LocalPremiumUi
import fi.vladi.mynest.security.ScheduledBackup
import kotlinx.coroutines.*

@Composable internal fun ScheduledBackupPanel(context:Context,enabled:Boolean){
 val premium=LocalPremiumUi.current
 val store=remember(context){ScheduledBackup(context)}
 var config by remember{mutableStateOf(store.config())}
 var last by remember{mutableStateOf(store.lastSuccess())}
 var failed by remember{mutableStateOf(store.failed())}
 var folder by remember{mutableStateOf<Uri?>(null)}
 var setup by remember{mutableStateOf(false)}
 var busy by remember{mutableStateOf(false)}
 var error by remember{mutableStateOf(false)}
 var stop by remember{mutableStateOf(false)}
 val scope=rememberCoroutineScope()
 LaunchedEffect(store){while(true){config=store.config();last=store.lastSuccess();failed=store.failed();delay(3000)}}
 val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()){uri->if(uri!=null&&premium.allowed){folder=uri;setup=true}}
 HorizontalDivider()
 Text(stringResource(R.string.auto_backup_title),style=MaterialTheme.typography.titleLarge)
 Text(stringResource(R.string.auto_backup_hint),style=MaterialTheme.typography.bodySmall)
 if(config!=null){
  Text(stringResource(if(config?.days==1)R.string.repeat_daily else R.string.repeat_weekly))
  if(last.isNotBlank())Text(stringResource(R.string.auto_backup_last)+": "+last.replace("T"," "))
  if(failed)Text(stringResource(R.string.sec_backup_failed),color=MaterialTheme.colorScheme.error)
  OutlinedButton(onClick={premium.run{error=!runCatching{store.runNow()}.isSuccess}},enabled=enabled&&!busy){Text(stringResource(R.string.auto_backup_now)+premium.suffix)}
  TextButton(onClick={stop=true},enabled=enabled&&!busy){Text(stringResource(R.string.auto_backup_stop))}
 }
 OutlinedButton(onClick={premium.run{picker.launch(null)}},enabled=enabled&&!busy){Text(stringResource(R.string.auto_backup_folder)+premium.suffix)}
 if(error)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
 if(stop)AlertDialog(onDismissRequest={stop=false},title={Text(stringResource(R.string.auto_backup_stop))},text={Text(stringResource(R.string.auto_backup_hint))},confirmButton={TextButton(onClick={stop=false;error=!runCatching{store.disable()}.isSuccess;config=store.config()}){Text(stringResource(R.string.save))}},dismissButton={TextButton(onClick={stop=false}){Text(stringResource(R.string.back))}})
 if(setup&&folder!=null&&premium.allowed){
  var pass by remember{mutableStateOf("")};var repeat by remember{mutableStateOf("")};var days by remember{mutableIntStateOf(7)}
  AlertDialog(onDismissRequest={if(!busy){setup=false;folder=null}},title={Text(stringResource(R.string.auto_backup_title))},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
   Text(stringResource(R.string.sec_password_hint));Text(stringResource(R.string.auto_backup_password))
   Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){FilterChip(days==1,{days=1},{Text(stringResource(R.string.repeat_daily))},enabled=!busy);FilterChip(days==7,{days=7},{Text(stringResource(R.string.repeat_weekly))},enabled=!busy)}
   OutlinedTextField(pass,{pass=it.take(256)},label={Text(stringResource(R.string.sec_password))},visualTransformation=PasswordVisualTransformation(),singleLine=true,enabled=!busy)
   OutlinedTextField(repeat,{repeat=it.take(256)},label={Text(stringResource(R.string.sec_confirm))},visualTransformation=PasswordVisualTransformation(),singleLine=true,enabled=!busy)
   if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
   if(error)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
  }},confirmButton={TextButton(enabled=!busy&&pass.length in 4..256&&pass==repeat,onClick={
   val chars=pass.toCharArray();val uri=folder?:return@TextButton;busy=true;error=false
   scope.launch{try{store.configure(uri,days,chars);config=store.config();pass="";repeat="";setup=false;folder=null}catch(e:CancellationException){throw e}catch(_:Exception){error=true}finally{chars.fill('\u0000');busy=false}}
  }){Text(stringResource(R.string.save))}},dismissButton={TextButton(onClick={setup=false;folder=null},enabled=!busy){Text(stringResource(R.string.back))}})
 }
}
