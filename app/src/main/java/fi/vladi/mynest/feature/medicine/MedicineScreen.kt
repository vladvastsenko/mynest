package fi.vladi.mynest.feature.medicine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.withTransaction
import fi.vladi.mynest.R
import fi.vladi.mynest.data.*
import fi.vladi.mynest.feature.finance.*
import fi.vladi.mynest.feature.home.*
import fi.vladi.mynest.feature.inventory.*
import kotlinx.coroutines.*
import java.time.LocalDate

@Composable internal fun MedicineScreen(db:NestDatabase,modifier:Modifier=Modifier,initialRecord:String="",notifications:()->Unit){
 val context=LocalContext.current
 val dao=db.medicine()
 val store=remember(db,context){DocumentStore(context,db)}
 val medicines by remember(db){dao.observe()}.collectAsStateWithLifecycle(emptyList())
 val photos by remember(db){dao.photos()}.collectAsStateWithLifecycle(emptyList())
 val documents by remember(db){db.inventory().documents()}.collectAsStateWithLifecycle(emptyList())
 val scope=rememberCoroutineScope()
 var selected by rememberSaveable{mutableStateOf(initialRecord)}
 var edit by rememberSaveable{mutableStateOf<String?>(null)}
 var deleting by rememberSaveable{mutableStateOf<String?>(null)}
 var camera by rememberSaveable{mutableStateOf(false)}
 var viewing by rememberSaveable{mutableStateOf("")}
 var query by rememberSaveable{mutableStateOf("")}
 var busy by remember{mutableStateOf(false)}
 var failed by remember{mutableStateOf(false)}
 fun work(block:suspend()->Unit){if(!busy){busy=true;failed=false;scope.launch{try{block()}catch(e:CancellationException){throw e}catch(_:Exception){failed=true}finally{busy=false}}}}
 fun photo(id:String,bytes:ByteArray){work{db.withTransaction{val doc=store.importBytes(bytes,"Medicine photo");dao.link(MedicinePhoto(id,doc))};camera=false}}
 val current=medicines.firstOrNull{it.id==selected}
 val photoDoc=documents.firstOrNull{it.id==viewing}
 if(photoDoc!=null){FullDocumentViewer(photoDoc,store,0,1,{}, {viewing=""});return}
 if(camera&&current!=null){CapturePhoto({camera=false},modifier=modifier){bytes->photo(current.id,bytes)};return}
 if(edit!=null)MedicineEditor(medicines.firstOrNull{it.id==edit},busy,{edit=null}){m,cost->work{db.withTransaction{dao.save(m);db.saveRecordCost("medicine",m.id,"medicine",m.id,m.title,cost)};selected=m.id;edit=null}}
 if(deleting!=null)HDelete(busy,{deleting=null}){work{dao.delete(deleting!!);deleting=null;selected=""}}
 LazyColumn(modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
  if(busy)item{LinearProgressIndicator(Modifier.fillMaxWidth())}
  if(failed)item{Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)}
  if(current==null){
   item{Button(onClick={edit=""},enabled=!busy){Text("+ "+stringResource(R.string.med_cabinet))};OutlinedTextField(query,{query=it},label={Text(stringResource(R.string.search))},modifier=Modifier.fillMaxWidth())}
   items(medicines.filter{it.title.contains(query,true)||it.person.contains(query,true)},key={it.id}){m->Card(onClick={selected=m.id},modifier=Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){Text(m.title,style=MaterialTheme.typography.titleLarge);Text(m.quantity);if(m.expires.isNotBlank())Text(stringResource(R.string.expiry_date)+": "+m.expires,color=if(m.expires<LocalDate.now().toString())MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface);Text(m.person)}}}
  }else{
   item{TextButton(onClick={selected=""}){Text(stringResource(R.string.back))};Text(current.title,style=MaterialTheme.typography.headlineSmall);Text(current.quantity);Text(current.person);Text(stringResource(R.string.expiry_date)+": "+current.expires);Text(stringResource(R.string.med_dose)+": "+current.dose);Text(stringResource(R.string.med_times)+": "+current.times);Text(current.startDate+" — "+current.endDate);Text(current.notes);Row{TextButton(onClick={edit=current.id},enabled=!busy){Text(stringResource(R.string.edit))};TextButton(onClick={deleting=current.id},enabled=!busy){Text(stringResource(R.string.delete))}};OutlinedButton(onClick=notifications){Text(stringResource(R.string.notification_settings))}}
   item{Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){OutlinedButton(onClick={camera=true},enabled=!busy){Text(stringResource(R.string.scan))};GalleryPhotoButton(!busy){uri->work{db.withTransaction{val doc=store.import(uri);dao.link(MedicinePhoto(current.id,doc))}}}}}
   items(photos.filter{it.medicineId==current.id},key={it.documentId}){p->Row{TextButton(onClick={viewing=p.documentId},modifier=Modifier.weight(1f)){Text(documents.firstOrNull{it.id==p.documentId}?.title.orEmpty())};TextButton(onClick={work{dao.unlink(current.id,p.documentId)}}){Text(stringResource(R.string.delete))}}}
  }
 }
}
@Composable private fun MedicineEditor(old:Medicine?,busy:Boolean,close:()->Unit,save:(Medicine,RecordCost)->Unit){
 val id=rememberSaveable(old?.id){old?.id?:java.util.UUID.randomUUID().toString()}
 val initial=remember(id){old?:Medicine(id=id,startDate=LocalDate.now().toString())}
 val recordCost=rememberCostDraft("medicine",id)
 var title by rememberSaveable{mutableStateOf(initial.title)}
 var quantity by rememberSaveable{mutableStateOf(initial.quantity)}
 var expires by rememberSaveable{mutableStateOf(initial.expires)}
 var days by rememberSaveable{mutableStateOf(initial.reminderDays.toString())}
 var person by rememberSaveable{mutableStateOf(initial.person)}
 var dose by rememberSaveable{mutableStateOf(initial.dose)}
 var start by rememberSaveable{mutableStateOf(initial.startDate)}
 var end by rememberSaveable{mutableStateOf(initial.endDate)}
 var times by rememberSaveable{mutableStateOf(initial.times)}
 var notes by rememberSaveable{mutableStateOf(initial.notes)}
 var active by rememberSaveable{mutableStateOf(initial.active)}
 val candidate=runCatching{initial.copy(title=title.trim(),quantity=quantity,expires=expires,reminderDays=days.toInt(),person=person,dose=dose,startDate=start,endDate=end,times=medicineTimes(times).joinToString(","),notes=notes,active=active).also(::validateMedicine)}.getOrNull()
 HDialog(R.string.med_cabinet,busy,candidate!=null&&recordCost.value!=null,close,{candidate?.let{m->recordCost.value?.let{save(m,it)}}}){
  HField(title,{title=it},R.string.item_title,busy);HField(quantity,{quantity=it},R.string.med_quantity,busy)
  HDate(expires,{expires=it},R.string.expiry_date,optional=true,busy=busy);HField(days,{days=it},R.string.reminder_days,busy)
  HField(person,{person=it},R.string.med_person,busy);HField(dose,{dose=it},R.string.med_dose,busy)
  HDate(start,{start=it},R.string.med_start,busy=busy);HDate(end,{end=it},R.string.med_end,optional=true,busy=busy)
  HField(times,{times=it},R.string.med_times,busy);Text("08:00, 13:00, 20:00",style=MaterialTheme.typography.bodySmall)
  Row{Checkbox(active,{active=it},enabled=!busy);Text(stringResource(R.string.h_active))}
  HField(notes,{notes=it},R.string.notes,busy)
  RecordCostFields(recordCost,!busy)
 }
}
