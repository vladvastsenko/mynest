package fi.vladi.mynest.feature.stock
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fi.vladi.mynest.R
import fi.vladi.mynest.monetization.LocalPremiumUi
import fi.vladi.mynest.core.*
import fi.vladi.mynest.data.*
import androidx.room.withTransaction
import fi.vladi.mynest.feature.finance.*
import fi.vladi.mynest.feature.inventory.CapturePhoto
import fi.vladi.mynest.feature.inventory.GalleryPhotoButton
import fi.vladi.mynest.feature.inventory.readGalleryBytes
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*
import java.time.LocalDate
import java.util.UUID

internal fun decodeStockCode(bytes:ByteArray):String {
    val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
    BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
    require(bounds.outWidth>0&&bounds.outHeight>0)
    var sample=1
    while(maxOf(bounds.outWidth,bounds.outHeight)/sample>2400)sample*=2
    val bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{inSampleSize=sample})?:error("Invalid image")
    try{
        val pixels=IntArray(bitmap.width*bitmap.height)
        bitmap.getPixels(pixels,0,bitmap.width,0,0,bitmap.width,bitmap.height)
        return decodeBarcodePixels(pixels,bitmap.width,bitmap.height)
    }finally{bitmap.recycle()}
}
@Composable fun StockScreen(db:NestDatabase,modifier:Modifier=Modifier,initialRecord:String="",onCompleted:()->Unit={}){
    val premium=LocalPremiumUi.current
    val dao=remember(db){db.stock()}
    val products by remember(dao){dao.products()}.collectAsStateWithLifecycle(emptyList())
    val batches by remember(dao){dao.batches()}.collectAsStateWithLifecycle(emptyList())
    val moves by remember(dao){dao.movements()}.collectAsStateWithLifecycle(emptyList())
    var selected by rememberSaveable{mutableStateOf(initialRecord)}
    var search by rememberSaveable{mutableStateOf("")}
    var mode by rememberSaveable{mutableStateOf("")}
    var prefill by rememberSaveable{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var error by rememberSaveable{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    val product=products.firstOrNull{it.id==selected}
    fun work(action:suspend()->Unit){if(!busy){busy=true;error=false;scope.launch{
        try{action()}catch(e:CancellationException){throw e}catch(_:Exception){error=true}finally{busy=false}
    }}}
    val context=LocalContext.current.applicationContext
    suspend fun applyCode(bytes:ByteArray){
        try{
            val code=withContext(Dispatchers.Default){decodeStockCode(bytes)}
            val found=dao.byBarcode(code)
            if(found==null){selected="";prefill=code;mode="edit"}else{selected=found.id;mode=""}
        }catch(e:CancellationException){throw e}catch(_:Exception){mode="";throw IllegalStateException("Barcode not recognized")}
        finally{bytes.fill(0)}
    }
    val gallery:(android.net.Uri)->Unit={uri->mode="";work{applyCode(readGalleryBytes(context,uri))}}
    BackHandler(selected.isNotBlank()||mode.isNotBlank()){if(!busy){if(mode.isNotBlank())mode="" else selected=""}}
    if(mode=="scan"){
        CapturePhoto(onCancel={mode=""},onGallery=gallery,modifier=modifier,onCaptured={bytes->work{applyCode(bytes)}})
        return
    }
    if(mode=="edit")ProductEditor(product,prefill,onClose={mode=""},onSave={p,cost->work{db.withTransaction{dao.saveProduct(p);db.saveRecordCost("stock-product",p.id,"supplies",p.id,p.title,cost)};onCompleted();selected=p.id;prefill="";mode=""}})
    if(product!=null&&(mode=="receive"||mode=="consume"))MovementEditor(product,mode=="receive",onClose={mode=""},onReceive={b,cost->work{db.withTransaction{dao.receive(b);db.saveRecordCost("stock-batch",b.id,"supplies",product.id,product.title,cost)};mode=""}},onConsume={q->work{dao.consume(product.id,q,LocalDate.now().toString());mode=""}})
    if(mode=="delete"&&product!=null)AlertDialog(onDismissRequest={mode=""},title={Text(stringResource(R.string.delete))},text={Text(stringResource(R.string.confirm_delete))},confirmButton={TextButton(onClick={work{dao.deleteProduct(product.id);selected="";mode=""}}){Text(stringResource(R.string.delete))}},dismissButton={TextButton(onClick={mode=""}){Text(stringResource(R.string.back))}})
    LazyColumn(modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        if(busy)item{LinearProgressIndicator(Modifier.fillMaxWidth())}
        if(error)item{Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)}
        if(product==null){
            item{Button(onClick={selected="";prefill="";mode="edit"},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("+ "+stringResource(R.string.add_asset))}}
            item{OutlinedButton(onClick={mode="scan"},enabled=!busy){Text(stringResource(R.string.s_barcode)+" · "+stringResource(R.string.scan))};GalleryPhotoButton(enabled=!busy,onPhoto=gallery);SField(search,{search=it},R.string.search)}
            items(products.filter{p->listOf(p.title,p.category,p.location,p.barcode.orEmpty()).any{it.contains(search,true)}},key={it.id}){p->
                Card(onClick={selected=p.id},modifier=Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){
                    Text(p.title,style=MaterialTheme.typography.titleMedium)
                    Text(listOf(p.category,p.location,stockText(stockTotal(batches,p.id))+" "+p.unit).filter{it.isNotBlank()}.joinToString(" · "))
                    if(stockLow(stockTotal(batches,p.id),p.minimum))Text(stringResource(R.string.s_low),color=MaterialTheme.colorScheme.error)
                }}
            }
        }else{
            val p=product
            val lots=batches.filter{it.productId==p.id}
            item{
                Text(p.title,style=MaterialTheme.typography.headlineSmall)
                Text(listOf(p.category,p.location,p.barcode.orEmpty()).filter{it.isNotBlank()}.joinToString(" · "))
                Text(stockText(stockTotal(batches,p.id))+" "+p.unit,style=MaterialTheme.typography.titleLarge)
                if(stockLow(stockTotal(batches,p.id),p.minimum))Text(stringResource(R.string.s_low),color=MaterialTheme.colorScheme.error)
                if(premium.allowed){
                    val days=stockDepletionDays(p.id,stockTotal(batches,p.id),moves,LocalDate.now())
                    Text(stringResource(R.string.premium_stock_forecast)+": "+(days?.let{LocalDate.now().plusDays(it).toString()}?:stringResource(R.string.smart_no_history)),style=MaterialTheme.typography.bodyMedium)
                }else OutlinedButton(onClick=premium.open){Text(stringResource(R.string.premium_stock_forecast)+" · Premium")}
                Row{TextButton(onClick={prefill="";mode="edit"},enabled=!busy){Text(stringResource(R.string.edit))};TextButton(onClick={mode="delete"},enabled=!busy){Text(stringResource(R.string.delete))}}
                if(stockLow(stockTotal(batches,p.id),p.minimum))OutlinedButton(onClick={work{db.addShortage(p.id)}},enabled=!busy){Text(stringResource(R.string.s_to_shopping))}
                Button(onClick={mode="receive"},enabled=!busy){Text("+ "+stringResource(R.string.s_receive))}
                OutlinedButton(onClick={mode="consume"},enabled=!busy&&stockTotal(batches,p.id).signum()>0){Text("− "+stringResource(R.string.s_consume))}
            }
            item{Text(stringResource(R.string.s_batches),style=MaterialTheme.typography.titleLarge)}
            items(lots.filter{stockAmount(it.quantity).signum()>0}.sortedBy{it.expires.ifBlank{"9999-12-31"}},key={it.id}){b->
                Card{Column(Modifier.fillMaxWidth().padding(12.dp)){
                    Text(b.quantity+" "+p.unit)
                    Text(stringResource(R.string.purchase_date)+": "+b.received)
                    if(b.expires.isNotBlank())Text(stringResource(R.string.expiry_date)+": "+b.expires,color=if(LocalDate.parse(b.expires)<LocalDate.now())MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                }}
            }
            item{Text(stringResource(R.string.v_history),style=MaterialTheme.typography.titleLarge)}
            items(moves.filter{it.productId==p.id},key={it.id}){m->Text(m.date+" · "+(if(stockAmountSigned(m.delta)>0)"+" else "")+m.delta+" "+p.unit)}
            item{TextButton(onClick={selected=""}){Text(stringResource(R.string.back))}}
        }
    }
}
private fun stockAmountSigned(s:String)=s.toBigDecimal().signum()
@Composable private fun SField(value:String,change:(String)->Unit,label:Int){OutlinedTextField(value,change,label={Text(stringResource(label))},singleLine=true,modifier=Modifier.fillMaxWidth())}
@Composable private fun ProductEditor(p:StockProduct?,prefill:String,onClose:()->Unit,onSave:(StockProduct,RecordCost)->Unit){
    val id=rememberSaveable{p?.id?:UUID.randomUUID().toString()}
    val recordCost=rememberCostDraft("stock-product",id)
    var name by rememberSaveable{mutableStateOf(p?.title.orEmpty())}
    var category by rememberSaveable{mutableStateOf(p?.category.orEmpty())}
    var location by rememberSaveable{mutableStateOf(p?.location.orEmpty())}
    var unit by rememberSaveable{mutableStateOf(p?.unit.orEmpty())}
    var minimum by rememberSaveable{mutableStateOf(p?.minimum?:"0")}
    var barcode by rememberSaveable{mutableStateOf(p?.barcode?:prefill)}
    var camera by rememberSaveable{mutableStateOf(false)}
    var scanning by remember{mutableStateOf(false)}
    var scanFailed by rememberSaveable{mutableStateOf(false)}
    val context=LocalContext.current.applicationContext
    val scope=rememberCoroutineScope()
    fun scan(source:suspend()->ByteArray){
        if(scanning)return
        camera=false;scanning=true;scanFailed=false
        scope.launch{
            try{
                val bytes=source()
                try{barcode=withContext(Dispatchers.Default){decodeStockCode(bytes)}}finally{bytes.fill(0)}
            }catch(e:CancellationException){throw e}catch(_:Exception){scanFailed=true}
            finally{scanning=false}
        }
    }
    val gallery:(android.net.Uri)->Unit={uri->scan{readGalleryBytes(context,uri)}}
    val result=runCatching{require(name.isNotBlank()&&unit.isNotBlank());StockProduct(id,name.trim(),category.trim(),location.trim(),unit.trim(),stockText(stockAmount(minimum)),validStockBarcode(barcode).ifBlank{null})}.getOrNull()
    if(camera){
        Dialog(onDismissRequest={camera=false},properties=DialogProperties(usePlatformDefaultWidth=false,dismissOnBackPress=false,dismissOnClickOutside=false)){
            Surface(Modifier.fillMaxSize()){
                CapturePhoto(onCancel={camera=false},onGallery=gallery,modifier=Modifier.safeDrawingPadding(),onCaptured={bytes->scan{bytes}})
            }
        }
    }else AlertDialog(onDismissRequest={if(!scanning)onClose()},title={Text(stringResource(R.string.supplies))},text={Column(Modifier.verticalScroll(rememberScrollState())){
        SField(name,{name=it},R.string.item_title);SField(category,{category=it},R.string.item_category);SField(location,{location=it},R.string.storage_place);SField(unit,{unit=it},R.string.units);SField(minimum,{minimum=it},R.string.s_minimum)
        OutlinedTextField(barcode,{barcode=it;scanFailed=false},label={Text(stringResource(R.string.s_barcode))},singleLine=true,enabled=!scanning,modifier=Modifier.fillMaxWidth())
        OutlinedButton(onClick={scanFailed=false;camera=true},enabled=!scanning,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.s_barcode)+" · "+stringResource(R.string.take_photo))}
        GalleryPhotoButton(enabled=!scanning,modifier=Modifier.fillMaxWidth(),onPhoto=gallery)
        if(scanning)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(scanFailed)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
        RecordCostFields(recordCost,!scanning)
    }},confirmButton={TextButton(onClick={result?.let{p->recordCost.value?.let{onSave(p,it)}}},enabled=result!=null&&recordCost.value!=null&&!scanning){Text(stringResource(R.string.save))}},dismissButton={TextButton(onClick=onClose,enabled=!scanning){Text(stringResource(R.string.back))}})
}
@Composable private fun MovementEditor(p:StockProduct,receive:Boolean,onClose:()->Unit,onReceive:(StockBatch,RecordCost)->Unit,onConsume:(String)->Unit){
    val id=rememberSaveable{UUID.randomUUID().toString()}
    val recordCost=rememberCostDraft("stock-batch",id)
    var quantity by rememberSaveable{mutableStateOf("")}
    var date by rememberSaveable{mutableStateOf(LocalDate.now().toString())}
    var expiry by rememberSaveable{mutableStateOf("")}
    var days by rememberSaveable{mutableStateOf("3")}
    val result=runCatching{val q=stockAmount(quantity);require(q.signum()>0);val d=LocalDate.parse(date);val e=parseIsoDate(expiry);val n=days.toInt();require(n in 0..3650);StockBatch(id,p.id,d.toString(),e?.toString().orEmpty(),stockText(q),n)}.getOrNull()
    AlertDialog(onDismissRequest=onClose,title={Text(stringResource(if(receive)R.string.s_receive else R.string.s_consume))},text={Column(Modifier.verticalScroll(rememberScrollState())){
        Text(p.title+" · "+p.unit);SField(quantity,{quantity=it},R.string.receipt_quantity)
        if(receive){SField(date,{date=it},R.string.purchase_date);SField(expiry,{expiry=it},R.string.expiry_date);Text("YYYY-MM-DD");SField(days,{days=it},R.string.reminder_days);RecordCostFields(recordCost)}
    }},confirmButton={TextButton(onClick={result?.let{batch->if(receive)recordCost.value?.let{onReceive(batch,it)}else onConsume(batch.quantity)}},enabled=result!=null&&(!receive||recordCost.value!=null)){Text(stringResource(R.string.save))}},dismissButton={TextButton(onClick=onClose){Text(stringResource(R.string.back))}})
}
