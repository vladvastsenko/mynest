package fi.vladi.mynest.feature.inventory

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import fi.vladi.mynest.R
import fi.vladi.mynest.data.*
import kotlinx.coroutines.CancellationException

@Composable internal fun FullDocumentViewer(doc:NestDocument,store:DocumentStore,page:Int,count:Int,onPage:(Int)->Unit,onClose:()->Unit){
    Dialog(onDismissRequest=onClose,properties=DialogProperties(usePlatformDefaultWidth=false)){
        Surface(Modifier.fillMaxSize().safeDrawingPadding()){
            Column {
                Row(Modifier.fillMaxWidth().padding(8.dp),verticalAlignment=Alignment.CenterVertically){
                    TextButton(onClick=onClose){Text(stringResource(R.string.back))}
                    Text(doc.title,modifier=Modifier.weight(1f),maxLines=1)
                    ShareDocumentButton(doc,store,compact=true)
                }
                var bitmap by remember(page,doc.id){mutableStateOf<Bitmap?>(null)}
                var failed by remember(page,doc.id){mutableStateOf(false)}
                LaunchedEffect(doc.id,page){
                    try{bitmap=store.preview(doc,page,2400)}catch(e:CancellationException){throw e}catch(_:Exception){failed=true}
                }
                var scale by remember(page){mutableFloatStateOf(1f)}
                var x by remember(page){mutableFloatStateOf(0f)}
                var y by remember(page){mutableFloatStateOf(0f)}
                Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().pointerInput(page){
                    detectTransformGestures{_,pan,zoom,_ ->
                        scale=(scale*zoom).coerceIn(1f,5f)
                        val mx=size.width*(scale-1f)/2
                        val my=size.height*(scale-1f)/2
                        x=(x+pan.x).coerceIn(-mx,mx);y=(y+pan.y).coerceIn(-my,my)
                    }
                },contentAlignment=Alignment.Center){
                    bitmap?.let{Image(it.asImageBitmap(),doc.title,Modifier.fillMaxSize().graphicsLayer(scaleX=scale,scaleY=scale,translationX=x,translationY=y),contentScale=ContentScale.Fit)}
                    if(bitmap==null){if(failed)Text(stringResource(R.string.preview_unavailable))else CircularProgressIndicator()}
                }
                if(count>1)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically){
                    TextButton(onClick={onPage(page-1)},enabled=page>0){Text("‹")}
                    Text("${page+1} / $count")
                    TextButton(onClick={onPage(page+1)},enabled=page+1<count){Text("›")}
                }
            }
        }
    }
}
