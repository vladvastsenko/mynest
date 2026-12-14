package fi.vladi.mynest.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.BufferedInputStream
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.os.Handler
import android.os.HandlerThread
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.OsConstants
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.ensureActive
import java.security.MessageDigest
import java.util.UUID
import kotlin.coroutines.coroutineContext

class DocumentStore(private val context: Context, private val db: NestDatabase) {
    private val dao = db.inventory()
    private fun detectMime(input:InputStream):String{
        val buffered=BufferedInputStream(input)
        buffered.mark(8)
        val header=ByteArray(5)
        var count=0
        while(count<header.size){val n=buffered.read(header,count,header.size-count);if(n<=0)break;count+=n}
        buffered.reset()
        if(count==5&&header.contentEquals("%PDF-".toByteArray()))return "application/pdf"
        val options=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        BitmapFactory.decodeStream(buffered,null,options)
        require(options.outWidth>0&&options.outHeight>0&&options.outMimeType?.startsWith("image/")==true)
        return options.outMimeType!!
    }
    suspend fun import(uri:Uri,assetId:String?=null):String=withContext(Dispatchers.IO){
        val resolver=context.contentResolver
        val title=resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE),null,null,null)?.use{
            if(it.moveToFirst()){
                val size=it.getColumnIndex(OpenableColumns.SIZE)
                if(size>=0&&!it.isNull(size)&&it.getLong(size)>0)require(it.getLong(size)<=MAX_DOCUMENT_BYTES)
                val name=it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if(name>=0)it.getString(name)else null
            }else null
        }.orEmpty().take(240)
        val mime=resolver.openInputStream(uri)?.use(::detectMime)?:error("No document stream")
        resolver.openInputStream(uri)?.use{importStream(it,title,mime,assetId)}?:error("No document stream")
    }
    suspend fun importBytes(bytes:ByteArray,title:String,assetId:String?=null):String=withContext(Dispatchers.IO){
        require(bytes.size in 1..MAX_DOCUMENT_BYTES)
        val mime=ByteArrayInputStream(bytes).use(::detectMime)
        ByteArrayInputStream(bytes).use{importStream(it,title,mime,assetId)}
    }
    /** Store incrementally in the encrypted database; rollback a partial import on any error. */
    internal suspend fun importStream(input:InputStream,title:String,mime:String,assetId:String?=null):String=withContext(Dispatchers.IO){
        require(mime=="application/pdf"||mime.startsWith("image/"))
        db.withTransaction{
            val pending=NestDocument(title=title.ifBlank{"MyNest"},mime=mime,sha256="pending:"+UUID.randomUUID(),byteCount=0,category=if(mime.startsWith("image/"))"photo" else "other")
            dao.insertDocument(pending)
            val buffer=ByteArray(CHUNK_BYTES)
            val digest=MessageDigest.getInstance("SHA-256")
            var size=0L
            var position=0
            try{
                while(true){
                    coroutineContext.ensureActive()
                    var used=0
                    while(used<buffer.size){
                        val n=input.read(buffer,used,buffer.size-used)
                        if(n<0)break
                        if(n==0){val one=input.read();if(one<0)break;buffer[used++]=one.toByte()}else used+=n
                        checkedDocumentSize(size,used)
                    }
                    if(used==0)break
                    size=checkedDocumentSize(size,used)
                    digest.update(buffer,0,used)
                    val chunk=buffer.copyOf(used)
                    try{dao.insertChunk(DocumentChunk(pending.id,position++,chunk))}finally{chunk.fill(0)}
                    if(used<buffer.size)break
                }
                require(size>0)
                val hash=digest.hexDigest()
                val existing=dao.byHash(hash)
                val id=if(existing!=null){
                    dao.deleteDocument(pending.id);existing.id
                }else{
                    dao.updateDocument(pending.copy(title=title.ifBlank{hash.take(12)},sha256=hash,byteCount=size));pending.id
                }
                if(assetId!=null)dao.link(AssetDocument(assetId,id))
                id
            }finally{buffer.fill(0)}
        }
    }
    suspend fun metadata(id:String):NestDocument=dao.document(id)?:error("Document not found")

    /** Check the identity on block loads, including after an archive restore. */
    internal fun chunkReader(document:NestDocument)=DocumentChunkReader(document.byteCount){position->
        runBlocking(Dispatchers.IO){
            val current=dao.document(document.id)
            require(current!=null&&current.sha256==document.sha256&&current.byteCount==document.byteCount)
            dao.chunk(document.id,position)
        }
    }
    internal suspend fun verify(document:NestDocument)=withContext(Dispatchers.IO){
        db.withTransaction{
            require(document.byteCount in 1..MAX_DOCUMENT_BYTES.toLong())
            val latest=dao.document(document.id)
            require(latest!=null&&latest.sha256==document.sha256&&latest.byteCount==document.byteCount)
            val digest=MessageDigest.getInstance("SHA-256")
            var offset=0L
            while(offset<document.byteCount){
                coroutineContext.ensureActive()
                val part=dao.chunk(document.id,(offset/CHUNK_BYTES).toInt())?:error("Missing document chunk")
                try{
                    require(part.size==minOf(CHUNK_BYTES.toLong(),document.byteCount-offset).toInt())
                    digest.update(part);offset+=part.size
                }finally{part.fill(0)}
            }
            check(digest.hexDigest()==document.sha256)
        }
    }
    // Compatibility for callers explicitly requesting bytes. Large document flows below are streamed.
    suspend fun read(document:NestDocument):ByteArray=withContext(Dispatchers.IO){
        db.withTransaction{
            require(document.byteCount in 1..MAX_DOCUMENT_BYTES.toLong())
            val latest=dao.document(document.id)
            require(latest!=null&&latest.sha256==document.sha256&&latest.byteCount==document.byteCount)
            val result=ByteArray(document.byteCount.toInt())
            val digest=MessageDigest.getInstance("SHA-256")
            try{
                var offset=0
                while(offset<result.size){
                    coroutineContext.ensureActive()
                    val part=dao.chunk(document.id,offset/CHUNK_BYTES)?:error("Missing document chunk")
                    try{
                        require(part.size==minOf(CHUNK_BYTES,result.size-offset))
                        digest.update(part);part.copyInto(result,offset);offset+=part.size
                    }finally{part.fill(0)}
                }
                check(digest.hexDigest()==document.sha256)
                result
            }catch(e:Exception){result.fill(0);throw e}
        }
    }
    suspend fun preview(document:NestDocument,page:Int=0,maxSide:Int=1600):Bitmap=withContext(Dispatchers.IO){
        if(document.mime=="application/pdf"){
            withPdf(document){renderer->
                require(page in 0 until renderer.pageCount)
                renderer.openPage(page).use{p->
                    val scale=maxSide.toFloat()/maxOf(p.width,p.height)
                    val image=Bitmap.createBitmap((p.width*scale).toInt().coerceAtLeast(1),(p.height*scale).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888)
                    try{image.eraseColor(android.graphics.Color.WHITE);p.render(image,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);image}
                    catch(e:Exception){image.recycle();throw e}
                }
            }
        }else{
            val options=BitmapFactory.Options().apply{inJustDecodeBounds=true}
            chunkReader(document).stream().use{BitmapFactory.decodeStream(it,null,options)}
            require(options.outWidth>0&&options.outHeight>0)
            var sample=1
            while(maxOf(options.outWidth,options.outHeight)/sample>maxSide)sample*=2
            val decoded=chunkReader(document).stream().use{BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply{inSampleSize=sample})}?:error("Invalid image")
            val exif=runCatching{chunkReader(document).stream().use{ExifInterface(it)}}.getOrNull()
            val matrix=Matrix().apply{
                if(exif?.isFlipped==true)postScale(-1f,1f)
                if(exif!=null)postRotate(exif.rotationDegrees.toFloat())
            }
            if(matrix.isIdentity)decoded else Bitmap.createBitmap(decoded,0,0,decoded.width,decoded.height,matrix,true).also{if(it!==decoded)decoded.recycle()}
        }
    }
    private fun <T> withPdf(document:NestDocument,block:(PdfRenderer)->T):T{
        val reader=chunkReader(document)
        val thread=HandlerThread("mynest-pdf").apply{start()}
        return try{
            val storage=context.getSystemService(StorageManager::class.java)
            val fd=storage.openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY,object:ProxyFileDescriptorCallback(){
                override fun onGetSize():Long=reader.size
                override fun onRead(offset:Long,size:Int,data:ByteArray):Int=try{reader.readAt(offset,data,0,minOf(size,data.size))}catch(_:Exception){throw ErrnoException("read",OsConstants.EIO)}
                override fun onRelease(){reader.close()}
            },Handler(thread.looper))
            val renderer=try{PdfRenderer(fd)}catch(e:Exception){fd.close();throw e}
            renderer.use(block)
        }finally{reader.close();thread.quitSafely()}
    }
    suspend fun pageCount(document:NestDocument):Int=withContext(Dispatchers.IO){
        if(document.mime!="application/pdf")1 else withPdf(document){it.pageCount}
    }
    suspend fun export(document:NestDocument,uri:Uri)=withContext(Dispatchers.IO){
        verify(document)
        chunkReader(document).stream().use{input->
            context.contentResolver.openOutputStream(uri,"wt")?.use{out->
                val buffer=ByteArray(CHUNK_BYTES)
                try{while(true){coroutineContext.ensureActive();val n=input.read(buffer);if(n<0)break;out.write(buffer,0,n)}}finally{buffer.fill(0)}
            }?:error("No output stream")
        }
    }
}
