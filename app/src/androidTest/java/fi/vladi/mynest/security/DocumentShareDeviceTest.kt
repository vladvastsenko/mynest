package fi.vladi.mynest.security

import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fi.vladi.mynest.data.DocumentShares
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DocumentShareDeviceTest {
    @Test fun shareProvidesOriginalBytesAndMetadataButCannotBeWritten(){
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val resolver=context.contentResolver
        val original="%PDF-test-original".toByteArray()
        val payload=original.copyOf()
        val uri=DocumentShares.publish(context,"Report.pdf","application/pdf",payload)
        try{
            assertEquals("application/pdf",resolver.getType(uri))
            resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE),null,null,null)!!.use{
                assertTrue(it.moveToFirst())
                assertEquals("Report.pdf",it.getString(0))
                assertEquals(original.size.toLong(),it.getLong(1))
            }
            val fd=resolver.openFileDescriptor(uri,"r")!!
            ParcelFileDescriptor.AutoCloseInputStream(fd).use{assertArrayEquals(original,it.readBytes())}
            assertTrue(runCatching{resolver.openFileDescriptor(uri,"w")?.close()}.isFailure)
            val badUri=uri.buildUpon().appendPath("invalid").build()
            assertTrue(runCatching{resolver.openFileDescriptor(badUri,"r")?.close()}.isFailure)
        }finally{DocumentShares.remove(uri.pathSegments.first())}
        assertTrue(payload.all{it==0.toByte()})
        assertTrue(runCatching{resolver.openFileDescriptor(uri,"r")?.close()}.isFailure)
    }
}
