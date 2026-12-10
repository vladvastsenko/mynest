package fi.vladi.mynest.feature.inventory

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.view.Surface
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import fi.vladi.mynest.R
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Composable internal fun CapturePhoto(onCancel:()->Unit,onGallery:((android.net.Uri)->Unit)?=null,modifier:Modifier=Modifier,onCaptured:(ByteArray)->Unit) {
    val context=LocalContext.current
    val owner=LocalLifecycleOwner.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED) }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted=it}
    val view=remember { PreviewView(context).apply { implementationMode=PreviewView.ImplementationMode.COMPATIBLE } }
    val capture=remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build() }
    var ready by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val main=remember(context){ContextCompat.getMainExecutor(context)}
    val latestCapture by rememberUpdatedState(onCaptured)
    val worker=remember { Executors.newSingleThreadExecutor() }
    val mounted=remember { AtomicBoolean(true) }
    DisposableEffect(worker) { onDispose { mounted.set(false); worker.shutdown() } }
    DisposableEffect(granted,owner) {
        var active=true
        var provider:ProcessCameraProvider?=null
        val preview=Preview.Builder().build()
        if(granted) {
            val future=ProcessCameraProvider.getInstance(context)
            future.addListener({
                if(active) {
                    try {
                        provider=future.get()
                        preview.surfaceProvider=view.surfaceProvider
                        provider!!.bindToLifecycle(owner,CameraSelector.DEFAULT_BACK_CAMERA,preview,capture)
                        ready=true
                    } catch(_:Exception){error=true}
                }
            },main)
        }
        onDispose { active=false; ready=false; provider?.unbind(preview,capture) }
    }
    BackHandler { if(!busy) onCancel() }
    Column(modifier.fillMaxSize().padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        if(granted) AndroidView(factory={view},modifier=Modifier.weight(1f).fillMaxWidth())
        else {
            Spacer(Modifier.weight(1f))
            Text(stringResource(R.string.camera_permission))
            Button(onClick={permission.launch(Manifest.permission.CAMERA)}){Text(stringResource(R.string.continue_action))}
        }
        if(error) Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
        Button(enabled=granted&&ready&&!busy,onClick={
            busy=true;error=false
            capture.targetRotation=view.display?.rotation ?: Surface.ROTATION_0
            capture.takePicture(worker,object:ImageCapture.OnImageCapturedCallback(){
                override fun onCaptureSuccess(image:ImageProxy) {
                    try {
                        val raw=image.toBitmap()
                        try {
                            val scale=minOf(1f,2400f/maxOf(raw.width,raw.height))
                            val matrix=Matrix().apply{postRotate(image.imageInfo.rotationDegrees.toFloat());postScale(scale,scale)}
                            val transformed=Bitmap.createBitmap(raw,0,0,raw.width,raw.height,matrix,true)
                            try {
                                val out=ByteArrayOutputStream()
                                check(transformed.compress(Bitmap.CompressFormat.JPEG,92,out))
                                val bytes=out.toByteArray()
                                main.execute { if(mounted.get()) { busy=false;latestCapture(bytes) } else bytes.fill(0) }
                            } finally { if(transformed!==raw) transformed.recycle() }
                        } finally { raw.recycle() }
                    } catch(_:Exception){main.execute{if(mounted.get()){busy=false;error=true}}}
                    finally {image.close()}
                }
                override fun onError(exception:ImageCaptureException){main.execute{busy=false;error=true}}
            })
        },modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.take_photo))}
        if(onGallery!=null)GalleryPhotoButton(enabled=!busy,modifier=Modifier.fillMaxWidth(),onPhoto=onGallery)
        OutlinedButton(onClick=onCancel,enabled=!busy,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.back))}
    }
}
