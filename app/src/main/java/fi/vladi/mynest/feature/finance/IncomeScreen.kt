package fi.vladi.mynest.feature.finance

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
import fi.vladi.mynest.monetization.LocalPremiumUi
import fi.vladi.mynest.core.*
import fi.vladi.mynest.data.*
import kotlinx.coroutines.*
import java.time.*
import java.math.BigInteger
import java.util.Locale
import java.util.UUID

@Composable private fun IncomeChoice(value:String,options:List<String>,label:Int,onChange:(String)->Unit){
    var open by remember{mutableStateOf(false)}
    Box{
        OutlinedButton(onClick={open=true}){Text(stringResource(label)+": "+value.ifBlank{stringResource(R.string.f_all)})}
        DropdownMenu(expanded=open,onDismissRequest={open=false}){
            options.distinct().forEach{option->DropdownMenuItem(text={Text(option.ifBlank{stringResource(R.string.f_all)})},onClick={onChange(option);open=false})}
        }
    }
}
@Composable internal fun IncomeScreen(db:NestDatabase,defaultCurrency:String,modifier:Modifier=Modifier,initialRecord:String="",onCompleted:()->Unit={}){
    val premium=LocalPremiumUi.current
    val entries by remember(db){db.incomes().observe()}.collectAsStateWithLifecycle(emptyList())
    val expenses by remember(db){db.expenseEntriesFlow()}.collectAsStateWithLifecycle(emptyList())
    val scope=rememberCoroutineScope()
    var month by rememberSaveable{mutableStateOf(if(initialRecord.isBlank())YearMonth.now().toString() else "")}
    var currency by rememberSaveable{mutableStateOf("")}
    var category by rememberSaveable{mutableStateOf("")}
    var query by rememberSaveable{mutableStateOf("")}
    var record by rememberSaveable{mutableStateOf(initialRecord)}
    var edit by rememberSaveable{mutableStateOf<String?>(null)}
    var delete by rememberSaveable{mutableStateOf<String?>(null)}
    var busy by remember{mutableStateOf(false)}
    var failed by remember{mutableStateOf(false)}
    val months=(listOf(YearMonth.now().toString())+entries.map{it.date.take(7)}+expenses.map{it.date.take(7)}).distinct().sortedDescending()
    val currencies=(listOf(defaultCurrency)+entries.map{it.currency}+expenses.map{it.currency}).distinct().sorted()
    val categories=entries.map{it.category}.filter{it.isNotBlank()}.distinct().sorted()
    val visible=entries.filter{(month.isBlank()||it.date.startsWith(month+"-"))&&(currency.isBlank()||currency==it.currency)&&(category.isBlank()||category==it.category)&&(record.isBlank()||record==it.id)&&(query.isBlank()||listOf(it.title,it.notes,it.category).any{v->v.contains(query,true)})}
    fun write(action:suspend ()->Unit,onDone:()->Unit){
        if(busy)return
        busy=true;failed=false
        scope.launch{try{action();onDone()}catch(e:CancellationException){throw e}catch(_:Exception){failed=true}finally{busy=false}}
    }
    val editing=edit
    if(editing!=null&&(editing.isBlank()||entries.any{it.id==editing})) IncomeEditor(entries.firstOrNull{it.id==editing},defaultCurrency,busy,failed,{edit=null;failed=false}){value->write({db.incomes().save(value)}){onCompleted();edit=null;month=value.date.take(7);currency="";category="";record="";query=""}}
    if(delete!=null) AlertDialog(onDismissRequest={if(!busy){delete=null;failed=false}},title={Text(stringResource(R.string.delete))},text={Text(stringResource(R.string.confirm_delete))},confirmButton={TextButton(enabled=!busy,onClick={delete?.let{id->write({db.incomes().delete(id)}){delete=null}}}){Text(stringResource(R.string.delete))}},dismissButton={TextButton(enabled=!busy,onClick={delete=null;failed=false}){Text(stringResource(R.string.back))}})
    LazyColumn(modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        item{Button(onClick={edit="";failed=false},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("+ "+stringResource(R.string.income))}}
        item{IncomeChoice(month,listOf("")+months,R.string.f_month){month=it};IncomeChoice(currency,listOf("")+currencies,R.string.currency){currency=it};IncomeChoice(category,listOf("")+categories,R.string.item_category){category=it}
            OutlinedTextField(query,{query=it},label={Text(stringResource(R.string.search))},singleLine=true,modifier=Modifier.fillMaxWidth())
            if(record.isNotBlank())TextButton(onClick={record=""}){Text(stringResource(R.string.f_all))}
            if(failed)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
        }
        items(currencies.filter{currency.isBlank()||it==currency}){code->
            val income=incomeTotal(entries,code,month)
            val spending=expenseTotal(filterExpenses(expenses,ExpenseFilter(month,code)))
            val balance=incomeBalance(entries,expenses,code,month)
            Card(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                Text(code,style=MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.income)+": "+moneyText(income,code))
                Text(stringResource(R.string.expenses)+": "+moneyText(spending,code))
                Text(stringResource(R.string.income_balance)+": "+moneyText(balance,code),style=MaterialTheme.typography.titleLarge,color=if(balance.signum()<0)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                if(category.isNotBlank()||query.isNotBlank()||record.isNotBlank())Text(stringResource(R.string.income_filtered)+": "+moneyText(incomeTotal(visible,code),code))
                if(premium.allowed){
                val end=runCatching{YearMonth.parse(month)}.getOrDefault(YearMonth.now())
                val series=(5L downTo 0L).map{offset->val m=end.minusMonths(offset).toString();m to incomeTotal(entries,code,m)}
                val max=series.maxOfOrNull{it.second}?:BigInteger.ZERO
                series.forEach{(m,total)->
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(m);Text(moneyText(total,code))}
                    LinearProgressIndicator(progress={if(max.signum()==0)0f else (total.toDouble()/max.toDouble()).toFloat().coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth())
                }
                }else OutlinedButton(onClick=premium.open){Text(stringResource(R.string.v_statistics)+" · Premium")}
            }}
        }
        items(visible,key={it.id}){value->Card(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){
            Text(value.title,style=MaterialTheme.typography.titleMedium)
            Text(value.date+" · "+moneyText(BigInteger.valueOf(value.minor),value.currency))
            if(value.category.isNotBlank())Text(value.category)
            if(value.notes.isNotBlank())Text(value.notes)
            Row{TextButton(onClick={edit=value.id;failed=false},enabled=!busy){Text(stringResource(R.string.edit))};TextButton(onClick={delete=value.id;failed=false},enabled=!busy){Text(stringResource(R.string.delete))}}
        }}}
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun IncomeEditor(old:Income?,defaultCurrency:String,busy:Boolean,failed:Boolean,onClose:()->Unit,onSave:(Income)->Unit){
    val id=rememberSaveable{old?.id?:UUID.randomUUID().toString()}
    var title by rememberSaveable{mutableStateOf(old?.title.orEmpty())}
    var date by rememberSaveable{mutableStateOf(old?.date?:LocalDate.now().toString())}
    var amount by rememberSaveable{mutableStateOf(old?.let{formatMoneyMinor(it.minor,it.currency)}.orEmpty())}
    var currency by rememberSaveable{mutableStateOf(old?.currency?:defaultCurrency)}
    var category by rememberSaveable{mutableStateOf(old?.category.orEmpty())}
    var notes by rememberSaveable{mutableStateOf(old?.notes.orEmpty())}
    var picking by rememberSaveable{mutableStateOf(false)}
    val result=runCatching{val c=currency.trim().uppercase(Locale.ROOT);Income(id,title.trim(),date,c,parseMoneyMinor(amount,c)?:error("Amount required"),category.trim(),notes.trim()).also{validateIncome(it)}}.getOrNull()
    if(picking){
        val initial=LocalDate.parse(date).coerceIn(LocalDate.of(1900,1,1),LocalDate.of(2200,12,31))
        val picker=rememberDatePickerState(initialSelectedDateMillis=initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),yearRange=1900..2200)
        DatePickerDialog(onDismissRequest={picking=false},confirmButton={TextButton(onClick={picker.selectedDateMillis?.let{date=Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()};picking=false}){Text(stringResource(R.string.save))}},dismissButton={TextButton(onClick={picking=false}){Text(stringResource(R.string.back))}}){DatePicker(state=picker)}
    }
    AlertDialog(onDismissRequest={if(!busy)onClose()},title={Text(stringResource(R.string.income))},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
        OutlinedTextField(title,{title=it},label={Text(stringResource(R.string.item_title))},enabled=!busy,singleLine=true)
        OutlinedButton(onClick={picking=true},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.event_date)+": "+date)}
        OutlinedTextField(amount,{amount=it},label={Text(stringResource(R.string.price))},enabled=!busy,singleLine=true)
        OutlinedTextField(currency,{currency=it},label={Text(stringResource(R.string.currency))},enabled=!busy,singleLine=true)
        OutlinedTextField(category,{category=it},label={Text(stringResource(R.string.item_category))},enabled=!busy,singleLine=true)
        OutlinedTextField(notes,{notes=it},label={Text(stringResource(R.string.notes))},enabled=!busy)
        if(failed)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
    }},confirmButton={TextButton(onClick={result?.let(onSave)},enabled=result!=null&&!busy){Text(stringResource(R.string.save))}},dismissButton={TextButton(onClick=onClose,enabled=!busy){Text(stringResource(R.string.back))}})
}
