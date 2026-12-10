package fi.vladi.mynest.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.os.Handler
import android.os.HandlerThread
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

internal const val CHUNK_BYTES = 128 * 1024
internal const val MAX_DOCUMENT_BYTES = 20 * 1024 * 1024
class DocumentStore(private val context: Context, private val db: NestDatabase) {
    private val dao = db.inventory()
    suspend fun import(uri: Uri, assetId: String? = null): String = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val title = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }.orEmpty().take(240)
        val output = ByteArrayOutputStream()
        resolver.openInputStream(uri)?.use { stream ->
            val buffer = ByteArray(CHUNK_BYTES)
            while (true) {
                val n = stream.read(buffer)
                if (n < 0) break
                require(output.size() + n <= MAX_DOCUMENT_BYTES)
                output.write(buffer, 0, n)
            }
        } ?: error("No document stream")
        val bytes = output.toByteArray()
        try { importBytes(bytes, title, assetId) } finally { bytes.fill(0) }
    }
    suspend fun importBytes(bytes: ByteArray, title: String, assetId: String? = null): String = withContext(Dispatchers.IO) {
        require(bytes.size in 1..MAX_DOCUMENT_BYTES)
        run {
            require(bytes.isNotEmpty())
            val mime = if (bytes.size >= 5 && bytes.copyOfRange(0,5).contentEquals("%PDF-".toByteArray())) "application/pdf"
            else {
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                require(options.outWidth > 0 && options.outHeight > 0 && options.outMimeType?.startsWith("image/") == true)
                options.outMimeType!!
            }
            val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            db.withTransaction {
                val existing = dao.byHash(hash)
                val document = existing ?: NestDocument(title = title.ifBlank { hash.take(12) }, mime = mime, sha256 = hash, byteCount = bytes.size.toLong(), category = if (mime.startsWith("image/")) "photo" else "other")
                if (existing == null) {
                    dao.insertDocument(document)
                    for (offset in bytes.indices step CHUNK_BYTES) {
                        dao.insertChunk(DocumentChunk(document.id, offset / CHUNK_BYTES, bytes.copyOfRange(offset, minOf(offset + CHUNK_BYTES, bytes.size))))
                    }
                }
                if (assetId != null) dao.link(AssetDocument(assetId, document.id))
                document.id
            }
        }
    }
    suspend fun metadata(id:String):NestDocument = dao.document(id) ?: error("Document not found")
    suspend fun read(document: NestDocument): ByteArray = db.withTransaction {
        require(document.byteCount in 1..MAX_DOCUMENT_BYTES.toLong())
        val result = ByteArray(document.byteCount.toInt())
        for (offset in result.indices step CHUNK_BYTES) {
            val part = dao.chunk(document.id, offset / CHUNK_BYTES) ?: error("Missing document chunk")
            require(part.size == minOf(CHUNK_BYTES, result.size - offset))
            part.copyInto(result, offset)
        }
        val hash = MessageDigest.getInstance("SHA-256").digest(result).joinToString("") { "%02x".format(it) }
        check(hash == document.sha256)
        result
    }
    suspend fun preview(document: NestDocument, page: Int = 0, maxSide: Int = 1600): Bitmap = withContext(Dispatchers.IO) {
        val bytes = read(document)
        try {
            if (document.mime == "application/pdf") {
                withPdf(bytes) { renderer ->
                    require(page in 0 until renderer.pageCount)
                    renderer.openPage(page).use { p ->
                        val scale = maxSide.toFloat() / maxOf(p.width, p.height)
                        val image = Bitmap.createBitmap((p.width * scale).toInt().coerceAtLeast(1), (p.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                        image.eraseColor(android.graphics.Color.WHITE)
                        p.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        image
                    }
                }
            } else {
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                require(options.outWidth > 0 && options.outHeight > 0)
                var sample = 1
                while (maxOf(options.outWidth, options.outHeight) / sample > maxSide) sample *= 2
                val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: error("Invalid image")
                val exif = runCatching { ExifInterface(ByteArrayInputStream(bytes)) }.getOrNull()
                val matrix = Matrix().apply {
                    if (exif?.isFlipped == true) postScale(-1f, 1f)
                    if (exif != null) postRotate(exif.rotationDegrees.toFloat())
                }
                if (matrix.isIdentity) decoded
                else Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also { if(it !== decoded) decoded.recycle() }
            }
        } finally { bytes.fill(0) }
    }
    private fun <T> withPdf(bytes:ByteArray, block:(PdfRenderer)->T):T {
        val thread = HandlerThread("mynest-pdf").apply { start() }
        return try {
            val storage = context.getSystemService(StorageManager::class.java)
            val fd = storage.openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, object : ProxyFileDescriptorCallback() {
                override fun onGetSize(): Long = bytes.size.toLong()
                override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
                    if (offset >= bytes.size || offset < 0) return 0
                    val count = minOf(size, data.size, bytes.size - offset.toInt())
                    bytes.copyInto(data, 0, offset.toInt(), offset.toInt() + count)
                    return count
                }
                override fun onRelease() = Unit
            }, Handler(thread.looper))
            val renderer = try { PdfRenderer(fd) } catch (e: Exception) { fd.close(); throw e }
            renderer.use(block)
        } finally { thread.quitSafely() }

    }
    suspend fun pageCount(document:NestDocument):Int = withContext(Dispatchers.IO) {
        if(document.mime!="application/pdf") 1 else {
            val bytes=read(document)
            try { withPdf(bytes){it.pageCount} } finally { bytes.fill(0) }
        }
    }
    suspend fun export(document: NestDocument, uri: Uri) = withContext(Dispatchers.IO) {
        val bytes = read(document)
        try { context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: error("No output stream") }
        finally { bytes.fill(0) }
    }
}
