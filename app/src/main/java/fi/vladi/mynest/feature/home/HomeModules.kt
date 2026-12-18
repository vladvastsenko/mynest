package fi.vladi.mynest.feature.home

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
import fi.vladi.mynest.core.*
import fi.vladi.mynest.data.*
import androidx.room.withTransaction
import fi.vladi.mynest.feature.finance.*
import fi.vladi.mynest.monetization.AccessState
import fi.vladi.mynest.monetization.CrownMark
import fi.vladi.mynest.monetization.planStatusLabel
import kotlinx.coroutines.*
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.Instant
import java.math.BigInteger
import java.util.Locale
import java.util.UUID

@Composable internal fun HField(value:String,change:(String)->Unit,label:Int,busy:Boolean=false){
 OutlinedTextField(value,change,label={Text(stringResource(label))},enabled=!busy,modifier=Modifier.fillMaxWidth())
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun HDate(value:String,change:(String)->Unit,label:Int,optional:Boolean=false,busy:Boolean=false){
 var show by remember{mutableStateOf(false)}
 Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
  OutlinedButton(onClick={show=true},enabled=!busy,modifier=Modifier.weight(1f)){Text(stringResource(label)+": "+value.ifBlank{"—"})}
  if(optional&&value.isNotBlank())TextButton(onClick={change("")},enabled=!busy){Text("×")}
 }
 if(show){
  val initial=runCatching{LocalDate.parse(value)}.getOrDefault(LocalDate.now()).coerceIn(LocalDate.of(1900,1,1),LocalDate.of(2200,12,31))
  val picker=rememberDatePickerState(initialSelectedDateMillis=initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),yearRange=1900..2200)
  DatePickerDialog(onDismissRequest={show=false},confirmButton={TextButton(onClick={picker.selectedDateMillis?.let{change(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString())};show=false}){Text(stringResource(R.string.save))}},dismissButton={TextButton(onClick={show=false}){Text(stringResource(R.string.back))}}){DatePicker(state=picker)}
 }
}
@Composable private fun HChoice(value:String,options:List<Pair<String,String>>,change:(String)->Unit,busy:Boolean){
 var open by remember{mutableStateOf(false)}
 Box{OutlinedButton(onClick={open=true},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text(options.firstOrNull{it.first==value}?.second?:value)}
 DropdownMenu(expanded=open,onDismissRequest={open=false}){options.forEach{(key,label)->DropdownMenuItem(text={Text(label)},onClick={change(key);open=false})}}}
}
@Composable internal fun HDialog(title:Int,busy:Boolean,valid:Boolean,onClose:()->Unit,onSave:()->Unit,content:@Composable ColumnScope.()->Unit){
 AlertDialog(onDismissRequest={if(!busy)onClose()},title={Text(stringResource(title))},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp),content=content)},confirmButton={TextButton(onClick=onSave,enabled=valid&&!busy){Text(stringResource(R.string.save))}},dismissButton={TextButton(onClick=onClose,enabled=!busy){Text(stringResource(R.string.back))}})
}
@Composable internal fun HDelete(busy:Boolean,onClose:()->Unit,onDelete:()->Unit){
 AlertDialog(onDismissRequest={if(!busy)onClose()},title={Text(stringResource(R.string.delete))},text={Text(stringResource(R.string.confirm_delete))},confirmButton={TextButton(onClick=onDelete,enabled=!busy){Text(stringResource(R.string.delete))}},dismissButton={TextButton(onClick=onClose,enabled=!busy){Text(stringResource(R.string.back))}})
}
@Composable private fun HActions(busy:Boolean,onEdit:()->Unit,onDelete:()->Unit){
 Row{TextButton(onClick=onEdit,enabled=!busy){Text(stringResource(R.string.edit))};TextButton(onClick=onDelete,enabled=!busy){Text(stringResource(R.string.delete))}}
}

@Composable internal fun HomePaymentsScreen(db:NestDatabase,module:String,defaultCurrency:String,modifier:Modifier=Modifier,initialRecord:String="",access:AccessState?=null,onPlan:()->Unit={}){
 val dao=db.home()
 val payments by remember(db){dao.payments()}.collectAsStateWithLifecycle(emptyList())
 val meters by remember(db){dao.meters()}.collectAsStateWithLifecycle(emptyList())
 val readings by remember(db){dao.readings()}.collectAsStateWithLifecycle(emptyList())
 val expenses by remember(db){db.finance().expenses()}.collectAsStateWithLifecycle(emptyList())
 var tab by rememberSaveable{mutableIntStateOf(0)}
 var selectedMeter by rememberSaveable{mutableStateOf("")}
 LaunchedEffect(initialRecord,meters){if(module=="utilities"&&initialRecord.isNotBlank()&&meters.any{it.id==initialRecord}){tab=1;selectedMeter=initialRecord}}
 var editPayment by rememberSaveable{mutableStateOf<String?>(null)}
 var showCatalog by rememberSaveable{mutableStateOf(false)}
 var presetSubscription by rememberSaveable{mutableStateOf("")}
 var editMeter by rememberSaveable{mutableStateOf<String?>(null)}
 var editReading by rememberSaveable{mutableStateOf<String?>(null)}
 var pay by rememberSaveable{mutableStateOf<String?>(null)}
 var deleting by rememberSaveable{mutableStateOf("")}
 var filter by rememberSaveable{mutableStateOf(initialRecord)}
 var busy by remember{mutableStateOf(false)}
 var failed by remember{mutableStateOf(false)}
 val scope=rememberCoroutineScope()
 fun work(block:suspend()->Unit){if(!busy){busy=true;failed=false;scope.launch{try{block()}catch(e:CancellationException){throw e}catch(_:Exception){failed=true}finally{busy=false}}}}
 val visible=payments.filter{it.module==module&&(filter.isBlank()||it.id==filter)}
 val meter=meters.firstOrNull{it.id==selectedMeter}
 if(showCatalog)SubscriptionCatalogDialog(busy,{showCatalog=false}){name->presetSubscription=name;showCatalog=false;editPayment=""}
 if(editPayment!=null)PaymentEditor(payments.firstOrNull{it.id==editPayment},module,defaultCurrency,busy,{editPayment=null},presetSubscription){p,paidDate->work{db.withTransaction{dao.savePayment(p);if(paidDate!=null)db.confirmHomePayment(p,paidDate,p.minor)};editPayment=null;filter=""}}
 if(editMeter!=null)MeterEditor(meters.firstOrNull{it.id==editMeter},busy,{editMeter=null}){m,cost->work{db.withTransaction{dao.saveMeter(m);db.saveRecordCost("meter",m.id,"utilities",m.id,m.title,cost)};editMeter=null;selectedMeter=m.id}}
 if(editReading!=null&&meter!=null)ReadingEditor(readings.firstOrNull{it.id==editReading},meter,readings.filter{it.meterId==meter.id},busy,{editReading=null}){r,cost->work{db.withTransaction{dao.saveReading(r);db.saveRecordCost("meter-reading",r.id,"utilities",meter.id,meter.title,cost)};editReading=null}}
 payments.firstOrNull{it.id==pay}?.let{p->PayEditor(p,busy,{pay=null}){date,amount,include->work{db.confirmHomePayment(p,date,amount,include);pay=null}}}
 if(deleting.isNotBlank())HDelete(busy,{deleting=""}){work{val id=deleting.substringAfter(":");when(deleting.substringBefore(":")){"payment"->dao.deletePayment(id);"meter"->{dao.deleteMeter(id);selectedMeter=""};"reading"->dao.deleteReading(id)};deleting=""}}
 LazyColumn(modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
  if(busy)item{LinearProgressIndicator(Modifier.fillMaxWidth())}
  if(failed)item{Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)}
  if(module=="utilities")item{Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){FilterChip(tab==0,{tab=0},{Text(stringResource(R.string.h_payments))});FilterChip(tab==1,{tab=1},{Text(stringResource(R.string.h_meters))})}}
  if(tab==0){
   // Project the account-wide entitlement instead of inserting a recurring household expense.
   if(module=="subscriptions"&&access!=null){
    item(key="mynest-managed-subscription"){
     val premium=access.mode==AccessMode.PREMIUM
     val manage=ownSubscriptionCanManage(if(access.localTrial==fi.vladi.mynest.core.LocalTrial.ACTIVE) fi.vladi.mynest.core.AccessMode.FREE_ONLINE else access.mode,access.pending)
     Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=if(premium)MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)){
      Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
       Row(horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
        CrownMark(premium,Modifier.size(32.dp))
        Column(Modifier.weight(1f)){
         Text("MyNest",style=MaterialTheme.typography.titleLarge)
         Text(stringResource(planStatusLabel(access)))
        }
       }
       if(access.testPlan!=TestPlan.REAL)Text(stringResource(R.string.qa_title),style=MaterialTheme.typography.bodySmall)
       else if(access.localTrial!=fi.vladi.mynest.core.LocalTrial.ACTIVE) Text("Google Play",style=MaterialTheme.typography.bodySmall)
       if(manage)OutlinedButton(onClick=onPlan,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.manage_subscription))}
       else Button(onClick=onPlan,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.subscribe_premium))}
      }
     }
    }
   }
   item{Button(onClick={presetSubscription="";if(module=="subscriptions")showCatalog=true else editPayment=""},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("+ "+stringResource(if(module=="subscriptions")R.string.h_subscriptions else R.string.h_payments))}}
   if(filter.isNotBlank())item{TextButton(onClick={filter=""}){Text(stringResource(R.string.f_all))}}
   items(visible,key={it.id}){p->Card(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
    if(module=="subscriptions")Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){SubscriptionArtwork(p.title);Text(p.title,style=MaterialTheme.typography.titleLarge,modifier=Modifier.weight(1f))}
    else Text(p.title,style=MaterialTheme.typography.titleLarge)
    Text(moneyText(BigInteger.valueOf(p.minor),p.currency))
    Text(if(p.active)stringResource(R.string.h_next_date)+": "+p.due else stringResource(R.string.h_paid))
    if(p.months>0)Text(stringResource(R.string.h_month_interval)+": "+p.months)
    if(p.notes.isNotBlank())Text(p.notes)
    if(p.active)Button(onClick={pay=p.id},enabled=!busy){Text(stringResource(R.string.h_pay))}
    HActions(busy,{presetSubscription="";editPayment=p.id},{deleting="payment:"+p.id})
   }}}
   item{Text(stringResource(R.string.h_paid),style=MaterialTheme.typography.titleLarge)}
   items(expenses.filter{it.module==module&&(filter.isBlank()||it.recordId==filter)},key={it.id}){e->ListItem(headlineContent={Text(e.title)},supportingContent={Text(e.date)},trailingContent={Text(moneyText(BigInteger.valueOf(e.minor),e.currency))})}
  }else if(meter==null){
   item{Button(onClick={editMeter=""},enabled=!busy){Text("+ "+stringResource(R.string.h_meters))}}
   items(meters,key={it.id}){m->Card(onClick={selectedMeter=m.id},modifier=Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){Text(m.title,style=MaterialTheme.typography.titleLarge);Text(m.unit);Text(readings.filter{it.meterId==m.id}.maxByOrNull{it.date}?.value.orEmpty())}}}
  }else{
   item{TextButton(onClick={selectedMeter=""}){Text(stringResource(R.string.back))};Text(meter.title,style=MaterialTheme.typography.titleLarge);Text(meter.notes);HActions(busy,{editMeter=meter.id},{deleting="meter:"+meter.id});Button(onClick={editReading=""},enabled=!busy){Text("+ "+stringResource(R.string.h_reading))}}
   items(meterConsumption(readings.filter{it.meterId==meter.id}),key={it.first.id}){(r,delta)->Card(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){Text(r.date);Text(r.value+" "+meter.unit,style=MaterialTheme.typography.titleMedium);delta?.let{Text(stringResource(R.string.h_consumption)+": "+stockText(it)+" "+meter.unit)};HActions(busy,{editReading=r.id},{deleting="reading:"+r.id})}}}
  }
 }
}
@Composable private fun PaymentEditor(old:HomePayment?,module:String,currency:String,busy:Boolean,close:()->Unit,preset:String,save:(HomePayment,String?)->Unit){
 val id=rememberSaveable(old?.id){old?.id?:UUID.randomUUID().toString()}
 var title by rememberSaveable{mutableStateOf(old?.title?:preset)};var due by rememberSaveable{mutableStateOf(old?.due?:LocalDate.now().toString())}
 var cur by rememberSaveable{mutableStateOf(old?.currency?:currency)};var amount by rememberSaveable{mutableStateOf(formatMoneyMinor(old?.minor,old?.currency?:currency))}
 var months by rememberSaveable{mutableStateOf((old?.months?:1).toString())};var days by rememberSaveable{mutableStateOf((old?.reminderDays?:3).toString())}
 var notes by rememberSaveable{mutableStateOf(old?.notes.orEmpty())};var active by rememberSaveable{mutableStateOf(old?.active?:true)}
 var include by rememberSaveable{mutableStateOf(false)};var paidDate by rememberSaveable{mutableStateOf(LocalDate.now().toString())}
 val candidate=runCatching{val c=cur.trim().uppercase(Locale.ROOT);HomePayment(id,module,title.trim(),due,c,parseMoneyMinor(amount,c)?:error("Amount required"),months.toInt(),if(old?.due==due)old.anchor else LocalDate.parse(due).dayOfMonth,days.toInt(),active,notes).also(::validateHomePayment)}.getOrNull()
 HDialog(R.string.h_payments,busy,candidate!=null&&(!include||(active&&runCatching{LocalDate.parse(paidDate)<=LocalDate.now()}.getOrDefault(false))),close,{candidate?.let{save(it,paidDate.takeIf{include&&old==null})}}){
  if(module=="subscriptions")SubscriptionCatalogPicker(busy){title=it}
  HField(title,{title=it},R.string.item_title,busy);HDate(due,{due=it},R.string.h_next_date,busy=busy);HField(amount,{amount=it},R.string.price,busy);HField(cur,{cur=it},R.string.currency,busy);HField(months,{months=it},R.string.h_month_interval,busy);Text(stringResource(R.string.h_once_hint),style=MaterialTheme.typography.bodySmall);HField(days,{days=it},R.string.reminder_days,busy);HField(notes,{notes=it},R.string.notes,busy)
  Row{Checkbox(active,{active=it;if(!it)include=false},enabled=!busy);Text(stringResource(R.string.h_active))}
  if(old==null&&active){Row{Checkbox(include,{include=it},enabled=!busy);Text(stringResource(R.string.add_to_expenses))};if(include){Text(stringResource(R.string.h_pay),style=MaterialTheme.typography.bodySmall);HDate(paidDate,{paidDate=it},R.string.purchase_date,busy=busy)}}
 }
}
@Composable private fun PayEditor(p:HomePayment,busy:Boolean,close:()->Unit,save:(String,Long,Boolean)->Unit){
 var date by rememberSaveable{mutableStateOf(LocalDate.now().toString())};var amount by rememberSaveable{mutableStateOf(formatMoneyMinor(p.minor,p.currency))};var include by rememberSaveable{mutableStateOf(true)}
 val value=runCatching{require(LocalDate.parse(date)<=LocalDate.now());parseMoneyMinor(amount,p.currency)?.also{require(it>=0)}}.getOrNull()
 HDialog(R.string.h_pay,busy,value!=null,close,{value?.let{save(date,it,include)}}){Text(p.title+" · "+p.currency);HDate(date,{date=it},R.string.event_date,busy=busy);HField(amount,{amount=it},R.string.record_cost,busy);Row{Checkbox(include,{include=it},enabled=!busy);Text(stringResource(R.string.add_to_expenses))}}
}
@Composable private fun MeterEditor(old:HomeMeter?,busy:Boolean,close:()->Unit,save:(HomeMeter,RecordCost)->Unit){
 val id=rememberSaveable(old?.id){old?.id?:UUID.randomUUID().toString()}
 val recordCost=rememberCostDraft("meter",id)
 var title by rememberSaveable{mutableStateOf(old?.title.orEmpty())};var unit by rememberSaveable{mutableStateOf(old?.unit.orEmpty())};var notes by rememberSaveable{mutableStateOf(old?.notes.orEmpty())}
 HDialog(R.string.h_meters,busy,title.isNotBlank()&&unit.isNotBlank()&&recordCost.value!=null,close,{recordCost.value?.let{save(HomeMeter(id,title.trim(),unit.trim(),notes),it)}}){HField(title,{title=it},R.string.item_title,busy);HField(unit,{unit=it},R.string.units,busy);HField(notes,{notes=it},R.string.notes,busy);RecordCostFields(recordCost,!busy)}
}
@Composable private fun ReadingEditor(old:MeterReading?,meter:HomeMeter,rows:List<MeterReading>,busy:Boolean,close:()->Unit,save:(MeterReading,RecordCost)->Unit){
 val id=rememberSaveable(old?.id){old?.id?:UUID.randomUUID().toString()}
 val recordCost=rememberCostDraft("meter-reading",id)
 var date by rememberSaveable{mutableStateOf(old?.date?:LocalDate.now().toString())};var value by rememberSaveable{mutableStateOf(old?.value.orEmpty())}
 val candidate=runCatching{MeterReading(id,meter.id,date,stockText(stockAmount(value))).also{validateMeterReadings(rows.filterNot{it.id==id}+it)}}.getOrNull()
 HDialog(R.string.h_reading,busy,candidate!=null&&recordCost.value!=null,close,{candidate?.let{r->recordCost.value?.let{save(r,it)}}}){Text(meter.title+" · "+meter.unit);HDate(date,{date=it},R.string.event_date,busy=busy);HField(value,{value=it},R.string.h_reading,busy);if(candidate==null&&value.isNotBlank())Text(stringResource(R.string.invalid_fields),color=MaterialTheme.colorScheme.error);RecordCostFields(recordCost,!busy)}
}
@Composable internal fun PetsScreen(db:NestDatabase,modifier:Modifier=Modifier,initialRecord:String=""){
 val dao=db.home()
 val pets by remember(db){dao.pets()}.collectAsStateWithLifecycle(emptyList())
 val records by remember(db){dao.petRecords()}.collectAsStateWithLifecycle(emptyList())
 var selected by rememberSaveable{mutableStateOf(initialRecord)}
 var editPet by rememberSaveable{mutableStateOf<String?>(null)}
 var editRecord by rememberSaveable{mutableStateOf<String?>(null)}
 var deleting by rememberSaveable{mutableStateOf("")}
 var busy by remember{mutableStateOf(false)};var failed by remember{mutableStateOf(false)}
 val scope=rememberCoroutineScope()
 fun work(block:suspend()->Unit){if(!busy){busy=true;failed=false;scope.launch{try{block()}catch(e:CancellationException){throw e}catch(_:Exception){failed=true}finally{busy=false}}}}
 val pet=pets.firstOrNull{it.id==selected}
 if(editPet!=null)PetEditor(pets.firstOrNull{it.id==editPet},busy,{editPet=null}){p,cost->work{db.withTransaction{dao.savePet(p);db.saveRecordCost("pet",p.id,"pets",p.id,p.title,cost)};editPet=null;selected=p.id}}
 if(editRecord!=null&&pet!=null)PetRecordEditor(records.firstOrNull{it.id==editRecord},pet,busy,{editRecord=null}){r,cost->work{db.withTransaction{dao.savePetRecord(r);db.saveRecordCost("pet-record",r.id,"pets",r.petId,r.title,cost)};editRecord=null}}
 if(deleting.isNotBlank())HDelete(busy,{deleting=""}){work{val id=deleting.substringAfter(":");if(deleting.startsWith("pet:")){dao.deletePet(id);selected=""}else dao.deletePetRecord(id);deleting=""}}
 LazyColumn(modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
  if(busy)item{LinearProgressIndicator(Modifier.fillMaxWidth())};if(failed)item{Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)}
  if(pet==null){item{Button(onClick={editPet=""},enabled=!busy){Text("+ "+stringResource(R.string.h_pets))}};items(pets,key={it.id}){p->Card(onClick={selected=p.id},modifier=Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){Text(p.title,style=MaterialTheme.typography.titleLarge);Text(p.species);Text(p.birthday)}}}}
  else{
   item{TextButton(onClick={selected=""}){Text(stringResource(R.string.back))};Text(pet.title,style=MaterialTheme.typography.headlineSmall);Text(pet.species+" · "+pet.birthday);Text(pet.notes);HActions(busy,{editPet=pet.id},{deleting="pet:"+pet.id});Button(onClick={editRecord=""},enabled=!busy){Text("+ "+stringResource(R.string.h_pet_record))}}
   items(records.filter{it.petId==pet.id},key={it.id}){r->Card(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){Text(r.title,style=MaterialTheme.typography.titleMedium);Text(stringResource(petKindLabel(r.kind))+" · "+r.date);if(r.nextDate.isNotBlank())Text(stringResource(R.string.h_next_date)+": "+r.nextDate);Text(r.notes);HActions(busy,{editRecord=r.id},{deleting="record:"+r.id})}}}
  }
 }
}
private fun petKindLabel(kind:String)=when(kind){"vaccine"->R.string.h_vaccine;"feeding"->R.string.h_feeding;else->R.string.h_vet}
@Composable private fun PetEditor(old:Pet?,busy:Boolean,close:()->Unit,save:(Pet,RecordCost)->Unit){
 val id=rememberSaveable(old?.id){old?.id?:UUID.randomUUID().toString()}
 val recordCost=rememberCostDraft("pet",id)
 var title by rememberSaveable{mutableStateOf(old?.title.orEmpty())};var species by rememberSaveable{mutableStateOf(old?.species.orEmpty())};var birth by rememberSaveable{mutableStateOf(old?.birthday.orEmpty())};var notes by rememberSaveable{mutableStateOf(old?.notes.orEmpty())}
 HDialog(R.string.h_pets,busy,title.isNotBlank()&&species.isNotBlank()&&runCatching{parseIsoDate(birth)?.let{it<=LocalDate.now()}!=false}.getOrDefault(false)&&recordCost.value!=null,close,{recordCost.value?.let{save(Pet(id,title.trim(),species.trim(),birth,notes),it)}}){HField(title,{title=it},R.string.item_title,busy);HField(species,{species=it},R.string.h_species,busy);HDate(birth,{birth=it},R.string.h_birthday,true,busy);HField(notes,{notes=it},R.string.notes,busy);RecordCostFields(recordCost,!busy)}
}
@Composable private fun PetRecordEditor(old:PetRecord?,pet:Pet,busy:Boolean,close:()->Unit,save:(PetRecord,RecordCost)->Unit){
 val id=rememberSaveable(old?.id){old?.id?:UUID.randomUUID().toString()}
 val recordCost=rememberCostDraft("pet-record",id)
 var kind by rememberSaveable{mutableStateOf(old?.kind?:"vaccine")};var title by rememberSaveable{mutableStateOf(old?.title.orEmpty())};var date by rememberSaveable{mutableStateOf(old?.date?:LocalDate.now().toString())};var next by rememberSaveable{mutableStateOf(old?.nextDate.orEmpty())};var repeat by rememberSaveable{mutableStateOf(old?.repeat?:"none")};var days by rememberSaveable{mutableStateOf((old?.reminderDays?:1).toString())};var notes by rememberSaveable{mutableStateOf(old?.notes.orEmpty())}
 val candidate=runCatching{PetRecord(id,pet.id,kind,title.trim(),date,next,repeat,days.toInt(),notes).also(::validatePetRecord)}.getOrNull()
 HDialog(R.string.h_pet_record,busy,candidate!=null&&recordCost.value!=null,close,{candidate?.let{r->recordCost.value?.let{save(r,it)}}}){
  HChoice(kind,petKinds.map{it to stringResource(petKindLabel(it))},{kind=it},busy);HField(title,{title=it},R.string.item_title,busy);HDate(date,{date=it},R.string.event_date,busy=busy);HDate(next,{next=it;if(it.isBlank())repeat="none"},R.string.h_next_date,true,busy)
  if(next.isNotBlank())HChoice(repeat,calendarRepeats.zip(listOf(R.string.repeat_none,R.string.repeat_daily,R.string.repeat_weekly,R.string.repeat_monthly,R.string.repeat_yearly)).map{it.first to stringResource(it.second)},{repeat=it},busy)
  HField(days,{days=it},R.string.reminder_days,busy);HField(notes,{notes=it},R.string.notes,busy);RecordCostFields(recordCost,!busy)
 }
}
