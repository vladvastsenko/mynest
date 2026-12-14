package fi.vladi.mynest.data

import java.io.InputStream
import java.io.IOException
import java.security.MessageDigest

internal const val CHUNK_BYTES=128*1024
internal const val MAX_DOCUMENT_BYTES=100*1024*1024
internal const val MAX_DRAFT_PHOTO_BYTES=20*1024*1024

internal fun checkedDocumentSize(current:Long,additional:Int):Long{
    require(current>=0&&additional>=0&&current<=MAX_DOCUMENT_BYTES.toLong()-additional){"Document exceeds 100 MiB"}
    return current+additional
}
internal fun MessageDigest.hexDigest():String=digest().joinToString(""){"%02x".format(it)}

/** One cached decrypted block. No full-size allocation or plaintext file. */
internal class DocumentChunkReader(
    val size:Long,private val load:(Int)->ByteArray?
):AutoCloseable{
    init{require(size in 1..MAX_DOCUMENT_BYTES.toLong())}
    private var cachedIndex=-1
    private var cached=ByteArray(0)
    private var closed=false
    @Synchronized fun readAt(offset:Long,target:ByteArray,targetOffset:Int,count:Int):Int{
        check(!closed)
        require(offset>=0&&targetOffset>=0&&count>=0&&count<=target.size-targetOffset)
        if(count==0||offset>=size)return 0
        val total=minOf(count.toLong(),size-offset).toInt()
        var copied=0
        while(copied<total){
            val pos=offset+copied
            val index=(pos/CHUNK_BYTES).toInt()
            val inside=(pos%CHUNK_BYTES).toInt()
            if(index!=cachedIndex){
                cached.fill(0);cachedIndex=-1
                val next=load(index)?:throw IOException("Missing document chunk")
                val expected=minOf(CHUNK_BYTES.toLong(),size-index.toLong()*CHUNK_BYTES).toInt()
                if(next.size!=expected){next.fill(0);throw IOException("Invalid document chunk")}
                cached=next;cachedIndex=index
            }
            val n=minOf(total-copied,cached.size-inside)
            cached.copyInto(target,targetOffset+copied,inside,inside+n)
            copied+=n
        }
        return total
    }
    fun stream():InputStream=object:InputStream(){
        private var position=0L
        private var mark=0L
        private val single=ByteArray(1)
        override fun read():Int=if(read(single,0,1)<0)-1 else single[0].toInt() and 255
        override fun read(b:ByteArray,off:Int,len:Int):Int{
            if(len==0)return 0
            val n=readAt(position,b,off,len)
            if(n==0)return -1
            position+=n;return n
        }
        override fun skip(n:Long):Long=minOf(n.coerceAtLeast(0),size-position).also{position+=it}
        override fun available():Int=(size-position).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        override fun markSupported()=true
        override fun mark(readlimit:Int){mark=position}
        override fun reset(){position=mark}
        override fun close(){single.fill(0);this@DocumentChunkReader.close()}
    }
    @Synchronized override fun close(){closed=true;cached.fill(0);cached=ByteArray(0);cachedIndex=-1}
}
