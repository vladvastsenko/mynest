package fi.vladi.mynest.feature.stock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.room.withTransaction
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import android.graphics.BitmapFactory
import androidx.compose.ui.platform.LocalContext
import fi.vladi.mynest.feature.inventory.CapturePhoto
import fi.vladi.mynest.feature.inventory.GalleryPhotoButton
import fi.vladi.mynest.feature.inventory.readGalleryBytes
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fi.vladi.mynest.R
import fi.vladi.mynest.monetization.LocalPremiumUi
import fi.vladi.mynest.core.*
import fi.vladi.mynest.data.*
import fi.vladi.mynest.feature.finance.*
import kotlinx.coroutines.*
import java.util.UUID

@Composable internal fun ShoppingScreen(db:NestDatabase,modifier:Modifier=Modifier,initialRecord:String="",onStock:(String)->Unit,onDocument:(String)->Unit){
 val premium=LocalPremiumUi.current
 val context=LocalContext.current.applicationContext
 val store=remember(db,context){DocumentStore(context,db)}
 val labels by remember(db){db.finance().labels()}.collectAsStateWithLifecycle(emptyList())
 val documents by remember(db){db.inventory().documents()}.collectAsStateWithLifecycle(emptyList())
 val receiptLinks=labels.filter{it.sourceKey.startsWith(SHOPPING_RECEIPT_PREFIX)&&it.receiptId!=null}.associate{it.sourceKey.removePrefix(SHOPPING_RECEIPT_PREFIX) to it.receiptId!!}
 var receiptTarget by rememberSaveable{mutableStateOf<String?>(null)}
 var cameraTarget by rememberSaveable{mutableStateOf<String?>(null)}
 val receiptTitle=stringResource(R.string.receipt_category)
 val items by remember(db){db.shopping().items()}.collectAsStateWithLifecycle(emptyList())
 val preferences by remember(db){db.home().preferences()}.collectAsStateWithLifecycle(emptyList())
 var tab by rememberSaveable{mutableIntStateOf(0)}
 var recordFilter by rememberSaveable{mutableStateOf(initialRecord)}
 var listFilter by rememberSaveable{mutableStateOf<String?>(null)}
 var filterOpen by remember{mutableStateOf(false)}
 var editing by rememberSaveable{mutableStateOf<String?>(null)}
 var receiving by rememberSaveable{mutableStateOf<String?>(null)}
 var deleting by rememberSaveable{mutableStateOf<String?>(null)}
 var busy by remember{mutableStateOf(false)}
 var failed by remember{mutableStateOf(false)}
 val scope=rememberCoroutineScope()
 fun work(action:suspend()->Unit){if(!busy){busy=true;failed=false;scope.launch{try{action()}catch(e:CancellationException){throw e}catch(_:Exception){failed=true}finally{busy=false}}}}
 suspend fun attachReceipt(id:String,bytes:ByteArray){
  try{
   db.withTransaction{
    val purchase=db.shopping().get(id)?:error("Missing purchase")
    val doc=store.importBytes(bytes,(receiptTitle+" · "+purchase.title).take(240))
    db.attachShoppingReceipt(id,doc)
   }
   receiptTarget=null;cameraTarget=null
  }finally{bytes.fill(0)}
 }
 val galleryReceipt:(String,android.net.Uri)->Unit={id,uri->cameraTarget=null;work{attachReceipt(id,readGalleryBytes(context,uri))}}
 cameraTarget?.let{id->
  CapturePhoto(onCancel={cameraTarget=null},onGallery={uri->galleryReceipt(id,uri)},modifier=modifier,onCaptured={bytes->
   cameraTarget=null
   if(busy)bytes.fill(0) else work{attachReceipt(id,bytes)}
  })
  return
 }
 receiptTarget?.let{id->
  AlertDialog(onDismissRequest={if(!busy)receiptTarget=null},title={Text(stringResource(R.string.shopping_receipt_photo))},
   text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
    Text(items.firstOrNull{it.id==id}?.title.orEmpty())
    Button(onClick={cameraTarget=id},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.take_photo))}
    GalleryPhotoButton(enabled=!busy,modifier=Modifier.fillMaxWidth()){uri->galleryReceipt(id,uri)}
    if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
    if(failed)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
   }},confirmButton={TextButton(onClick={receiptTarget=null},enabled=!busy){Text(stringResource(R.string.back))}})
 }
 if(editing!=null){
  val old=items.firstOrNull{it.id==editing}
  val id=rememberSaveable(editing){old?.id?:UUID.randomUUID().toString()}
  val recordCost=rememberCostDraft("shopping",id)
  var title by rememberSaveable(editing){mutableStateOf(old?.title.orEmpty())}
  var quantity by rememberSaveable(editing){mutableStateOf(old?.quantity.orEmpty())}
  var unit by rememberSaveable(editing){mutableStateOf(old?.unit.orEmpty())}
  var listName by rememberSaveable(editing){mutableStateOf(old?.listName?:listFilter.orEmpty())}
  // Draft photo stays in memory until the purchase is saved atomically with its receipt.
  var draftPhoto by remember(id){mutableStateOf<ByteArray?>(null)}
  val photoHolder=remember(id){arrayOfNulls<ByteArray>(1)}
  var draftCamera by rememberSaveable(id){mutableStateOf(false)}
  var loadingPhoto by remember(id){mutableStateOf(false)}
  var photoError by remember(id){mutableStateOf(false)}
  val existingReceipt=documents.firstOrNull{it.id==receiptLinks[id]}
  fun setDraftPhoto(bytes:ByteArray?){
   photoHolder[0]?.fill(0);photoHolder[0]=bytes;draftPhoto=bytes
  }
  DisposableEffect(id){onDispose{photoHolder[0]?.fill(0);photoHolder[0]=null}}
  val galleryDraft:(android.net.Uri)->Unit={uri->
   draftCamera=false
   if(!loadingPhoto&&!busy){
    loadingPhoto=true;photoError=false
    scope.launch{
     var bytes:ByteArray?=null
     try{bytes=readGalleryBytes(context,uri);val options=BitmapFactory.Options().apply{inJustDecodeBounds=true};BitmapFactory.decodeByteArray(bytes,0,bytes.size,options);require(options.outWidth>0&&options.outHeight>0);setDraftPhoto(bytes);bytes=null}
     catch(e:CancellationException){throw e}catch(_:Exception){photoError=true}
     finally{bytes?.fill(0);loadingPhoto=false}
    }
   }
  }
  val valid=title.isNotBlank()&&(quantity.isBlank()||runCatching{stockAmount(quantity).signum()>0}.getOrDefault(false))
  val locked=busy||loadingPhoto
  if(draftCamera){
   Dialog(onDismissRequest={draftCamera=false},properties=DialogProperties(usePlatformDefaultWidth=false,dismissOnBackPress=false,dismissOnClickOutside=false)){
    Surface(Modifier.fillMaxSize()){
     CapturePhoto(onCancel={draftCamera=false},onGallery=galleryDraft,modifier=Modifier.safeDrawingPadding(),onCaptured={bytes->setDraftPhoto(bytes);photoError=false;draftCamera=false})
    }
   }
  }else AlertDialog(onDismissRequest={if(!locked)editing=null},title={Text(stringResource(R.string.shopping))},text={Column(Modifier.verticalScroll(rememberScrollState())){
   OutlinedTextField(title,{title=it},label={Text(stringResource(R.string.item_title))},enabled=old?.productId==null&&!busy)
   OutlinedTextField(quantity,{quantity=it},label={Text(stringResource(R.string.receipt_quantity))},enabled=!busy)
   OutlinedTextField(unit,{unit=it},label={Text(stringResource(R.string.units))},enabled=old?.productId==null&&!busy)
   OutlinedTextField(listName,{listName=it},label={Text(stringResource(R.string.s_list_name))},enabled=!busy)
   RecordCostFields(recordCost,!locked)
   HorizontalDivider()
   Text(stringResource(R.string.receipt_category),style=MaterialTheme.typography.titleMedium)
   if(existingReceipt!=null)Text(existingReceipt.title)
   else{
    Button(onClick={draftCamera=true;photoError=false},enabled=!locked,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.take_photo)+" · "+stringResource(R.string.receipt_category))}
    GalleryPhotoButton(enabled=!locked,modifier=Modifier.fillMaxWidth(),onPhoto=galleryDraft)
    draftPhoto?.let{bytes->
     val bitmap=remember(bytes){runCatching{
      val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
      BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
      var sample=1
      while(maxOf(bounds.outWidth,bounds.outHeight)/sample>640)sample*=2
      BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{inSampleSize=sample})
     }.getOrNull()}
     if(bitmap!=null){
      DisposableEffect(bitmap){onDispose{bitmap.recycle()}}
      Image(bitmap.asImageBitmap(),contentDescription=stringResource(R.string.receipt_category),modifier=Modifier.fillMaxWidth().height(132.dp),contentScale=ContentScale.Fit)
     }
     TextButton(onClick={setDraftPhoto(null)},enabled=!locked){Text(stringResource(R.string.delete))}
    }
   }
   if(loadingPhoto)LinearProgressIndicator(Modifier.fillMaxWidth())
   if(photoError||failed)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
  }},confirmButton={TextButton(enabled=valid&&recordCost.value!=null&&!locked,onClick={recordCost.value?.let{cost->work{
    val item=ShoppingItem(id,title.trim(),quantity.trim(),unit.trim(),old?.productId,old?.done?:false,listName.trim())
    db.withTransaction{
     db.shopping().save(item)
     db.saveRecordCost("shopping",item.id,"shopping",item.id,item.title,cost)
     draftPhoto?.let{bytes->val doc=store.importBytes(bytes,(receiptTitle+" · "+item.title).take(240));db.attachShoppingReceipt(item.id,doc)}
    };setDraftPhoto(null);editing=null
  } }
  }){Text(stringResource(R.string.save))}},dismissButton={TextButton(enabled=!locked,onClick={editing=null}){Text(stringResource(R.string.back))}})
 }
 val purchase=items.firstOrNull{it.id==receiving}
 if(purchase!=null){
  var quantity by rememberSaveable(purchase.id){mutableStateOf(purchase.quantity)}
  var expiry by rememberSaveable(purchase.id){mutableStateOf("")}
  val valid=runCatching{require(stockAmount(quantity).signum()>0);parseIsoDate(expiry)}.isSuccess
  AlertDialog(onDismissRequest={if(!busy)receiving=null},title={Text(stringResource(R.string.s_receive))},text={Column{
   Text(purchase.title+" · "+purchase.unit)
   Text(stringResource(R.string.s_receive_warning),style=MaterialTheme.typography.bodySmall)
   OutlinedTextField(quantity,{quantity=it},label={Text(stringResource(R.string.receipt_quantity))},enabled=!busy)
   OutlinedTextField(expiry,{expiry=it},label={Text(stringResource(R.string.expiry_date)+" YYYY-MM-DD")},enabled=!busy)
   if(failed)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
  }},confirmButton={TextButton(enabled=valid&&!busy,onClick={work{db.receivePurchase(purchase,quantity,expiry);receiving=null}}){Text(stringResource(R.string.save))}},dismissButton={TextButton(enabled=!busy,onClick={receiving=null}){Text(stringResource(R.string.back))}})
 }
 if(deleting!=null)AlertDialog(onDismissRequest={deleting=null},title={Text(stringResource(R.string.delete))},text={Text(stringResource(R.string.confirm_delete))},confirmButton={TextButton(onClick={val id=deleting?:return@TextButton;work{db.shopping().delete(id);deleting=null}}){Text(stringResource(R.string.delete))}},dismissButton={TextButton(onClick={deleting=null}){Text(stringResource(R.string.back))}})
 LazyColumn(modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
  if(failed)item{Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)}
  if(busy)item{LinearProgressIndicator(Modifier.fillMaxWidth())}
  item{Column{
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
    FilterChip(selected=tab==0,onClick={tab=0},label={Text(stringResource(R.string.shopping))},modifier=Modifier.weight(1f))
    FilterChip(selected=tab==1,onClick={tab=1},label={Text(stringResource(R.string.smart_statistics))},modifier=Modifier.weight(1f))
   }
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
    FilterChip(selected=tab==2,onClick={premium.run{tab=2}},label={Text(stringResource(R.string.smart_suggestions)+premium.suffix)},modifier=Modifier.weight(1f))
    FilterChip(selected=tab==3,onClick={tab=3},label={Text(stringResource(R.string.h_favorites))},modifier=Modifier.weight(1f))
   }
  }}
  if(tab==2&&!premium.allowed){item{OutlinedButton(onClick=premium.open){Text("Premium")}}}
  else if(tab!=0){
   item{SmartShoppingPanel(db,tab,listFilter.orEmpty(),busy,onAdd={selected->work{db.addSmartPurchases(selected,listFilter.orEmpty());tab=0;recordFilter=""}})}
  }else{
  item{Button(onClick={editing=""},enabled=!busy){Text("+ "+stringResource(R.string.shopping))}}
  item{Box{OutlinedButton(onClick={filterOpen=true}){Text(listFilter?.ifBlank{stringResource(R.string.shopping)}?:stringResource(R.string.all_modules))};DropdownMenu(expanded=filterOpen,onDismissRequest={filterOpen=false}){
    DropdownMenuItem(text={Text(stringResource(R.string.all_modules))},onClick={listFilter=null;filterOpen=false})
    (listOf("")+items.map{it.listName}).distinct().sorted().forEach{name->DropdownMenuItem(text={Text(name.ifBlank{stringResource(R.string.shopping)})},onClick={listFilter=name;filterOpen=false})}
  }}}
  if(recordFilter.isNotBlank())item{TextButton(onClick={recordFilter=""}){Text(stringResource(R.string.f_all))}}
  items(items.filter{(listFilter==null||it.listName==listFilter)&&(recordFilter.isBlank()||it.id==recordFilter)},key={it.id}){entry->Card{Column(Modifier.fillMaxWidth().padding(12.dp)){
   Row{Checkbox(entry.done,{done->work{db.shopping().save(entry.copy(done=done))}},enabled=!busy);Column{Text(entry.title,style=MaterialTheme.typography.titleMedium);Text(entry.listName);Text(listOf(entry.quantity,entry.unit).filter{it.isNotBlank()}.joinToString(" "))}}
   Row{TextButton(onClick={editing=entry.id},enabled=!busy){Text(stringResource(R.string.edit))};TextButton(onClick={deleting=entry.id},enabled=!busy){Text(stringResource(R.string.delete))}}
   val receipt=documents.firstOrNull{it.id==receiptLinks[entry.id]}
   if(receipt!=null)OutlinedButton(onClick={onDocument(receipt.id)},enabled=!busy,modifier=Modifier.fillMaxWidth()){
    Text(stringResource(R.string.receipt_category)+" · "+stringResource(R.string.open_document))
   }else OutlinedButton(onClick={failed=false;receiptTarget=entry.id},enabled=!busy,modifier=Modifier.fillMaxWidth()){
    Text(stringResource(R.string.shopping_receipt_photo))
   }
   val pref=preferences.firstOrNull{it.id==purchaseKey(entry.title)}
   TextButton(onClick={work{db.home().savePreference((pref?:ShoppingPreference(purchaseKey(entry.title),entry.title,quantity=entry.quantity,unit=entry.unit)).copy(favorite=pref?.favorite!=true))}},enabled=!busy){Text((if(pref?.favorite==true)"★ " else "☆ ")+stringResource(R.string.h_favorite))}
   if(entry.productId==null&&!entry.done)OutlinedButton(onClick={work{db.confirmUnlinkedPurchase(entry)}},enabled=!busy){Text(stringResource(R.string.smart_confirm_purchase))}
   if(entry.productId!=null&&!entry.done)OutlinedButton(onClick={receiving=entry.id},enabled=!busy){Text(stringResource(R.string.s_receive))}
   entry.productId?.let{id->TextButton(onClick={onStock(id)}){Text(stringResource(R.string.open_record))}}
  }}}
  }
 }
}
