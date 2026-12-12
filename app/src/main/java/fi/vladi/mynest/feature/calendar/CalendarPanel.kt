package fi.vladi.mynest.feature.calendar

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fi.vladi.mynest.R
import fi.vladi.mynest.core.*
import fi.vladi.mynest.data.*
import fi.vladi.mynest.feature.finance.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.UUID
import kotlinx.coroutines.delay

private val moduleLabels=mapOf("personal" to R.string.event_personal,"assets" to R.string.assets,"transport" to R.string.transport,"supplies" to R.string.supplies,"care" to R.string.home_care,"documents" to R.string.documents,"shopping" to R.string.shopping,"expenses" to R.string.expenses,"income" to R.string.income,"utilities" to R.string.h_utilities,"subscriptions" to R.string.h_subscriptions,"pets" to R.string.h_pets,"medicine" to R.string.med_cabinet)
private val repeatLabels=mapOf("none" to R.string.repeat_none,"daily" to R.string.repeat_daily,"weekly" to R.string.repeat_weekly,"monthly" to R.string.repeat_monthly,"yearly" to R.string.repeat_yearly)
private val moduleColors=mapOf("personal" to Color(0xFF628B75),"assets" to Color(0xFF52866C),"transport" to Color(0xFF4375AD),"supplies" to Color(0xFFB07D32),"care" to Color(0xFF8961AB),"documents" to Color(0xFF388A86),"shopping" to Color(0xFFC26D52),"expenses" to Color(0xFF828637),"income" to Color(0xFF437F68))

@Composable
internal fun CalendarPanel(entries:List<CalendarEntry>, assets:List<Asset>, documents:List<NestDocument>,
    onSave:(NestEvent,RecordCost?)->Unit,onDelete:(String)->Unit,onOpen:(String,String)->Unit,
    compact:Boolean=false,modifier:Modifier=Modifier,onNotifications:()->Unit={},vehicles:List<Vehicle> = emptyList(),products:List<StockProduct> = emptyList(),carePlans:List<CarePlan> = emptyList(),expenses:List<ExpenseEntry> = emptyList(),shoppingItems:List<ShoppingItem> = emptyList(),initialRecord:String="",incomes:List<Income> = emptyList(),homeLinks:Map<String,List<Pair<String,String>>> = emptyMap()) {
    val locale=LocalConfiguration.current.locales[0]
    var monthText by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var dayText by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    val month=YearMonth.parse(monthText)
    val day=LocalDate.parse(dayText)
    var today by remember{mutableStateOf(LocalDate.now())}
    LaunchedEffect(Unit){while(true){today=LocalDate.now();delay(30_000)}}
    val listDay=day
    var filter by rememberSaveable { mutableStateOf("") }
    var filterOpen by rememberSaveable { mutableStateOf(false) }
    var editorId by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var openedRecord by rememberSaveable{mutableStateOf("")}
    LaunchedEffect(initialRecord,entries){if(initialRecord.isNotBlank()&&openedRecord!=initialRecord){entries.firstOrNull{it.id==initialRecord}?.let{e->dayText=e.date.toString();monthText=YearMonth.from(e.date).toString();editorId=e.id;openedRecord=initialRecord}}}
    val editing=entries.firstOrNull{it.id==editorId}
    val shown=entries.filter{filter.isBlank()||it.module==filter}
    val dates=remember(shown,month){shown.flatMap{e->occurrences(e,month.atDay(1),month.atEndOfMonth()).map{it to e}}.groupBy({it.first},{it.second})}
    val events=calendarEventsOn(shown,listDay)
    val selectedLabel=listDay.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
    if(adding||editing!=null) EventEditor(editing,day,assets,documents,vehicles,products,carePlans,expenses,shoppingItems,incomes,homeLinks,
        onDismiss={adding=false;editorId=null},
        onSave={event,cost->
            if(adding)runCatching{LocalDate.parse(event.date)}.getOrNull()?.let{savedDay->dayText=savedDay.toString();monthText=YearMonth.from(savedDay).toString();if(filter.isNotBlank()&&filter!=event.module)filter=""}
            onSave(event,cost);adding=false;editorId=null
        },
        onDelete={onDelete(it);editorId=null},
        onOpen={m,id->editorId=null;onOpen(m,id)})
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(10.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(stringResource(R.string.calendar),style=MaterialTheme.typography.titleMedium,modifier=Modifier.weight(1f).then(if(compact)Modifier.clickable{onOpen("calendar","")} else Modifier))
                TextButton(onClick={dayText=today.toString();monthText=YearMonth.from(today).toString()}){Text(stringResource(R.string.event_today))}
                IconButton(onClick=onNotifications){Icon(Icons.Outlined.Notifications,stringResource(R.string.notification_settings))}
                IconButton(onClick={editorId=null;adding=true}){Icon(Icons.Outlined.Add,stringResource(R.string.add_event))}
            }
            if(events.isNotEmpty()||!compact) {
                Text(selectedLabel,style=MaterialTheme.typography.labelLarge)
                if(events.isEmpty())Text(stringResource(R.string.no_events),style=MaterialTheme.typography.bodySmall)
                events.forEach{ e ->
                    Row(Modifier.fillMaxWidth().clickable{if(e.module=="medicine"&&e.automatic)onOpen(e.module,e.recordId)else editorId=e.id}.padding(vertical=5.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        Surface(color=moduleColors[e.module]?:MaterialTheme.colorScheme.primary,shape=MaterialTheme.shapes.small,modifier=Modifier.size(8.dp)){}
                        Text(e.time.format(DateTimeFormatter.ofPattern("HH:mm")),style=MaterialTheme.typography.labelMedium)
                        Column(Modifier.weight(1f)){
                            Text(e.title,style=MaterialTheme.typography.bodyMedium)
                            Text(stringResource(if(e.id.startsWith("warranty:"))R.string.warranty_end else if(e.id.startsWith("document:"))R.string.expiry_date else moduleLabels[e.module]?:R.string.event_personal),style=MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
            Row(verticalAlignment=Alignment.CenterVertically) {
                IconButton(onClick={val m=month.minusMonths(1);monthText=m.toString();dayText=m.atDay(1).toString()}){Icon(Icons.Outlined.KeyboardArrowLeft,stringResource(R.string.previous_month))}
                Text(month.atDay(1).format(DateTimeFormatter.ofPattern("LLLL yyyy",locale)),modifier=Modifier.weight(1f),textAlign=TextAlign.Center,style=MaterialTheme.typography.titleMedium)
                IconButton(onClick={val m=month.plusMonths(1);monthText=m.toString();dayText=m.atDay(1).toString()}){Icon(Icons.Outlined.KeyboardArrowRight,stringResource(R.string.next_month))}
            }
            Row {
                val first=WeekFields.of(locale).firstDayOfWeek
                repeat(7){i->Text(first.plus(i.toLong()).getDisplayName(TextStyle.SHORT,locale),modifier=Modifier.weight(1f),textAlign=TextAlign.Center,style=MaterialTheme.typography.labelSmall)}
            }
            monthCells(month,locale).chunked(7).forEach { week ->
                Row {
                    week.forEach{ date ->
                        if(date==null)Spacer(Modifier.weight(1f).height(44.dp))
                        else Surface(onClick={
                            dayText=date.toString()
                            editorId=null
                            val existing=calendarEventsOn(entries,date)
                            // Never open a blank editor over existing events, even if a filter hides them.
                            if(existing.isNotEmpty()&&calendarEventsOn(shown,date).isEmpty())filter=""
                            adding=existing.isEmpty()
                        },modifier=Modifier.weight(1f).height(44.dp).padding(1.dp),
                            color=if(date==day)MaterialTheme.colorScheme.primaryContainer else Color.Transparent,shape=MaterialTheme.shapes.small) {
                            Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                                Text(date.dayOfMonth.toString(),color=if(date==today)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,style=MaterialTheme.typography.bodyMedium)
                                Row(horizontalArrangement=Arrangement.spacedBy(2.dp)){
                                    dates[date].orEmpty().map{it.module}.distinct().take(3).forEach{m->Surface(color=moduleColors[m]?:MaterialTheme.colorScheme.primary,shape=MaterialTheme.shapes.small,modifier=Modifier.size(5.dp)){}}
                                }
                            }
                        }
                    }
                }
            }
            Box {
                TextButton(onClick={filterOpen=true}){Text(if(filter.isBlank())stringResource(R.string.all_modules)else stringResource(moduleLabels.getValue(filter)))}
                DropdownMenu(expanded=filterOpen,onDismissRequest={filterOpen=false}){
                    DropdownMenuItem(text={Text(stringResource(R.string.all_modules))},onClick={filter="";filterOpen=false})
                    calendarModules.forEach{m->DropdownMenuItem(text={Text(stringResource(moduleLabels.getValue(m)))},onClick={filter=m;filterOpen=false})}
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable private fun EventEditor(entry:CalendarEntry?, day:LocalDate,assets:List<Asset>,documents:List<NestDocument>,vehicles:List<Vehicle>,products:List<StockProduct>,carePlans:List<CarePlan>,expenses:List<ExpenseEntry>,shoppingItems:List<ShoppingItem>,incomes:List<Income>,homeLinks:Map<String,List<Pair<String,String>>>,
    onDismiss:()->Unit,onSave:(NestEvent,RecordCost?)->Unit,onDelete:(String)->Unit,onOpen:(String,String)->Unit){
    val automatic=entry?.automatic==true
    val locale=LocalConfiguration.current.locales[0]
    val id=rememberSaveable(entry?.id){entry?.id?:UUID.randomUUID().toString()}
    val recordCost=if(automatic)null else rememberCostDraft("calendar",id)
    var dateOpen by rememberSaveable{mutableStateOf(false)}
    var timeOpen by rememberSaveable{mutableStateOf(false)}
    var title by rememberSaveable(entry?.id){mutableStateOf(entry?.title.orEmpty())}
    var date by rememberSaveable(entry?.id){mutableStateOf((entry?.date?:day).toString())}
    var time by rememberSaveable(entry?.id){mutableStateOf(entry?.time?.format(DateTimeFormatter.ofPattern("HH:mm"))?:"09:00")}
    var module by rememberSaveable(entry?.id){mutableStateOf(entry?.module?:"personal")}
    var record by rememberSaveable(entry?.id){mutableStateOf(entry?.recordId.orEmpty())}
    var repeatMode by rememberSaveable(entry?.id){mutableStateOf(entry?.repeat?:"none")}
    var offsets by rememberSaveable(entry?.id){mutableStateOf(entry?.reminders?.joinToString(",")?:"0")}
    var notes by rememberSaveable(entry?.id){mutableStateOf(entry?.notes.orEmpty())}
    var menu by remember{mutableStateOf("")}
    var confirm by remember{mutableStateOf(false)}
    val records=when(module){"assets"->assets.map{it.id to it.title};"documents"->documents.map{it.id to it.title};"transport"->vehicles.map{it.id to it.title};"supplies"->products.map{it.id to it.title};"care"->carePlans.map{it.id to it.title};"expenses"->expenses.map{it.key to it.title};"shopping"->shoppingItems.map{it.id to it.title};"income"->incomes.map{it.id to it.title};else->homeLinks[module].orEmpty()}
    val candidate=runCatching {
        require(title.isNotBlank())
        val parsedTime=LocalTime.parse(time).format(DateTimeFormatter.ofPattern("HH:mm"))
        val reminders=reminderOffsets(offsets).joinToString(",")
        if(automatic) NestEvent(id=id,time=parsedTime,reminders=reminders)
        else NestEvent(id,title.trim(),LocalDate.parse(date).toString(),parsedTime,module,record,repeatMode,reminders,notes)
    }.getOrNull()
    if(dateOpen){
        val initial=LocalDate.parse(date).coerceIn(LocalDate.of(1900,1,1),LocalDate.of(2200,12,31))
        val picker=rememberDatePickerState(initialSelectedDateMillis=initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),yearRange=1900..2200)
        DatePickerDialog(onDismissRequest={dateOpen=false},confirmButton={TextButton(onClick={
            picker.selectedDateMillis?.let{date=Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()}
            dateOpen=false
        },enabled=picker.selectedDateMillis!=null){Text(stringResource(R.string.save))}},dismissButton={TextButton(onClick={dateOpen=false}){Text(stringResource(R.string.back))}}){DatePicker(state=picker)}
    }
    if(timeOpen){
        val initial=LocalTime.parse(time)
        val picker=rememberTimePickerState(initialHour=initial.hour,initialMinute=initial.minute,is24Hour=true)
        AlertDialog(onDismissRequest={timeOpen=false},title={Text(stringResource(R.string.event_time))},text={TimeInput(state=picker)},confirmButton={TextButton(onClick={
            time=LocalTime.of(picker.hour,picker.minute).format(DateTimeFormatter.ofPattern("HH:mm"));timeOpen=false
        }){Text(stringResource(R.string.save))}},dismissButton={TextButton(onClick={timeOpen=false}){Text(stringResource(R.string.back))}})
    }
    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text(stringResource(R.string.delete))},text={Text(stringResource(R.string.confirm_delete))},confirmButton={TextButton(onClick={entry?.let{onDelete(it.id)}}){Text(stringResource(R.string.delete))}},dismissButton={TextButton(onClick={confirm=false}){Text(stringResource(R.string.back))}})
    AlertDialog(onDismissRequest=onDismiss,title={Text(stringResource(if(entry==null)R.string.add_event else R.string.edit))},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Box(Modifier.fillMaxWidth()) {
                OutlinedButton(onClick={menu="module"},enabled=!automatic,modifier=Modifier.fillMaxWidth()){
                    Text(stringResource(moduleLabels.getValue(module)),modifier=Modifier.weight(1f))
                    Icon(Icons.Outlined.ArrowDropDown,contentDescription=null)
                }
                DropdownMenu(expanded=menu=="module",onDismissRequest={menu=""}){calendarModules.forEach{m->DropdownMenuItem(text={Text(stringResource(moduleLabels.getValue(m)))},onClick={module=m;record="";menu=""})}}
            }
            OutlinedTextField(title,{title=it},enabled=!automatic,label={Text(stringResource(R.string.item_title))})
            OutlinedButton(onClick={dateOpen=true},enabled=!automatic,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.event_date)+": "+LocalDate.parse(date).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)))}
            OutlinedButton(onClick={timeOpen=true},modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.event_time)+": "+time)}
            if(records.isNotEmpty()&&!automatic)Box{
                OutlinedButton(onClick={menu="record"}){Text(records.firstOrNull{it.first==record}?.second?:stringResource(R.string.link_record))}
                DropdownMenu(expanded=menu=="record",onDismissRequest={menu=""}){
                    DropdownMenuItem(text={Text(stringResource(R.string.no_link))},onClick={record="";menu=""})
                    records.forEach{(id,name)->DropdownMenuItem(text={Text(name)},onClick={record=id;menu=""})}
                }
            }
            if(!automatic)Box{
                OutlinedButton(onClick={menu="repeat"}){Text(stringResource(repeatLabels.getValue(repeatMode)))}
                DropdownMenu(expanded=menu=="repeat",onDismissRequest={menu=""}){calendarRepeats.forEach{rep->DropdownMenuItem(text={Text(stringResource(repeatLabels.getValue(rep)))},onClick={repeatMode=rep;menu=""})}}
            }
            OutlinedTextField(offsets,{offsets=it},label={Text(stringResource(R.string.reminder_minutes))},supportingText={Text(stringResource(R.string.reminder_hint))})
            FlowRow(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                listOf(0 to R.string.event_at_time,60 to R.string.event_one_hour,1440 to R.string.event_one_day).forEach{(value,label)->
                    val active=runCatching{reminderOffsets(offsets)}.getOrDefault(emptyList())
                    FilterChip(selected=value in active,onClick={offsets=(if(value in active)active-value else active+value).joinToString(",")},label={Text(stringResource(label),style=MaterialTheme.typography.labelSmall)})
                }
            }
            if(!automatic)OutlinedTextField(notes,{notes=it},label={Text(stringResource(R.string.notes))})
            recordCost?.let{RecordCostFields(it)}
            if(entry!=null&&record.isNotBlank()&&records.any{it.first==record})TextButton(onClick={onOpen(module,record)}){Text(stringResource(R.string.open_record))}
            if(entry!=null&&!automatic)TextButton(onClick={confirm=true}){Text(stringResource(R.string.delete))}
            if(automatic)Text(stringResource(R.string.source_event_hint),style=MaterialTheme.typography.bodySmall)
        }
    },confirmButton={TextButton(enabled=candidate!=null&&(automatic||recordCost?.value!=null),onClick={candidate?.let{onSave(it,recordCost?.value)}}){Text(stringResource(R.string.save))}},dismissButton={TextButton(onClick=onDismiss){Text(stringResource(R.string.back))}})
}
