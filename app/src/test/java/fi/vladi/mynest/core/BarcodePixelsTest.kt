package fi.vladi.mynest.core

import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import org.junit.Assert.assertEquals
import org.junit.Test

class BarcodePixelsTest {
    @Test fun ean13AndSidewaysPhoto(){
        val code="5901234123457"
        val m=MultiFormatWriter().encode(code,BarcodeFormat.EAN_13,320,120)
        val pixels=IntArray(m.width*m.height){i->if(m[i%m.width,i/m.width])0xff000000.toInt() else 0xffffffff.toInt()}
        assertEquals(code,decodeBarcodePixels(pixels,m.width,m.height))
        val sideways=IntArray(pixels.size)
        for(y in 0 until m.height)for(x in 0 until m.width)sideways[x*m.height+m.height-1-y]=pixels[y*m.width+x]
        assertEquals(code,decodeBarcodePixels(sideways,m.height,m.width))
    }
    @Test fun qrCode(){
        val code="MyNest-stock-001"
        val m=MultiFormatWriter().encode(code,BarcodeFormat.QR_CODE,160,160)
        val pixels=IntArray(m.width*m.height){i->if(m[i%m.width,i/m.width])0xff000000.toInt() else 0xffffffff.toInt()}
        assertEquals(code,decodeBarcodePixels(pixels,m.width,m.height))
    }
}
