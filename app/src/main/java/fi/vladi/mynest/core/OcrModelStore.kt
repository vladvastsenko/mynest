package fi.vladi.mynest.core

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import java.security.MessageDigest

internal class OcrModelStore(private val context:Context){
    companion object {
        private const val REV="65727574dfcd264acbb0c3e07860e4e9e9b22185"
        private const val MAX=20*1024*1024L
        private val bundled=setOf("rus","eng","deu","fra")
        private val lock=Mutex()
    }
    private val base get()=File(context.noBackupFilesDir,"ocr-65727574")
    private val metadata by lazy{
        JSONObject(context.assets.open("ocr-models.json").bufferedReader().use{it.readText()}).also{require(it.getString("revision")==REV)}
    }
    private fun model(tag:String)=requireNotNull(ocrLanguages[tag])
    private fun file(model:String)=File(File(base,"tessdata"),"$model.traineddata")
    private fun size(model:String)=metadata.getJSONObject("size").getLong(model).also{require(it in 10001L..MAX)}
    private fun hash(model:String)=metadata.getJSONObject("sha256").getString(model)
    private fun digest(bytes:ByteArray)=bytes.joinToString(""){"%02x".format(it)}
    private fun verified(model:String):Boolean=runCatching{
        val path=file(model)
        if(!path.isFile||path.length()!=size(model))false else{
            val d=MessageDigest.getInstance("SHA-256")
            path.inputStream().use{input->val buf=ByteArray(65536);while(true){val n=input.read(buf);if(n<0)break;d.update(buf,0,n)}}
            digest(d.digest())==hash(model)
        }
    }.getOrDefault(false)
    fun available(tag:String):Boolean=runCatching{val m=model(tag);m in bundled||verified(m)}.getOrDefault(false)
    private suspend fun install(model:String,input:InputStream){
        val job=currentCoroutineContext()
        val path=file(model);check(path.parentFile!!.isDirectory||path.parentFile!!.mkdirs())
        val atomic=AtomicFile(path)
        val out=atomic.startWrite()
        try{
            val d=MessageDigest.getInstance("SHA-256");val buf=ByteArray(65536);var count=0L;val expected=size(model)
            while(true){job.ensureActive();val n=input.read(buf);if(n<0)break;count+=n;require(count<=expected);d.update(buf,0,n);out.write(buf,0,n)}
            require(count==expected&&digest(d.digest())==hash(model))
            job.ensureActive();atomic.finishWrite(out)
        }catch(e:Throwable){atomic.failWrite(out);throw e}
    }
    suspend fun prepareLocal(tag:String):File=withContext(Dispatchers.IO){
        lock.withLock{
            val m=model(tag)
            if(!verified(m)){
                require(m in bundled){"OCR model not installed"}
                context.assets.open("tessdata/$m.traineddata").use{install(m,it)}
            }
            base
        }
    }
    suspend fun download(tag:String)=withContext(Dispatchers.IO){
        lock.withLock{
            val m=model(tag)
            if(verified(m))return@withLock
            if(m in bundled){context.assets.open("tessdata/$m.traineddata").use{install(m,it)};return@withLock}
            val url=URL("https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/$REV/$m.traineddata")
            val conn=url.openConnection() as HttpsURLConnection
            try{
                conn.instanceFollowRedirects=false;conn.connectTimeout=15000;conn.readTimeout=20000
                conn.requestMethod="GET";conn.setRequestProperty("Accept-Encoding","identity")
                require(conn.responseCode==200)
                val length=conn.contentLengthLong
                require(length<0||length==size(m))
                conn.inputStream.use{install(m,it)}
            }finally{conn.disconnect()}
        }
    }
}
