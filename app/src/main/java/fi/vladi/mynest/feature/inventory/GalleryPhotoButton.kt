package fi.vladi.mynest.feature.inventory

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import fi.vladi.mynest.R
import fi.vladi.mynest.data.MAX_DRAFT_PHOTO_BYTES
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

@Composable internal fun GalleryPhotoButton(enabled:Boolean=true,modifier:Modifier=Modifier,onPhoto:(Uri)->Unit){
    val latest by rememberUpdatedState(onPhoto)
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()){uri->uri?.let(latest)}
    OutlinedButton(onClick={picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))},enabled=enabled,modifier=modifier){
        Text(stringResource(R.string.from_gallery))
    }
}
internal suspend fun readGalleryBytes(context:Context,uri:Uri):ByteArray=withContext(Dispatchers.IO){
    require(uri.scheme=="content")
    val output=ByteArrayOutputStream()
    val buffer=ByteArray(65536)
    context.contentResolver.openInputStream(uri)?.use{input->
        while(true){
            val n=input.read(buffer)
            if(n<0)break
            require(output.size()+n<=MAX_DRAFT_PHOTO_BYTES)
            output.write(buffer,0,n)
        }
    }?:error("Cannot read photo")
    output.toByteArray().also{require(it.isNotEmpty())}
}
