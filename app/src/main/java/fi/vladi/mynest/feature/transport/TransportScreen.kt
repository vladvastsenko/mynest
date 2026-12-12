package fi.vladi.mynest.feature.transport

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.Alignment
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fi.vladi.mynest.R
import fi.vladi.mynest.monetization.LocalPremiumUi
import fi.vladi.mynest.core.*
import fi.vladi.mynest.data.*
import androidx.room.withTransaction
import fi.vladi.mynest.feature.finance.*
import fi.vladi.mynest.feature.inventory.CapturePhoto
import fi.vladi.mynest.feature.inventory.GalleryPhotoButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.UUID
import java.util.Locale
import java.math.BigInteger

internal val typeLabels=mapOf("car" to R.string.v_car,"motorcycle" to R.string.v_motorcycle,"moped" to R.string.v_moped,"electric" to R.string.v_electric,"other" to R.string.other_category)
internal val kindLabels=mapOf("mileage" to R.string.v_mileage,"service" to R.string.v_service,"repair" to R.string.v_repair,"oil" to R.string.v_oil,"filter" to R.string.v_filter,"belt" to R.string.v_belt,"tyres" to R.string.v_tyres,"insurance" to R.string.insurance_category,"inspection" to R.string.v_inspection,"fuel" to R.string.v_fuel,"charge" to R.string.v_charge,"other" to R.string.other_category)

@Composable fun TransportScreen(db:NestDatabase,currency:String,modifier:Modifier=Modifier,initialRecord:String="",onOpenDocument:(String)->Unit){
    val premium=LocalPremiumUi.current
    val context=LocalContext.current
    val dao=remember(db){db.transport()}
    val store=remember(db){DocumentStore(context.applicationContext,db)}
    val loaded by remember(dao){dao.vehicles()}.collectAsStateWithLifecycle(initialValue=null)
    val vehicles=loaded.orEmpty()
    val logs by remember(dao){dao.logs()}.collectAsStateWithLifecycle(emptyList())
    val plans by remember(dao){dao.plans()}.collectAsStateWithLifecycle(emptyList())
    val links by remember(dao){dao.links()}.collectAsStateWithLifecycle(emptyList())
    val receipts by remember(db){db.receipts().all()}.collectAsStateWithLifecycle(emptyList())
    val docs by remember(db){db.inventory().documents()}.collectAsStateWithLifecycle(emptyList())
    var selected by rememberSaveable{mutableStateOf(initialRecord)}
    var search by rememberSaveable{mutableStateOf("")}
    var mode by rememberSaveable{mutableStateOf("")}
    var editId by rememberSaveable{mutableStateOf("")}
    var completeId by rememberSaveable{mutableStateOf("")}
    var deleteId by rememberSaveable{mutableStateOf("")}
    var deleteType by rememberSaveable{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var error by rememberSaveable{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    val vehicle=vehicles.firstOrNull{it.id==selected}
    fun work(action:suspend ()->Unit){
        if(busy)return
        busy=true;error=false
        scope.launch{try{action()}catch(e:CancellationException){throw e}catch(_:Exception){error=true}catch(_:LinkageError){error=true}finally{busy=false}}
    }
    val importer=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        val id=selected
        if(uri!=null&&id.isNotBlank())work{val doc=store.import(uri);dao.link(VehicleDocument(id,doc))}
    }
    val importGallery:(android.net.Uri)->Unit={uri->
        val id=selected
        if(id.isNotBlank())work{val doc=store.import(uri);dao.link(VehicleDocument(id,doc));mode=""}
    }
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")){uri->
        val v=vehicle
        if(uri!=null&&v!=null&&premium.allowed)work{exportVehicle(context,v,logs.filter{it.vehicleId==v.id},plans.filter{it.vehicleId==v.id},docs.filter{d->links.any{it.vehicleId==v.id&&it.documentId==d.id}||logs.any{it.vehicleId==v.id&&it.documentId==d.id}},uri,receipts)}
    }
    BackHandler(selected.isNotBlank()||mode.isNotBlank()){if(!busy){if(mode.isNotBlank())mode="" else selected=""}}
    if(deleteId.isNotBlank())AlertDialog(onDismissRequest={deleteId=""},title={Text(stringResource(R.string.delete))},text={Text(stringResource(R.string.confirm_delete))},
        confirmButton={TextButton(onClick={
            val id=deleteId;val type=deleteType;deleteId=""
            work{when(type){"vehicle"->{dao.deleteVehicle(id);selected=""};"log"->dao.deleteLog(id);"plan"->dao.deletePlan(id);"link"->dao.unlink(selected,id)}}
        }){Text(stringResource(R.string.delete))}},dismissButton={TextButton(onClick={deleteId=""}){Text(stringResource(R.string.back))}})
    if(mode=="vehicle")VehicleEditor(vehicle.takeIf{editId.isNotBlank()},onClose={mode=""},onSave={v,cost->work{db.withTransaction{dao.saveVehicle(v);db.saveRecordCost("vehicle",v.id,"transport",v.id,v.title,cost)};selected=v.id;mode=""}})
    if(vehicle!=null){
        val v=vehicle
        val history=logs.filter{it.vehicleId==v.id}
        val schedule=plans.filter{it.vehicleId==v.id}
        val linked=docs.filter{d->links.any{it.vehicleId==v.id&&it.documentId==d.id}||history.any{it.documentId==d.id}}
        val plan=schedule.firstOrNull{it.id==completeId}
        if(mode=="log")LogEditor(v,history.firstOrNull{it.id==editId},plan,currency,docs,store,history,onClose={mode="";completeId=""},onSave={log,include->
            work{db.withTransaction{if(plan!=null)dao.complete(plan,log)else dao.saveLog(log);db.finance().setSourceIncluded("vehicle-log:"+log.id,include)};mode="";completeId=""}
        })
        if(mode=="plan")PlanEditor(v,schedule.firstOrNull{it.id==editId},onClose={mode=""},onSave={p,cost->work{db.withTransaction{dao.savePlan(p);db.saveRecordCost("vehicle-plan",p.id,"transport",v.id,p.title,cost)};mode=""}})
        if(mode=="link")ChoiceDialog(R.string.link_document,docs.filterNot{d->links.any{it.vehicleId==v.id&&it.documentId==d.id}}.map{it.id to it.title},onClose={mode=""},onChoose={id->work{dao.link(VehicleDocument(v.id,id));mode=""}})
        if(mode=="camera"){
            CapturePhoto(onCancel={mode=""},onGallery=importGallery,modifier=modifier,onCaptured={bytes->work{
                try{val id=store.importBytes(bytes,"MyNest-"+UUID.randomUUID()+".jpg");dao.link(VehicleDocument(v.id,id));mode=""}finally{bytes.fill(0)}
            }})
            return
        }
        LazyColumn(modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            if(busy)item{LinearProgressIndicator(Modifier.fillMaxWidth())}
            if(error)item{Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)}
            item{
                Text(v.title,style=MaterialTheme.typography.headlineSmall)
                Text(stringResource(typeLabels.getValue(v.type)))
                Text(listOf(v.make,v.model,v.year?.toString().orEmpty(),v.registration,v.vin,v.notes).filter{it.isNotBlank()}.joinToString(" · "))
                val km=history.mapNotNull{it.km}.maxOrNull()
                Text(stringResource(R.string.v_mileage)+": "+(km?.let{"$it km"}?:"—"),style=MaterialTheme.typography.titleMedium)
                Row{TextButton(onClick={editId=v.id;mode="vehicle"},enabled=!busy){Text(stringResource(R.string.edit))};TextButton(onClick={deleteType="vehicle";deleteId=v.id},enabled=!busy){Text(stringResource(R.string.delete))}}
            }
            item{
                Card{Column(Modifier.fillMaxWidth().padding(12.dp)){
                    Text(stringResource(R.string.v_statistics),style=MaterialTheme.typography.titleMedium)
                    transportExpenseSources(history,receipts).groupBy{it.currency}.forEach{(cur,entries)->
                        val total=entries.fold(BigInteger.ZERO){s,e->s+BigInteger.valueOf(e.minor)}
                        Text(stringResource(R.string.expenses)+": "+java.math.BigDecimal(total,java.util.Currency.getInstance(cur).defaultFractionDigits).toPlainString()+" "+cur)
                    }

                    val fuel=history.filter{it.kind=="fuel"}.sortedWith(compareBy({it.date},{it.km?:Long.MAX_VALUE},{it.id})).map{FuelReading(it.km,it.quantity,it.full)}
                    consumptionPer100(fuel)?.let{Text(stringResource(R.string.v_consumption)+": "+it.toPlainString()+" L/100 km")}
                }}
            }
            item{Text(stringResource(R.string.v_plans),style=MaterialTheme.typography.titleLarge);Button(onClick={editId="";mode="plan"},enabled=!busy){Text("+ "+stringResource(R.string.v_plans))}}
            items(schedule,key={it.id}){p->
                Card{Column(Modifier.fillMaxWidth().padding(12.dp)){
                    Text(p.title.ifBlank{stringResource(kindLabels.getValue(p.kind))},style=MaterialTheme.typography.titleMedium)
                    Text(listOf(p.dueDate,p.dueKm?.let{"$it km"}.orEmpty()).filter{it.isNotBlank()}.joinToString(" · "))
                    if(mileageCrossing(p,history)!=null||runCatching{!LocalDate.now().isBefore(LocalDate.parse(p.dueDate))}.getOrDefault(false))Text(stringResource(R.string.v_due),color=MaterialTheme.colorScheme.error)
                    Text(p.notes)
                    Row{TextButton(onClick={editId="";completeId=p.id;mode="log"},enabled=!busy){Text(stringResource(R.string.v_complete))};TextButton(onClick={editId=p.id;mode="plan"},enabled=!busy){Text(stringResource(R.string.edit))};TextButton(onClick={deleteType="plan";deleteId=p.id},enabled=!busy){Text(stringResource(R.string.delete))}}
                }}
            }
            item{Text(stringResource(R.string.v_history),style=MaterialTheme.typography.titleLarge);Button(onClick={editId="";completeId="";mode="log"},enabled=!busy){Text("+ "+stringResource(R.string.v_history))}}
            items(history.reversed(),key={it.id}){l->
                Card{Column(Modifier.fillMaxWidth().padding(12.dp)){
                    Text(l.title.ifBlank{stringResource(kindLabels.getValue(l.kind))},style=MaterialTheme.typography.titleMedium)
                    Text(listOf(l.date,l.km?.let{"$it km"}.orEmpty(),l.quantity.takeIf{it.isNotBlank()}?.let{it+if(l.kind=="charge")" kWh" else " L"}.orEmpty(),formatMoneyMinor(l.costMinor,l.currency).takeIf{it.isNotBlank()}?.let{it+" "+l.currency}.orEmpty()).filter{it.isNotBlank()}.joinToString(" · "))
                    if(l.documentId!=null)TextButton(onClick={onOpenDocument(l.documentId)}){Text(stringResource(R.string.open_document))}
                    Text(l.notes)
                    Row{TextButton(onClick={editId=l.id;completeId="";mode="log"},enabled=!busy){Text(stringResource(R.string.edit))};TextButton(onClick={deleteType="log";deleteId=l.id},enabled=!busy){Text(stringResource(R.string.delete))}}
                }}
            }
            item{Text(stringResource(R.string.documents),style=MaterialTheme.typography.titleLarge)
                OutlinedButton(onClick={importer.launch(arrayOf("image/*","application/pdf"))},enabled=!busy){Text(stringResource(R.string.import_document))}
                GalleryPhotoButton(enabled=!busy,onPhoto=importGallery)
                 OutlinedButton(onClick={mode="camera"},enabled=!busy){Text(stringResource(R.string.take_photo))}
                OutlinedButton(onClick={mode="link"},enabled=!busy){Text(stringResource(R.string.link_document))}
            }
            items(linked,key={it.id}){d->Row{TextButton(onClick={onOpenDocument(d.id)},modifier=Modifier.weight(1f)){Text(d.title)};if(links.any{it.vehicleId==v.id&&it.documentId==d.id})TextButton(onClick={deleteType="link";deleteId=d.id},enabled=!busy){Text(stringResource(R.string.unlink_document))}}}
            item{OutlinedButton(onClick={premium.run{export.launch("MyNest-transport.pdf")}},enabled=!busy){Text(stringResource(R.string.export_document)+" PDF"+premium.suffix)};TextButton(onClick={selected=""}){Text(stringResource(R.string.back))}}
        }
    }else LazyColumn(modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        if(busy||loaded==null)item{LinearProgressIndicator(Modifier.fillMaxWidth())}
        if(error)item{Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)}
        item{Button(onClick={selected="";editId="";mode="vehicle"},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("+ "+stringResource(R.string.v_add))}}
        item{TField(search,{search=it},R.string.search)}
        items(vehicles.filter{v->listOf(v.title,v.make,v.model,v.registration,v.vin).any{it.contains(search,true)}},key={it.id}){v->Card(onClick={selected=v.id},modifier=Modifier.fillMaxWidth()){Column(Modifier.padding(16.dp)){Text(v.title,style=MaterialTheme.typography.titleMedium);Text(listOf(v.make,v.model,v.registration).filter{it.isNotBlank()}.joinToString(" · "))}}}
        if(selected.isNotBlank()&&loaded!=null)item{TextButton(onClick={selected=""}){Text(stringResource(R.string.back))}}
    }
}

@Composable private fun TField(value:String,change:(String)->Unit,label:Int){
    OutlinedTextField(value,change,label={Text(stringResource(label))},modifier=Modifier.fillMaxWidth(),singleLine=true)
}
@Composable private fun SelectLabel(value:String,labels:Map<String,Int>,onChange:(String)->Unit,enabled:Boolean=true){
    var open by remember{mutableStateOf(false)}
    Box{OutlinedButton(onClick={open=true},enabled=enabled){Text(stringResource(labels.getValue(value)))}
        DropdownMenu(expanded=open,onDismissRequest={open=false}){labels.forEach{(id,res)->DropdownMenuItem(text={Text(stringResource(res))},onClick={onChange(id);open=false})}}}
}
@Composable private fun ChoiceDialog(title:Int,choices:List<Pair<String,String>>,onClose:()->Unit,onChoose:(String)->Unit){
    AlertDialog(onDismissRequest=onClose,title={Text(stringResource(title))},text={LazyColumn(Modifier.heightIn(max=320.dp)){items(choices){(id,name)->TextButton(onClick={onChoose(id)}){Text(name)}}}},confirmButton={TextButton(onClick=onClose){Text(stringResource(R.string.back))}})
}
@Composable private fun VehicleEditor(v:Vehicle?,onClose:()->Unit,onSave:(Vehicle,RecordCost)->Unit){
    val id=rememberSaveable{v?.id?:UUID.randomUUID().toString()}
    val recordCost=rememberCostDraft("vehicle",id)
    var name by rememberSaveable{mutableStateOf(v?.title.orEmpty())};var type by rememberSaveable{mutableStateOf(v?.type?:"car")}
    var make by rememberSaveable{mutableStateOf(v?.make.orEmpty())};var model by rememberSaveable{mutableStateOf(v?.model.orEmpty())}
    var year by rememberSaveable{mutableStateOf(v?.year?.toString().orEmpty())};var vin by rememberSaveable{mutableStateOf(v?.vin.orEmpty())}
    var reg by rememberSaveable{mutableStateOf(v?.registration.orEmpty())};var notes by rememberSaveable{mutableStateOf(v?.notes.orEmpty())}
    val maxYear=LocalDate.now().year+1
    val yearValid=year.isBlank()||year.trim().toIntOrNull()?.let{it in 1800..maxYear}==true
    val result=runCatching{require(name.isNotBlank()&&yearValid);val y=year.trim().takeIf{it.isNotBlank()}?.toInt();Vehicle(id,name.trim(),type,make,model,y,vin.trim().uppercase(Locale.ROOT),reg,notes)}.getOrNull()
    AlertDialog(onDismissRequest=onClose,title={Text(stringResource(R.string.v_add))},text={Column(Modifier.verticalScroll(rememberScrollState())){
        TField(name,{name=it},R.string.item_title);SelectLabel(type,typeLabels,{type=it});TField(make,{make=it},R.string.manufacturer);TField(model,{model=it},R.string.model)
        OutlinedTextField(year,{year=it},label={Text(stringResource(R.string.v_year))},singleLine=true,
            modifier=Modifier.fillMaxWidth(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),
            isError=!yearValid,supportingText={Text(if(yearValid)"1800–$maxYear" else stringResource(R.string.invalid_fields)+" (1800–$maxYear)")})
        TField(vin,{vin=it},R.string.v_vin);TField(reg,{reg=it},R.string.v_registration);TField(notes,{notes=it},R.string.notes);RecordCostFields(recordCost)
    }},confirmButton={TextButton(onClick={result?.let{v->recordCost.value?.let{onSave(v,it)}}},enabled=result!=null&&recordCost.value!=null){Text(stringResource(R.string.save))}},dismissButton={TextButton(onClick=onClose){Text(stringResource(R.string.back))}})
}
@Composable private fun PlanEditor(v:Vehicle,p:VehiclePlan?,onClose:()->Unit,onSave:(VehiclePlan,RecordCost)->Unit){
    val id=rememberSaveable{p?.id?:UUID.randomUUID().toString()}
    val recordCost=rememberCostDraft("vehicle-plan",id)
    var kind by rememberSaveable{mutableStateOf(p?.kind?:"service")};var title by rememberSaveable{mutableStateOf(p?.title.orEmpty())}
    var date by rememberSaveable{mutableStateOf(p?.dueDate.orEmpty())};var km by rememberSaveable{mutableStateOf(p?.dueKm?.toString().orEmpty())}
    var months by rememberSaveable{mutableStateOf(p?.repeatMonths?.toString().orEmpty())};var interval by rememberSaveable{mutableStateOf(p?.repeatKm?.toString().orEmpty())}
    var days by rememberSaveable{mutableStateOf(p?.reminderDays?.toString()?:"7")};var notes by rememberSaveable{mutableStateOf(p?.notes.orEmpty())}
    val label=stringResource(kindLabels.getValue(kind))
    val result=runCatching{val d=parseIsoDate(date)?.toString().orEmpty();val k=parseOdometer(km);require(d.isNotBlank()||k!=null)
        val m=months.takeIf{it.isNotBlank()}?.toInt();require(m==null||m in 1..1200)
        val i=parseOdometer(interval);require(i==null||i>0);val n=days.toInt();require(n in 0..3650)
        VehiclePlan(id,v.id,kind,title.ifBlank{label},d,k,m,i,n,notes)}.getOrNull()
    AlertDialog(onDismissRequest=onClose,title={Text(stringResource(R.string.v_plans))},text={Column(Modifier.verticalScroll(rememberScrollState())){
        SelectLabel(kind,kindLabels.filterKeys{it in serviceKinds},{kind=it});TField(title,{title=it},R.string.item_title)
        TField(date,{date=it},R.string.event_date);Text("YYYY-MM-DD");TField(km,{km=it},R.string.v_due_km)
        TField(months,{months=it},R.string.v_repeat_months);TField(interval,{interval=it},R.string.v_repeat_km);TField(days,{days=it},R.string.reminder_days);TField(notes,{notes=it},R.string.notes);RecordCostFields(recordCost)
    }},confirmButton={TextButton(onClick={result?.let{p->recordCost.value?.let{onSave(p,it)}}},enabled=result!=null&&recordCost.value!=null){Text(stringResource(R.string.save))}},dismissButton={TextButton(onClick=onClose){Text(stringResource(R.string.back))}})
}
@Composable private fun LogEditor(v:Vehicle,l:VehicleLog?,p:VehiclePlan?,currency:String,docs:List<NestDocument>,store:DocumentStore,history:List<VehicleLog>,onClose:()->Unit,onSave:(VehicleLog,Boolean)->Unit){
    val id=rememberSaveable{l?.id?:UUID.randomUUID().toString()}
    val expenseChoice=rememberExpenseChoice("vehicle-log:"+id,l!=null)
    var kind by rememberSaveable{mutableStateOf(l?.kind?:p?.kind?:"mileage")}
    var date by rememberSaveable{mutableStateOf(l?.date?:LocalDate.now().toString())};var km by rememberSaveable{mutableStateOf(l?.km?.toString().orEmpty())}
    var title by rememberSaveable{mutableStateOf(l?.title?:p?.title.orEmpty())};var notes by rememberSaveable{mutableStateOf(l?.notes.orEmpty())}
    var quantity by rememberSaveable{mutableStateOf(l?.quantity.orEmpty())};var full by rememberSaveable{mutableStateOf(l?.full?:false)}
    var cost by rememberSaveable{mutableStateOf(l?.let{formatMoneyMinor(it.costMinor,it.currency)}.orEmpty())};var cur by rememberSaveable{mutableStateOf(l?.currency?:currency)}
    var document by rememberSaveable{mutableStateOf(l?.documentId.orEmpty())};var docOpen by remember{mutableStateOf(false)}
    var cameraOpen by rememberSaveable{mutableStateOf(false)}
    var ocrOpen by rememberSaveable{mutableStateOf(false)};var raw by rememberSaveable{mutableStateOf("")};var failed by remember{mutableStateOf(false)};var busy by remember{mutableStateOf(false)}
    val context=LocalContext.current.applicationContext;val scope=rememberCoroutineScope()
    var language by rememberSaveable{mutableStateOf(suggestedLanguage(context.resources.configuration.locales[0].language))}
    var languageOpen by remember{mutableStateOf(false)}
    val label=stringResource(kindLabels.getValue(kind))
    val result=runCatching{
        val d=LocalDate.parse(date);require(!d.isAfter(LocalDate.now()));val k=parseOdometer(km);require((kind!="mileage"&&p?.repeatKm==null)||k!=null)
        val c=cur.trim().uppercase(Locale.ROOT);require(java.util.Currency.getInstance(c).defaultFractionDigits in 0..4)
        val q=if(kind in listOf("fuel","charge"))parseFuelVolume(quantity)else ""
        require(kind !in listOf("fuel","charge")||q.isNotBlank())
        VehicleLog(id,v.id,kind,d.toString(),k,title.ifBlank{label},notes,q,kind=="fuel"&&full,parseMoneyMinor(cost,c),c,document.takeIf{it.isNotBlank()}).also{require(odometerConsistent(it,history))}
    }.getOrNull()
    fun applyCandidate(text:String){
        val cfg=android.content.res.Configuration(context.resources.configuration).apply{setLocale(Locale.forLanguageTag(language))}
        val localized=context.createConfigurationContext(cfg)
        raw=text
        odometerPhotoCandidate(raw,localized.getString(R.string.v_mileage).substringBefore(" (")).takeIf{it.isNotBlank()}?.let{km=it}
    }
    val modelStore=remember(context){OcrModelStore(context)}
    var modelReady by remember(language){mutableStateOf(false)}
    var modelDownloading by remember{mutableStateOf(false)}
    LaunchedEffect(language){modelReady=withContext(Dispatchers.IO){modelStore.available(language)}}
    val galleryImport:(android.net.Uri)->Unit={uri->
        cameraOpen=false;ocrOpen=true;busy=true;failed=false;raw=""
        scope.launch{
            try{
                val id=store.import(uri)
                document=id
                if(modelStore.available(language)){
                    val image=store.preview(store.metadata(id),maxSide=2400)
                    try{applyCandidate(LocalOcr(context).recognize(image,language))}finally{image.recycle()}
                }
            }catch(e:CancellationException){throw e}catch(_:Exception){failed=true}catch(_:LinkageError){failed=true}
            finally{busy=false}
        }
    }
    if(cameraOpen){
        Dialog(onDismissRequest={cameraOpen=false},properties=DialogProperties(usePlatformDefaultWidth=false)){
            Surface(Modifier.fillMaxSize().safeDrawingPadding()){
                CapturePhoto(onCancel={cameraOpen=false},onGallery=galleryImport,onCaptured={bytes->
                    cameraOpen=false;ocrOpen=true;busy=true;failed=false
                    scope.launch{
                        try{
                            val id=store.importBytes(bytes,"MyNest-"+UUID.randomUUID()+".jpg")
                            document=id
                            val doc=store.metadata(id)
                            val image=store.preview(doc,maxSide=2400)
                            try{if(modelStore.available(language))applyCandidate(LocalOcr(context).recognize(image,language))}finally{image.recycle()}
                        }catch(e:CancellationException){throw e}catch(_:Exception){failed=true}catch(_:LinkageError){failed=true}
                        finally{bytes.fill(0);busy=false}
                    }
                })
            }
        }
        return
    }
    if(languageOpen)ChoiceDialog(R.string.ocr_language,languages.map{it.tag to it.label},{languageOpen=false},{language=it;languageOpen=false})
    if(docOpen)ChoiceDialog(R.string.link_document,listOf("" to stringResource(R.string.no_link))+docs.map{it.id to it.title},{docOpen=false},{document=it;docOpen=false})
    if(ocrOpen)AlertDialog(onDismissRequest={if(!busy)ocrOpen=false},title={Text(stringResource(R.string.recognize_text))},text={Column(Modifier.verticalScroll(rememberScrollState())){
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(failed)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
        Text(raw)
        TField(km,{km=it},R.string.v_mileage)
    }},confirmButton={TextButton(onClick={ocrOpen=false},enabled=!busy){Text(stringResource(R.string.save))}})
    AlertDialog(onDismissRequest=onClose,title={Text(stringResource(R.string.v_history))},text={Column(Modifier.verticalScroll(rememberScrollState())){
        SelectLabel(kind,kindLabels,{kind=it},enabled=p==null);TField(title,{title=it},R.string.item_title)
        TField(date,{date=it},R.string.event_date);Text("YYYY-MM-DD");TField(km,{km=it},R.string.v_mileage)
        if(kind in listOf("fuel","charge")){TField(quantity,{quantity=it},if(kind=="fuel")R.string.v_litres else R.string.v_kwh);if(kind=="fuel")Row{Checkbox(full,{full=it});Text(stringResource(R.string.v_full))}}
        TField(cost,{cost=it},R.string.record_cost);TField(cur,{cur=it},R.string.currency);IncludeExpenseField(expenseChoice,!busy);TField(notes,{notes=it},R.string.notes)
        OutlinedButton(onClick={docOpen=true}){Text(docs.firstOrNull{it.id==document}?.title?:stringResource(R.string.link_document))}
        if(result==null)Text(stringResource(R.string.invalid_fields),color=MaterialTheme.colorScheme.error)
        val doc=docs.firstOrNull{it.id==document}
        TextButton(onClick={languageOpen=true},enabled=!busy&&!modelDownloading){Text(stringResource(R.string.ocr_language)+": "+languages.first{it.tag==language}.label)}
        if(!modelReady){
            Text(stringResource(R.string.ocr_model_notice),style=MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick={
                modelDownloading=true;failed=false
                scope.launch{try{modelStore.download(language);modelReady=true}catch(e:CancellationException){throw e}catch(_:Exception){failed=true}finally{modelDownloading=false}}
            },enabled=!busy&&!modelDownloading){Text(stringResource(R.string.ocr_model_download))}
        }
        if(modelDownloading)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(failed&&!ocrOpen)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
        GalleryPhotoButton(enabled=!busy&&!modelDownloading,onPhoto=galleryImport)
        OutlinedButton(onClick={cameraOpen=true},enabled=!busy&&!modelDownloading){Text(stringResource(R.string.take_photo)+" · "+stringResource(R.string.v_mileage))}
        if(doc!=null)OutlinedButton(onClick={
            ocrOpen=true;busy=true;failed=false
            scope.launch{try{
                applyCandidate(doc.recognizedText.ifBlank{val image=store.preview(doc,maxSide=2400);try{LocalOcr(context).recognize(image,language)}finally{image.recycle()}})
            }catch(e:CancellationException){throw e}catch(_:Exception){failed=true}catch(_:LinkageError){failed=true}finally{busy=false}}
        },enabled=!busy&&!modelDownloading&&modelReady){Text(stringResource(R.string.recognize_text))}
    }},confirmButton={TextButton(onClick={result?.let{onSave(it,expenseChoice.included)}},enabled=result!=null&&expenseChoice.ready&&!busy&&!modelDownloading){Text(stringResource(R.string.save))}},dismissButton={TextButton(onClick=onClose,enabled=!busy&&!modelDownloading){Text(stringResource(R.string.back))}})
}
