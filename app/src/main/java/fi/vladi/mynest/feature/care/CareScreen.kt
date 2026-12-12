package fi.vladi.mynest.feature.care
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fi.vladi.mynest.R
import fi.vladi.mynest.feature.inventory.GalleryPhotoButton
import fi.vladi.mynest.core.*
import fi.vladi.mynest.data.*
import androidx.room.withTransaction
import fi.vladi.mynest.feature.finance.*
import kotlinx.coroutines.*
import java.time.LocalDate
import java.util.UUID
import java.util.Locale

@Composable internal fun CareScreen(db:NestDatabase,currency:String,modifier:Modifier=Modifier,initialRecord:String="",onOpen:(String,String)->Unit){
 val dao=remember(db){db.care()}
 val plans by remember(dao){dao.plans()}.collectAsStateWithLifecycle(emptyList())
 val materials by remember(dao){dao.materials()}.collectAsStateWithLifecycle(emptyList())
 val logs by remember(dao){dao.logs()}.collectAsStateWithLifecycle(emptyList())
 val products by remember(db){db.stock().products()}.collectAsStateWithLifecycle(emptyList())
 val batches by remember(db){db.stock().batches()}.collectAsStateWithLifecycle(emptyList())
 val assets by remember(db){db.inventory().assets()}.collectAsStateWithLifecycle(emptyList())
 val docs by remember(db){db.inventory().documents()}.collectAsStateWithLifecycle(emptyList())
 val receipts by remember(db){db.receipts().all()}.collectAsStateWithLifecycle(emptyList())
 var selected by rememberSaveable{mutableStateOf(initialRecord)}
 var mode by rememberSaveable{mutableStateOf("")}
 var search by rememberSaveable{mutableStateOf("")}
 var busy by remember{mutableStateOf(false)}
 var failed by remember{mutableStateOf(false)}
 val scope=rememberCoroutineScope()
 val plan=plans.firstOrNull{it.id==selected}
 fun work(action:suspend()->Unit){if(!busy){busy=true;failed=false;scope.launch{
  try{action()}catch(e:CancellationException){throw e}catch(_:Exception){failed=true}finally{busy=false}
 }}}
 BackHandler(selected.isNotBlank()||mode.isNotBlank()){if(!busy){if(mode.isNotBlank())mode="" else selected=""}}
 if(mode=="edit")PlanEditor(plan,assets,busy,{mode=""},{p,cost->work{db.withTransaction{dao.save(p);db.saveRecordCost("care-plan",p.id,"care",p.id,p.title,cost)};selected=p.id;mode=""}})
 if(plan!=null){
  val p=plan
  val required=materials.filter{it.planId==p.id}
  if(mode=="material")MaterialEditor(p.id,products,busy,{mode=""},{m->work{dao.saveMaterial(m);mode=""}})
  if(mode=="complete")CompleteEditor(db,p,currency,docs,required,busy,failed,{mode=""},{log,consume,include->work{db.withTransaction{db.completeCare(p,log,consume,required);db.finance().setSourceIncluded("care-log:"+log.id,include)};mode=""}})
  if(mode=="delete")AlertDialog(onDismissRequest={mode=""},title={Text(stringResource(R.string.delete))},text={Text(stringResource(R.string.confirm_delete))},
   confirmButton={TextButton(enabled=!busy,onClick={work{dao.deletePlan(p.id);selected="";mode=""}}){Text(stringResource(R.string.delete))}},dismissButton={TextButton(onClick={mode=""}){Text(stringResource(R.string.back))}})
 }
 LazyColumn(modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
  if(busy)item{LinearProgressIndicator(Modifier.fillMaxWidth())}
  if(failed)item{Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)}
  if(plan==null){
   item{Button(onClick={selected="";mode="edit"},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("+ "+stringResource(R.string.c_plan))}}
   item{CField(search,{search=it},R.string.search)}
   items(plans.filter{p->listOf(p.title,p.category,p.location).any{it.contains(search,true)}},key={it.id}){p->
    Card(onClick={selected=p.id},modifier=Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){
     Text(p.title,style=MaterialTheme.typography.titleMedium)
     Text(listOf(p.category,p.location,p.dueDate).filter{it.isNotBlank()}.joinToString(" · "))
     if(!p.active)Text(stringResource(R.string.v_complete))
     else if(LocalDate.parse(p.dueDate)<=LocalDate.now())Text(stringResource(R.string.v_due),color=MaterialTheme.colorScheme.error)
    }}
   }
   item{Text(stringResource(R.string.v_history),style=MaterialTheme.typography.titleLarge)}
   items(logs,key={it.id}){l->LogCard(l,receipts,onOpen)}
  }else{
   val p=plan
   item{
    Text(p.title,style=MaterialTheme.typography.headlineSmall)
    Text(listOf(p.category,p.location,p.dueDate,p.notes).filter{it.isNotBlank()}.joinToString(" · "))
    if(!p.active)Text(stringResource(R.string.v_complete))
    p.assetId?.let{id->TextButton(onClick={onOpen("assets",id)}){Text(assets.firstOrNull{it.id==id}?.title?:stringResource(R.string.assets))}}
    Row{TextButton(onClick={mode="edit"},enabled=!busy){Text(stringResource(R.string.edit))};TextButton(onClick={mode="delete"},enabled=!busy){Text(stringResource(R.string.delete))}}
    if(p.active)Button(onClick={mode="complete"},enabled=!busy){Text(stringResource(R.string.v_complete))}
   }
   item{Text(stringResource(R.string.c_materials),style=MaterialTheme.typography.titleLarge);OutlinedButton(onClick={mode="material"},enabled=!busy){Text("+ "+stringResource(R.string.c_materials))}}
   items(materials.filter{it.planId==p.id},key={it.productId}){m->
    val product=products.firstOrNull{it.id==m.productId}
    if(product!=null)Card{Column(Modifier.fillMaxWidth().padding(12.dp)){
     Text(product.title+" · "+m.quantity+" "+product.unit)
     val missing=shortage(stockTotal(batches,product.id),m.quantity)
     if(stockAmount(missing).signum()>0){
      Text(stringResource(R.string.s_low)+": "+missing+" "+product.unit,color=MaterialTheme.colorScheme.error)
      TextButton(onClick={work{db.addCareMaterialToShopping(p.id,product.id)}},enabled=!busy){Text(stringResource(R.string.s_to_shopping))}
     }
     Row{TextButton(onClick={onOpen("supplies",product.id)}){Text(stringResource(R.string.open_record))};TextButton(onClick={work{dao.removeMaterial(p.id,product.id)}},enabled=!busy){Text(stringResource(R.string.delete))}}
    }}
   }
   item{Text(stringResource(R.string.v_history),style=MaterialTheme.typography.titleLarge)}
   items(logs.filter{it.planId==p.id},key={it.id}){l->LogCard(l,receipts,onOpen)}
   item{
    careExpenseSources(logs.filter{it.planId==p.id},receipts).groupBy{it.currency}.forEach{(cur,entries)->
      val sum=entries.fold(java.math.BigInteger.ZERO){a,e->a+java.math.BigInteger.valueOf(e.minor)}
      Text(stringResource(R.string.expenses)+": "+java.math.BigDecimal(sum,java.util.Currency.getInstance(cur).defaultFractionDigits).toPlainString()+" "+cur)
    }
    TextButton(onClick={selected=""}){Text(stringResource(R.string.back))}
   }
  }
 }
}
@Composable private fun LogCard(l:CareLog,receipts:List<Receipt>,onOpen:(String,String)->Unit){
 val receipt=receipts.firstOrNull{it.documentId==l.documentId&&it.totalMinor!=null}
 val amount=receipt?.totalMinor?:l.costMinor
 val currency=receipt?.currency?:l.currency
 Card{Column(Modifier.fillMaxWidth().padding(12.dp)){
  Text(l.title,style=MaterialTheme.typography.titleMedium)
  Text(listOf(l.date,l.notes,l.materialsUsed,formatMoneyMinor(amount,currency).takeIf{it.isNotBlank()}?.let{it+" "+currency}.orEmpty()).filter{it.isNotBlank()}.joinToString(" · "))
  l.documentId?.let{id->TextButton(onClick={onOpen("documents",id)}){Text(stringResource(R.string.open_document))}}
  l.assetId?.let{id->TextButton(onClick={onOpen("assets",id)}){Text(stringResource(R.string.assets))}}
 }}
}
@Composable private fun CField(value:String,change:(String)->Unit,label:Int,enabled:Boolean=true){OutlinedTextField(value,change,label={Text(stringResource(label))},enabled=enabled,singleLine=true,modifier=Modifier.fillMaxWidth())}
@Composable private fun CSelect(id:String,choices:List<Pair<String,String>>,label:Int,change:(String)->Unit,enabled:Boolean=true){
 var open by remember{mutableStateOf(false)}
 Box{OutlinedButton(onClick={open=true},enabled=enabled){Text(choices.firstOrNull{it.first==id}?.second?:stringResource(label))}
 DropdownMenu(expanded=open,onDismissRequest={open=false}){choices.forEach{(key,value)->DropdownMenuItem(text={Text(value)},onClick={change(key);open=false})}}}
}
@Composable private fun PlanEditor(p:CarePlan?,assets:List<Asset>,busy:Boolean,onClose:()->Unit,onSave:(CarePlan,RecordCost)->Unit){
 val id=rememberSaveable{p?.id?:UUID.randomUUID().toString()}
 val recordCost=rememberCostDraft("care-plan",id)
 var title by rememberSaveable{mutableStateOf(p?.title.orEmpty())}
 var category by rememberSaveable{mutableStateOf(p?.category.orEmpty())}
 var place by rememberSaveable{mutableStateOf(p?.location.orEmpty())}
 var asset by rememberSaveable{mutableStateOf(p?.assetId.orEmpty())}
 var date by rememberSaveable{mutableStateOf(p?.dueDate?:LocalDate.now().toString())}
 var days by rememberSaveable{mutableStateOf(p?.repeatDays?.toString().orEmpty())}
 var months by rememberSaveable{mutableStateOf(p?.repeatMonths?.toString().orEmpty())}
 var reminder by rememberSaveable{mutableStateOf(p?.reminderDays?.toString()?:"7")}
 var notes by rememberSaveable{mutableStateOf(p?.notes.orEmpty())}
 var active by rememberSaveable{mutableStateOf(p?.active?:true)}
 val templateNames=listOf(R.string.v_filter,R.string.v_service,R.string.v_repair,R.string.c_cleaning,R.string.c_seasonal,R.string.c_check).map{stringResource(it)}
 var templateMenu by remember{mutableStateOf(false)}
 val result=runCatching{CarePlan(id,title.trim(),category,place,asset.ifBlank{null},LocalDate.parse(date).toString(),days.takeIf{it.isNotBlank()}?.toInt(),months.takeIf{it.isNotBlank()}?.toInt(),reminder.toInt(),notes,active).also(::validateCarePlan)}.getOrNull()
 AlertDialog(onDismissRequest={if(!busy)onClose()},title={Text(stringResource(R.string.c_plan))},text={Column(Modifier.verticalScroll(rememberScrollState())){
  if(p==null)Box{OutlinedButton(onClick={templateMenu=true},enabled=!busy){Text(stringResource(R.string.c_templates))};DropdownMenu(expanded=templateMenu,onDismissRequest={templateMenu=false}){templateNames.forEach{template->DropdownMenuItem(text={Text(template)},onClick={title=template;templateMenu=false})}}}
  CField(title,{title=it},R.string.item_title,!busy);CField(category,{category=it},R.string.item_category,!busy);CField(place,{place=it},R.string.storage_place,!busy)
  CSelect(asset,listOf("" to stringResource(R.string.no_link))+assets.map{it.id to it.title},R.string.assets,{asset=it},!busy)
  CField(date,{date=it},R.string.event_date,!busy);Text("YYYY-MM-DD")
  CField(days,{days=it;if(it.isNotBlank())months=""},R.string.c_repeat_days,!busy);CField(months,{months=it;if(it.isNotBlank())days=""},R.string.v_repeat_months,!busy)
  CField(reminder,{reminder=it},R.string.reminder_days,!busy);CField(notes,{notes=it},R.string.notes,!busy)
  Row{Checkbox(active,{active=it},enabled=!busy);Text(stringResource(R.string.c_active))}
  RecordCostFields(recordCost,!busy)
 }},confirmButton={TextButton(enabled=result!=null&&recordCost.value!=null&&!busy,onClick={result?.let{p->recordCost.value?.let{onSave(p,it)}}}){Text(stringResource(R.string.save))}},dismissButton={TextButton(enabled=!busy,onClick=onClose){Text(stringResource(R.string.back))}})
}
@Composable private fun MaterialEditor(plan:String,products:List<StockProduct>,busy:Boolean,onClose:()->Unit,onSave:(CareMaterial)->Unit){
 var product by rememberSaveable{mutableStateOf("")};var quantity by rememberSaveable{mutableStateOf("")}
 val p=products.firstOrNull{it.id==product}
 val valid=p!=null&&runCatching{stockAmount(quantity).signum()>0}.getOrDefault(false)
 AlertDialog(onDismissRequest={if(!busy)onClose()},title={Text(stringResource(R.string.c_materials))},text={Column{
  CSelect(product,products.map{it.id to it.title},R.string.supplies,{product=it},!busy)
  Text(p?.unit.orEmpty());CField(quantity,{quantity=it},R.string.receipt_quantity,!busy)
 }},confirmButton={TextButton(enabled=valid&&!busy,onClick={onSave(CareMaterial(plan,product,stockText(stockAmount(quantity))))}){Text(stringResource(R.string.save))}},dismissButton={TextButton(enabled=!busy,onClick=onClose){Text(stringResource(R.string.back))}})
}
@Composable private fun CompleteEditor(db:NestDatabase,plan:CarePlan,currency:String,docs:List<NestDocument>,materials:List<CareMaterial>,busy:Boolean,failed:Boolean,onClose:()->Unit,onSave:(CareLog,Boolean,Boolean)->Unit){
 val id=rememberSaveable{UUID.randomUUID().toString()}
 val expenseChoice=rememberExpenseChoice("care-log:"+id,false)
 var date by rememberSaveable{mutableStateOf(LocalDate.now().toString())};var cost by rememberSaveable{mutableStateOf("")};var cur by rememberSaveable{mutableStateOf(currency)}
 var notes by rememberSaveable{mutableStateOf("")};var doc by rememberSaveable{mutableStateOf("")};var consume by rememberSaveable{mutableStateOf(false)}
 val context=LocalContext.current.applicationContext
 val store=remember(db){DocumentStore(context,db)}
 val scope=rememberCoroutineScope()
 var importing by remember{mutableStateOf(false)}
 var importFailed by remember{mutableStateOf(false)}
 val importAttachment:(android.net.Uri)->Unit={uri->if(!importing&&!busy){importing=true;importFailed=false;scope.launch{try{doc=store.import(uri)}catch(e:CancellationException){throw e}catch(_:Exception){importFailed=true}finally{importing=false}}}}
 val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->uri?.let(importAttachment)}
 val locked=busy||importing
 val result=runCatching{val d=LocalDate.parse(date);require(d<=LocalDate.now());val c=cur.trim().uppercase(Locale.ROOT);require(java.util.Currency.getInstance(c).defaultFractionDigits in 0..4);CareLog(id,plan.id,plan.title,plan.assetId,d.toString(),notes,parseMoneyMinor(cost,c),c,doc.ifBlank{null})}.getOrNull()
 AlertDialog(onDismissRequest={if(!locked)onClose()},title={Text(stringResource(R.string.v_complete))},text={Column(Modifier.verticalScroll(rememberScrollState())){
  Text(plan.title);CField(date,{date=it},R.string.event_date,!busy);CField(cost,{cost=it},R.string.record_cost,!busy);CField(cur,{cur=it},R.string.currency,!busy);IncludeExpenseField(expenseChoice,!busy);CField(notes,{notes=it},R.string.notes,!busy)
  CSelect(doc,listOf("" to stringResource(R.string.no_link))+docs.map{it.id to it.title},R.string.link_document,{doc=it},!locked)
  OutlinedButton(onClick={picker.launch(arrayOf("image/*","application/pdf"))},enabled=!locked){Text(stringResource(R.string.import_document))}
  GalleryPhotoButton(enabled=!locked,onPhoto=importAttachment)
  if(importing)LinearProgressIndicator(Modifier.fillMaxWidth())
  if(importFailed)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
  if(materials.isNotEmpty())Row{Checkbox(consume,{consume=it},enabled=!busy);Text(stringResource(R.string.c_consume))}
  if(failed)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
 }},confirmButton={TextButton(enabled=result!=null&&expenseChoice.ready&&!locked,onClick={result?.let{onSave(it,consume,expenseChoice.included)}}){Text(stringResource(R.string.save))}},dismissButton={TextButton(enabled=!locked,onClick=onClose){Text(stringResource(R.string.back))}})
}
