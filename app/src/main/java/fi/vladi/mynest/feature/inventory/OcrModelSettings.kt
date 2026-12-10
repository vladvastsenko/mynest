package fi.vladi.mynest.feature.inventory

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import fi.vladi.mynest.R
import fi.vladi.mynest.core.*
import kotlinx.coroutines.*

@Composable internal fun OcrModelSettings(){
    val context=LocalContext.current.applicationContext
    val store=remember(context){OcrModelStore(context)}
    val scope=rememberCoroutineScope()
    var selected by remember{mutableStateOf(suggestedLanguage(context.resources.configuration.locales[0].language))}
    var open by remember{mutableStateOf(false)}
    var ready by remember(selected){mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var failed by remember{mutableStateOf(false)}
    LaunchedEffect(selected){ready=withContext(Dispatchers.IO){store.available(selected)};failed=false}
    Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
        Text(stringResource(R.string.ocr_language),style=MaterialTheme.typography.titleMedium)
        Box{
            OutlinedButton(onClick={open=true},enabled=!busy){Text(languages.first{it.tag==selected}.label)}
            DropdownMenu(expanded=open,onDismissRequest={open=false},modifier=Modifier.heightIn(max=360.dp)){
                languages.forEach{language->DropdownMenuItem(text={Text(languageFlag(language.tag)+"  "+language.label)},onClick={selected=language.tag;open=false})}
            }
        }
        Text(stringResource(if(ready)R.string.ocr_model_ready else R.string.ocr_model_notice),style=MaterialTheme.typography.bodySmall)
        if(!ready)OutlinedButton(enabled=!busy,onClick={
            busy=true;failed=false
            scope.launch{try{store.download(selected);ready=true}catch(e:CancellationException){throw e}catch(_:Exception){failed=true}finally{busy=false}}
        }){Text(stringResource(R.string.ocr_model_download))}
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(failed)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
    }
}
