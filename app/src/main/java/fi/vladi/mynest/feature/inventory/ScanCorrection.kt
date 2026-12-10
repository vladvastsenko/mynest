package fi.vladi.mynest.feature.inventory

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import fi.vladi.mynest.R
import fi.vladi.mynest.core.*
import fi.vladi.mynest.data.*
import kotlinx.coroutines.*
import kotlin.math.min

internal fun rectify(source:Bitmap,points:List<ScanPoint>,rotation:Int,contrast:Boolean):Bitmap {
    val (w,h)=rectifiedSize(points,source.width,source.height)
    val from=points.flatMap{listOf(it.x*source.width,it.y*source.height)}.toFloatArray()
    val to=floatArrayOf(0f,0f,w.toFloat(),0f,w.toFloat(),h.toFloat(),0f,h.toFloat())
    val matrix=Matrix()
    check(matrix.setPolyToPoly(from,0,to,0,4))
    val corrected=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
    try{
        val canvas=AndroidCanvas(corrected)
        canvas.drawColor(android.graphics.Color.WHITE)
        val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if(contrast){
            val color=ColorMatrix().apply{setSaturation(0f)}
            color.postConcat(ColorMatrix(floatArrayOf(1.35f,0f,0f,0f,-30f,0f,1.35f,0f,0f,-30f,0f,0f,1.35f,0f,-30f,0f,0f,0f,1f,0f)))
            paint.colorFilter=ColorMatrixColorFilter(color)
        }
        canvas.drawBitmap(source,matrix,paint)
        if(rotation==0)return corrected
        return Bitmap.createBitmap(corrected,0,0,w,h,Matrix().apply{postRotate(rotation.toFloat())},true).also{if(it!==corrected)corrected.recycle()}
    }catch(e:Exception){corrected.recycle();throw e}
}
@Composable internal fun ScanCorrection(doc:NestDocument,store:DocumentStore,page:Int,onClose:()->Unit,onRecognize:suspend (Bitmap)->Unit){
    var bitmap by remember{mutableStateOf<Bitmap?>(null)}
    var points by remember{mutableStateOf(fullQuad)}
    var rotation by remember{mutableIntStateOf(0)}
    var contrast by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var failed by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    LaunchedEffect(doc.id,page){
        try{bitmap=store.preview(doc,page,2400)}catch(e:CancellationException){throw e}catch(_:Exception){failed=true}
    }
    Dialog(onDismissRequest={if(!busy)onClose()},properties=DialogProperties(usePlatformDefaultWidth=false)){
        Surface(Modifier.fillMaxSize().safeDrawingPadding()){
            Column(Modifier.fillMaxSize().padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text(stringResource(R.string.correct_scan),style=MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.scan_corners),style=MaterialTheme.typography.bodySmall)
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center){
                    val image=bitmap
                    if(image!=null){
                        val ratio=image.width.toFloat()/image.height
                        val w=minOf(maxWidth.value,maxHeight.value*ratio).dp
                        val h=(w.value/ratio).dp
                        Box(Modifier.size(w,h)){
                            Image(image.asImageBitmap(),doc.title,Modifier.fillMaxSize(),contentScale=ContentScale.FillBounds)
                            Canvas(Modifier.fillMaxSize().pointerInput(doc.id,page){
                                var index=0
                                detectDragGestures(onDragStart={pos->
                                    index=points.indices.minByOrNull{i->(Offset(points[i].x*size.width,points[i].y*size.height)-pos).getDistance()}?:0
                                }){change,drag->
                                    change.consume()
                                    val old=points[index]
                                    val updated=points.toMutableList()
                                    updated[index]=ScanPoint((old.x+drag.x/size.width).coerceIn(0f,1f),(old.y+drag.y/size.height).coerceIn(0f,1f))
                                    if(validQuad(updated))points=updated
                                }
                            }){
                                val p=points.map{Offset(it.x*size.width,it.y*size.height)}
                                p.indices.forEach{i->drawLine(Color(0xFF35D399),p[i],p[(i+1)%4],3.dp.toPx());drawCircle(Color.White,9.dp.toPx(),p[i]);drawCircle(Color(0xFF247756),6.dp.toPx(),p[i])}
                            }
                        }
                    }else if(!failed)CircularProgressIndicator()
                }
                Row(verticalAlignment=Alignment.CenterVertically){
                    TextButton(onClick={points=fullQuad;rotation=0;contrast=false},enabled=!busy){Text(stringResource(R.string.reset_layout))}
                    TextButton(onClick={rotation=(rotation+90)%360},enabled=!busy){Text(stringResource(R.string.rotate_scan)+" "+rotation+"°")}
                }
                Row(verticalAlignment=Alignment.CenterVertically){
                    Checkbox(checked=contrast,onCheckedChange={contrast=it},enabled=!busy)
                    Text(stringResource(R.string.scan_contrast))
                }
                if(failed)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
                if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
                Button(enabled=bitmap!=null&&!busy,onClick={
                    val source=bitmap?:return@Button
                    val quad=points.toList();val angle=rotation;val enhance=contrast
                    busy=true;failed=false
                    scope.launch{
                        try{
                            val corrected=withContext(Dispatchers.Default){rectify(source,quad,angle,enhance)}
                            try{onRecognize(corrected)}finally{corrected.recycle()}
                            onClose()
                        }catch(e:CancellationException){throw e}catch(_:Exception){failed=true}catch(_:LinkageError){failed=true}finally{busy=false}
                    }
                },modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.recognize_text))}
                TextButton(onClick=onClose,enabled=!busy){Text(stringResource(R.string.back))}
            }
        }
    }
}
