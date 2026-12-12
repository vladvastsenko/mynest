package fi.vladi.mynest.core

import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer

/** Local barcode decoding, including sideways photographs and inverted codes. */
internal fun decodeBarcodePixels(pixels:IntArray,width:Int,height:Int):String {
    require(width>0&&height>0&&pixels.size==width*height)
    val hints=mapOf(DecodeHintType.TRY_HARDER to true,DecodeHintType.ALSO_INVERTED to true)
    fun read(rgb:IntArray,w:Int,h:Int):String =
        validStockBarcode(MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(w,h,rgb))),hints).text).also{require(it.isNotBlank())}
    try{return read(pixels,width,height)}catch(_:ReaderException){}
    val rotated=IntArray(pixels.size)
    for(y in 0 until height)for(x in 0 until width)rotated[x*height+(height-1-y)]=pixels[y*width+x]
    return read(rotated,height,width)
}
