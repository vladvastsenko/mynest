package fi.vladi.mynest.core

import android.content.Context
import android.graphics.Bitmap
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class LocalOcr(private val context: Context) {
    companion object { private val engineLock = Mutex() }
    suspend fun recognize(image: Bitmap, languageTag: String): String = withContext(Dispatchers.IO) {
        engineLock.withLock {
            val model = requireNotNull(ocrLanguages[languageTag])
            val base = OcrModelStore(context).prepareLocal(languageTag)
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
