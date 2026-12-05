package fi.vladi.mynest.core

import android.content.Context
import android.graphics.Bitmap
import android.util.AtomicFile
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

class LocalOcr(private val context: Context) {
    companion object { private val engineLock = Mutex() }
    suspend fun recognize(image: Bitmap, languageTag: String): String = withContext(Dispatchers.IO) {
        engineLock.withLock {
            val model = requireNotNull(ocrLanguages[languageTag])
            val base = File(context.noBackupFilesDir, "ocr-65727574")
            val dir = File(base, "tessdata")
            check(dir.isDirectory || dir.mkdirs())
            val file = File(dir, "$model.traineddata")
            if (!file.isFile || file.length() < 10000) {
                val atomic = AtomicFile(file)
                val output = atomic.startWrite()
                try {
                    context.assets.open("tessdata/$model.traineddata").use { it.copyTo(output) }
                    atomic.finishWrite(output)
                } catch (e: Exception) { atomic.failWrite(output); throw e }
            }
            val api = TessBaseAPI()
            try {
                check(api.init(base.absolutePath, model, TessBaseAPI.OEM_LSTM_ONLY))
                api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
                api.setImage(image)
                api.getUTF8Text().orEmpty().trim()
            } finally { api.recycle() }
        }
    }
}
