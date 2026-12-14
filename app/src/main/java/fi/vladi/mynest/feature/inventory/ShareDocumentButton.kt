package fi.vladi.mynest.feature.inventory

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import fi.vladi.mynest.R
import fi.vladi.mynest.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Locale

internal fun shareFileName(title:String,extension:String):String{
    val ext=extension.lowercase(Locale.ROOT).filter{it.isLetterOrDigit()}.take(10).ifBlank{"bin"}
    val clean=title.map{if(it.isISOControl()||it=='/'||it=='\\'||it==':')'_' else it}.joinToString("").trim().trim('.').take(180).ifBlank{"MyNest"}
    return if(clean.endsWith("."+ext,true)||(ext=="jpg"&&clean.endsWith(".jpeg",true)))clean else "$clean.$ext"
}

internal suspend fun shareDocument(context:Context,store:DocumentStore,document:NestDocument,chooserTitle:String){
    val latest=store.metadata(document.id)
    val extension=when(latest.mime){"application/pdf"->"pdf";"image/jpeg"->"jpg";else->MimeTypeMap.getSingleton().getExtensionFromMimeType(latest.mime)?:"bin"}
    val name=shareFileName(latest.title,extension)
    store.verify(latest)
    val reader=store.chunkReader(latest)
    var token:android.net.Uri?=null
    try{
        val uri=DocumentShares.publish(context.applicationContext,name,latest.mime,reader)
        token=uri
        val send=Intent(Intent.ACTION_SEND).apply{
            type=latest.mime
            putExtra(Intent.EXTRA_STREAM,uri)
            clipData=ClipData.newRawUri(name,uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser=Intent.createChooser(send,chooserTitle).apply{
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if(context !is android.app.Activity)addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }catch(e:Exception){
        token?.let{DocumentShares.remove(it.pathSegments.first());runCatching{context.revokeUriPermission(it,Intent.FLAG_GRANT_READ_URI_PERMISSION)}}
        reader.close()
        throw e
    }
}

@Composable internal fun ShareDocumentButton(document:NestDocument,store:DocumentStore,enabled:Boolean=true,compact:Boolean=false){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val label=stringResource(R.string.share_document)
    var busy by remember(document.id){mutableStateOf(false)}
    var failed by remember(document.id){mutableStateOf(false)}
    val click:()->Unit={if(!busy){busy=true;failed=false;scope.launch{
        try{shareDocument(context,store,document,label)}catch(e:CancellationException){throw e}catch(_:Exception){failed=true}finally{busy=false}
    }}}
    if(compact)IconButton(onClick=click,enabled=enabled&&!busy){
        if(busy)CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp)
        else Icon(Icons.Outlined.Share,contentDescription=label)
    }else OutlinedButton(onClick=click,enabled=enabled&&!busy,modifier=Modifier.fillMaxWidth()){
        if(busy)CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp)else Icon(Icons.Outlined.Share,contentDescription=null)
        Spacer(Modifier.width(8.dp));Text(label)
    }
    if(failed)AlertDialog(onDismissRequest={failed=false},title={Text(stringResource(R.string.operation_failed))},confirmButton={TextButton(onClick={failed=false}){Text(stringResource(R.string.back))}})
}
