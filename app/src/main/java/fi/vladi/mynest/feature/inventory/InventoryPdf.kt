package fi.vladi.mynest.feature.inventory

import android.content.Context
import android.net.Uri
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import fi.vladi.mynest.R
import fi.vladi.mynest.core.formatMoneyMinor
import fi.vladi.mynest.data.Asset
import fi.vladi.mynest.data.InventoryDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** User-requested, unencrypted export; nothing is staged in the app cache. */
internal suspend fun exportInventory(context: Context, dao: InventoryDao, assets: List<Asset>, uri: Uri) = withContext(Dispatchers.IO) {
    val pdf = PdfDocument()
    var page: PdfDocument.Page? = null
    try {
        val normal = TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize=12f; color=Color.BLACK; typeface=Typeface.create("sans-serif",Typeface.NORMAL) }
        val heading = TextPaint(normal).apply { textSize=17f; typeface=Typeface.create("sans-serif",Typeface.BOLD) }
        var number=0
        var y=40f
        fun nextPage() {
            page?.let { pdf.finishPage(it) }
            page = null
            number++
            page=pdf.startPage(PdfDocument.PageInfo.Builder(595,842,number).create())
            y=40f
            page!!.canvas.drawText(number.toString(),535f,815f,normal)
        }
        fun line(text:String, paint:TextPaint=normal) {
            if(text.isBlank()) return
            val layout=StaticLayout.Builder.obtain(text,0,text.length,paint,515)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(true).build()
            var startLine=0
            while(startLine<layout.lineCount) {
                if(page==null || y>=785f) nextPage()
                val top=layout.getLineTop(startLine)
                var endLine=startLine
                while(endLine<layout.lineCount && y+layout.getLineTop(endLine+1)-top<=790f) endLine++
                if(endLine==startLine){nextPage();continue}
                val height=layout.getLineTop(endLine)-top
                val canvas:Canvas=page!!.canvas
                canvas.save()
                canvas.clipRect(40f,y,555f,y+height)
                canvas.translate(40f,y-top)
                layout.draw(canvas)
                canvas.restore()
                y+=height+5
                startLine=endLine
            }
        }
        fun field(label:Int,value:String){if(value.isNotBlank())line(context.getString(label)+": "+value)}
        nextPage()
        line("MyNest — "+context.getString(R.string.assets),heading)
        for(asset in assets) {
            if(y>700f)nextPage()
            line(asset.title,heading)
            field(R.string.item_category,asset.category)
            field(R.string.manufacturer,asset.manufacturer)
            field(R.string.model,asset.model)
            field(R.string.serial,asset.serial)
            field(R.string.purchase_date,asset.purchased)
            field(R.string.shop,asset.shop)
            field(R.string.price,formatMoneyMinor(asset.priceMinor,asset.currency).takeIf{it.isNotBlank()}?.let{it+" "+asset.currency}.orEmpty())
            field(R.string.storage_place,asset.location)
            field(R.string.notes,asset.notes)
            for(w in dao.warranties(asset.id).first()) field(R.string.warranty_end,w.endsOn)
            for(doc in dao.documentsFor(asset.id).first()) field(R.string.documents,doc.title)
            y+=14
        }
        page?.let{pdf.finishPage(it)}
        page = null
        context.contentResolver.openOutputStream(uri,"wt")?.use{pdf.writeTo(it)} ?: error("No export stream")
    } finally {
        try { page?.let { pdf.finishPage(it) } } finally { pdf.close() }
    }
}
