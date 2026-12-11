package fi.vladi.mynest.feature.home
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import fi.vladi.mynest.R
import fi.vladi.mynest.data.*
import fi.vladi.mynest.monetization.LocalPremiumUi
import kotlinx.coroutines.*

@Composable internal fun HomeProfilesScreen(context:Context,snapshot:ProfileSnapshot,modifier:Modifier=Modifier,onManualChange:()->Unit){
 val premium=LocalPremiumUi.current
 var editing by rememberSaveable{mutableStateOf<String?>(null)}
 var busy by remember{mutableStateOf(false)}
 var failed by remember{mutableStateOf(false)}
 val scope=rememberCoroutineScope()
 fun work(action:()->Unit,changing:Boolean=false){
  if(busy)return
  busy=true;failed=false
  if(changing)onManualChange()
  scope.launch{try{withContext(Dispatchers.IO){action()};editing=null}catch(e:CancellationException){throw e}catch(_:Exception){failed=true}finally{busy=false}}
 }
 if(editing!=null){
  val existing=snapshot.homes.firstOrNull{it.id==editing}
  var title by rememberSaveable(editing){mutableStateOf(existing?.title.orEmpty())}
  AlertDialog(onDismissRequest={if(!busy)editing=null},title={Text(stringResource(R.string.premium_homes))},text={
   Column{OutlinedTextField(title,{title=it.take(100)},label={Text(stringResource(R.string.item_title))},enabled=!busy,singleLine=true);if(failed)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)}
  },confirmButton={TextButton(enabled=!busy&&title.isNotBlank()&&(existing!=null||premium.allowed),onClick={if(existing!=null)work({HomeProfiles.rename(context,existing.id,title)})else premium.run{work({HomeProfiles.create(context,title)},true)}}){Text(stringResource(R.string.save))}},dismissButton={TextButton(onClick={editing=null},enabled=!busy){Text(stringResource(R.string.back))}})
 }
 LazyColumn(modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
  item{Text(stringResource(R.string.premium_homes_hint));Text(snapshot.homes.size.toString()+" / "+MAX_HOMES)}
  if(busy)item{LinearProgressIndicator(Modifier.fillMaxWidth())}
  if(failed)item{Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)}
  items(snapshot.homes,key={it.id}){p->
   Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=if(p.id==snapshot.activeId)MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)){
    Column(Modifier.padding(12.dp)){
     Text(p.title.ifBlank{stringResource(R.string.my_home)},style=MaterialTheme.typography.titleLarge)
     Text(p.id.take(8),style=MaterialTheme.typography.labelSmall)
     if(p.id==snapshot.activeId)Text(stringResource(R.string.h_active))
     else Button(onClick={work({HomeProfiles.select(context,p.id)},true)},enabled=!busy){Text(stringResource(R.string.open_record))}
     TextButton(onClick={editing=p.id},enabled=!busy){Text(stringResource(R.string.edit))}
    }
   }
  }
  item{Button(onClick={premium.run{editing=""}},enabled=!busy&&snapshot.homes.size<MAX_HOMES,modifier=Modifier.fillMaxWidth()){Text("+ "+stringResource(R.string.premium_homes)+premium.suffix)}}
  item{Text(stringResource(R.string.premium_home_backup_hint),style=MaterialTheme.typography.bodySmall)}
 }
}
