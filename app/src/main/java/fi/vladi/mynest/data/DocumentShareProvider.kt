package fi.vladi.mynest.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.SystemClock
import android.os.storage.StorageManager
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.OsConstants
import java.io.FileNotFoundException
import java.util.UUID

/** Explicit outgoing shares only. Plaintext never goes into a cache file.
 * Grants are read-only and token-scoped; tokens die on expiry or process death.
 */
internal object DocumentShares {
    private const val TTL_MS=10L*60*1000
    private const val MAX_BYTES=2L*MAX_DOCUMENT_BYTES
    internal class Payload(val name:String,val mime:String,val bytes:ByteArray,val expires:Long){
        var closed=false
        @Synchronized fun size():Long{
            if(closed||SystemClock.elapsedRealtime()>=expires)throw ErrnoException("share",OsConstants.EIO)
            return bytes.size.toLong()
        }
        @Synchronized fun read(offset:Long,size:Int,data:ByteArray):Int{
            val length=size()
            if(offset<0)throw ErrnoException("share",OsConstants.EINVAL)
            if(offset>=length)return 0
            val n=minOf(size.toLong(),data.size.toLong(),length-offset).toInt()
            bytes.copyInto(data,0,offset.toInt(),offset.toInt()+n)
            return n
        }
        @Synchronized fun clear(){closed=true;bytes.fill(0)}
    }
    private val entries=linkedMapOf<String,Payload>()
    private val handler=Handler(Looper.getMainLooper())
    @Synchronized fun publish(context:Context,name:String,mime:String,bytes:ByteArray):Uri{
        require(bytes.size in 1..MAX_DOCUMENT_BYTES)
        entries.keys.toList().forEach{key->if(entries.getValue(key).expires<=SystemClock.elapsedRealtime())remove(key)}
        while(entries.isNotEmpty()&&entries.values.sumOf{it.bytes.size.toLong()}+bytes.size>MAX_BYTES)remove(entries.keys.first())
        val key=UUID.randomUUID().toString()
        val uri=Uri.Builder().scheme("content").authority(context.packageName+".document-share").appendPath(key).appendPath(name).build()
        entries[key]=Payload(name,mime,bytes,SystemClock.elapsedRealtime()+TTL_MS)
        handler.postDelayed({remove(key);runCatching{context.applicationContext.revokeUriPermission(uri,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)}},TTL_MS)
        return uri
    }
    @Synchronized fun remove(key:String){entries.remove(key)?.clear()}
    @Synchronized fun get(uri:Uri):Payload?{
        if(uri.pathSegments.size!=2)return null
        val key=uri.pathSegments[0]
        val entry=entries[key]?:return null
        if(entry.expires<=SystemClock.elapsedRealtime()){remove(key);return null}
        return entry.takeIf{it.name==uri.pathSegments[1]}
    }
}

class DocumentShareProvider:ContentProvider(){
    override fun onCreate()=true
    override fun getType(uri:Uri):String?=DocumentShares.get(uri)?.mime
    override fun query(uri:Uri,projection:Array<out String>?,selection:String?,selectionArgs:Array<out String>?,sortOrder:String?):Cursor{
        val columns=projection?.toList()?.toTypedArray()?:arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE)
        val cursor=MatrixCursor(columns)
        val entry=DocumentShares.get(uri)?:return cursor
        val size=runCatching{entry.size()}.getOrNull()?:return cursor
        cursor.addRow(columns.map{when(it){OpenableColumns.DISPLAY_NAME->entry.name;OpenableColumns.SIZE->size;else->null}}.toTypedArray())
        return cursor
    }
    override fun openFile(uri:Uri,mode:String):ParcelFileDescriptor{
        if(mode!="r")throw FileNotFoundException("Read only")
        val entry=DocumentShares.get(uri)?:throw FileNotFoundException("Share expired")
        val thread=HandlerThread("mynest-share").apply{start()}
        return try{
            val storage=requireNotNull(context).getSystemService(StorageManager::class.java)
            storage.openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY,object:ProxyFileDescriptorCallback(){
                override fun onGetSize():Long=entry.size()
                override fun onRead(offset:Long,size:Int,data:ByteArray):Int=entry.read(offset,size,data)
                override fun onRelease(){thread.quitSafely()}
            },Handler(thread.looper))
        }catch(e:Exception){thread.quitSafely();throw FileNotFoundException("Unable to open share")}
    }
    override fun insert(uri:Uri,values:ContentValues?):Uri?=throw UnsupportedOperationException()
    override fun delete(uri:Uri,selection:String?,selectionArgs:Array<out String>?):Int=throw UnsupportedOperationException()
    override fun update(uri:Uri,values:ContentValues?,selection:String?,selectionArgs:Array<out String>?):Int=throw UnsupportedOperationException()
}
