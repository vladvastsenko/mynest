package fi.vladi.mynest.feature.care
import android.net.Uri
import androidx.room.withTransaction
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fi.vladi.mynest.R
import fi.vladi.mynest.monetization.LocalPremiumUi
import fi.vladi.mynest.feature.inventory.GalleryPhotoButton
import fi.vladi.mynest.core.*
import fi.vladi.mynest.data.*
import kotlinx.coroutines.*
import java.math.BigInteger
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import java.util.UUID

internal val categoryResources=mapOf("personal" to R.string.event_personal,"assets" to R.string.assets,"transport" to R.string.transport,"care" to R.string.home_care,"supplies" to R.string.supplies,"shopping" to R.string.shopping,"documents" to R.string.documents,"utilities" to R.string.h_utilities,"subscriptions" to R.string.h_subscriptions,"pets" to R.string.h_pets,"medicine" to R.string.med_cabinet,"calendar" to R.string.calendar,"other" to R.string.f_other)
internal fun categoryName(context:android.content.Context,key:String):String=categoryResources[key]?.let{context.getString(it)}?:key.removePrefix("custom:").ifBlank{context.getString(R.string.f_all)}
@Composable private fun categoryName(key:String):String=categoryName(LocalContext.current,key)
@Composable private fun FinanceField(value:String,change:(String)->Unit,label:Int,enabled:Boolean=true){OutlinedTextField(value,change,label={Text(stringResource(label))},singleLine=true,enabled=enabled,modifier=Modifier.fillMaxWidth())}
@Composable private fun FinanceChoice(selected:String,choices:List<Pair<String,String>>,label:Int,change:(String)->Unit,enabled:Boolean=true){
 var open by remember{mutableStateOf(false)}
 Box{OutlinedButton(onClick={open=true},enabled=enabled){Text(choices.firstOrNull{it.first==selected}?.second?:stringResource(label))}
 DropdownMenu(expanded=open,onDismissRequest={open=false}){choices.forEach{(key,value)->DropdownMenuItem(text={Text(value)},onClick={change(key);open=false})}}}
}
@Composable private fun CategoryEditor(value:String,change:(String)->Unit,categories:List<String>,allowAll:Boolean=false,enabled:Boolean=true){
 val custom=value.startsWith("custom:")
 val options=(if(allowAll)listOf("")else emptyList())+categories.filter{it.isNotBlank()}+listOf("custom:")
 FinanceChoice(if(custom&&value !in categories)"custom:" else value,options.distinct().map{it to if(it=="custom:")stringResource(R.string.f_custom_category)else categoryName(it)},R.string.item_category,change,enabled)
 if(custom)FinanceField(value.removePrefix("custom:"),{change("custom:"+it)},R.string.f_custom_category,enabled)
}
private data class FinanceReport(val entries:List<ExpenseEntry>,val budgets:List<ExpenseBudget>,val all:List<ExpenseEntry>,val filter:ExpenseFilter)
@Composable internal fun ExpenseOverview(db:NestDatabase,defaultCurrency:String,modifier:Modifier=Modifier,initialRecord:String="",onCompleted:()->Unit={},onOpen:(String,String)->Unit){
 val premium=LocalPremiumUi.current
 val all by remember(db){db.expenseEntriesFlow(true)}.collectAsStateWithLifecycle(emptyList())
 val entries=all.filterNot{it.hidden}
 val manual by remember(db){db.finance().expenses()}.collectAsStateWithLifecycle(emptyList())
 val labels by remember(db){db.finance().labels()}.collectAsStateWithLifecycle(emptyList())
 val budgets by remember(db){db.finance().budgets()}.collectAsStateWithLifecycle(emptyList())
 val docs by remember(db){db.inventory().documents()}.collectAsStateWithLifecycle(emptyList())
 val receipts by remember(db){db.receipts().all()}.collectAsStateWithLifecycle(emptyList())
 val assets by remember(db){db.inventory().assets()}.collectAsStateWithLifecycle(emptyList())
 val vehicles by remember(db){db.transport().vehicles()}.collectAsStateWithLifecycle(emptyList())
 val care by remember(db){db.care().plans()}.collectAsStateWithLifecycle(emptyList())
 val products by remember(db){db.stock().products()}.collectAsStateWithLifecycle(emptyList())
 val shopping by remember(db){db.shopping().items()}.collectAsStateWithLifecycle(emptyList())
 val events by remember(db){db.calendar().observe()}.collectAsStateWithLifecycle(emptyList())
 val homePayments by remember(db){db.home().payments()}.collectAsStateWithLifecycle(emptyList())
 val meters by remember(db){db.home().meters()}.collectAsStateWithLifecycle(emptyList())
 val pets by remember(db){db.home().pets()}.collectAsStateWithLifecycle(emptyList())
 val medicines by remember(db){db.medicine().observe()}.collectAsStateWithLifecycle(emptyList())
 val context=LocalContext.current
 val scope=rememberCoroutineScope()
 var month by rememberSaveable{mutableStateOf(if(initialRecord.isBlank())YearMonth.now().toString() else "")}
 var currency by rememberSaveable{mutableStateOf("")}
 var category by rememberSaveable{mutableStateOf("")}
 var search by rememberSaveable{mutableStateOf("")}
 var recordFilter by rememberSaveable{mutableStateOf(initialRecord)}
 var showHidden by rememberSaveable{mutableStateOf(false)}
 var editManual by rememberSaveable{mutableStateOf<String?>(null)}
 var editLabel by rememberSaveable{mutableStateOf<String?>(null)}
 var budgetEditor by rememberSaveable{mutableStateOf(false)}
 var oldBudget by remember{mutableStateOf<ExpenseBudget?>(null)}
 var deleteId by rememberSaveable{mutableStateOf<String?>(null)}
 var busy by remember{mutableStateOf(false)}
 var failed by remember{mutableStateOf(false)}
 val filter=ExpenseFilter(month,currency,category,search)
 val visible=filterExpenses(if(showHidden)all else entries,filter).filter{recordFilter.isBlank()||it.key==recordFilter||recordFilter in it.sourceKeys}
 val totals=visible.filterNot{it.hidden}
 val categories=(expenseCategories+all.map{it.category}+budgets.map{it.category}+manual.map{it.category}).filter{it.isNotBlank()}.distinct().sorted()
 val currencies=(listOf(defaultCurrency)+all.map{it.currency}+budgets.map{it.currency}).filter{runCatching{validateExpenseCurrency(it)}.isSuccess}.distinct().sorted()
 val months=((0L..11L).map{YearMonth.now().minusMonths(it).toString()}+all.mapNotNull{runCatching{YearMonth.parse(it.date.take(7)).toString()}.getOrNull()}+budgets.map{it.month}).distinct().sortedDescending()
 val graphCurrency=currency.ifBlank{defaultCurrency.takeIf{it in currencies}?:currencies.firstOrNull()?:"EUR"}
 val budgetRows=budgets.filter{(month.isBlank()||it.month==month)&&(currency.isBlank()||it.currency==currency)&&(category.isBlank()||it.category==category)}
 val links=mapOf("assets" to assets.map{it.id to it.title},"transport" to vehicles.map{it.id to it.title},"care" to care.map{it.id to it.title},"supplies" to products.map{it.id to it.title},"shopping" to shopping.map{it.id to it.title},"documents" to docs.map{it.id to it.title},"calendar" to events.filter{!it.id.startsWith("care-plan:")}.map{it.id to it.title})+homeRecordLinks(homePayments,pets)+("medicine" to medicines.map{it.id to it.title})+("utilities" to (homePayments.filter{it.module=="utilities"}.map{it.id to it.title}+meters.map{it.id to it.title}))
 fun work(action:suspend()->Unit){if(!busy){busy=true;failed=false;scope.launch{try{action()}catch(e:CancellationException){throw e}catch(_:Exception){failed=true}finally{busy=false}}}}
 var report by remember{mutableStateOf<FinanceReport?>(null)}
 var tableRows by remember{mutableStateOf<List<ExpenseEntry>?>(null)}
 val csv=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")){uri->val rows=tableRows;tableRows=null;if(uri!=null&&rows!=null&&premium.allowed)work{exportFinanceTable(context,uri,rows,false)}}
 val xlsx=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")){uri->val rows=tableRows;tableRows=null;if(uri!=null&&rows!=null&&premium.allowed)work{exportFinanceTable(context,uri,rows,true)}}
 var forecastConfirm by rememberSaveable{mutableStateOf(false)}
 val forecast=remember(entries,homePayments,graphCurrency){monthlyForecast(entries,homePayments,graphCurrency,LocalDate.now())}
 val proposed=forecast.categories.filter{(cat,total)->total.signum()>0&&total.bitLength()<63&&validExpenseCategory(cat)&&budgets.none{it.month==forecast.month.toString()&&it.currency==graphCurrency&&it.category==cat}}
 if(forecastConfirm&&premium.allowed)AlertDialog(onDismissRequest={forecastConfirm=false},title={Text(stringResource(R.string.premium_budget_plan))},text={Text(stringResource(R.string.premium_budget_hint))},confirmButton={TextButton(enabled=!busy&&proposed.isNotEmpty(),onClick={work{db.withTransaction{proposed.forEach{(cat,total)->db.finance().saveBudget(ExpenseBudget(forecast.month.toString(),graphCurrency,cat,total.toLong()))}};forecastConfirm=false}}){Text(stringResource(R.string.save))}},dismissButton={TextButton(onClick={forecastConfirm=false}){Text(stringResource(R.string.back))}})
 val exporter=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")){uri:Uri?->
  val snapshot=report;report=null
  if(uri!=null&&snapshot!=null&&premium.allowed)work{exportExpenses(context,uri,snapshot.entries,snapshot.budgets,snapshot.all,snapshot.filter)}
 }
 if(editManual!=null){
  val old=manual.firstOrNull{it.id==editManual}
  ManualEditor(db,old,defaultCurrency,categories,docs,links,busy,failed,{editManual=null},{e->work{db.finance().save(e);onCompleted();editManual=null;recordFilter=""}})
 }
 val selectedLabel=all.firstOrNull{it.key==editLabel||it.sourceKeys.contains(editLabel)}?.let{entry->
  val origin=entry.origins.firstOrNull{it.key==editLabel}
  if(origin==null||entry.key==editLabel)entry else entry.copy(key=origin.key,title=origin.title,module=origin.module,recordId=origin.recordId,hidden=labels.firstOrNull{it.sourceKey==origin.key}?.excluded==true)
 }
 if(selectedLabel!=null)LabelEditor(selectedLabel,labels,categories,receipts,docs,busy,failed,{editLabel=null},{l->work{db.finance().saveLabel(l);editLabel=null}},{key->work{db.finance().resetLabel(key);editLabel=null}})
 if(budgetEditor)BudgetEditor(oldBudget,month.ifBlank{YearMonth.now().toString()},currency.ifBlank{defaultCurrency},categories,busy,failed,{budgetEditor=false},{b->work{db.finance().saveBudget(b);budgetEditor=false}},{b->work{db.finance().deleteBudget(b.month,b.currency,b.category);budgetEditor=false}})
 if(deleteId!=null)AlertDialog(onDismissRequest={deleteId=null},title={Text(stringResource(R.string.delete))},text={Text(stringResource(R.string.confirm_delete))},
  confirmButton={TextButton(enabled=!busy,onClick={val id=deleteId?:return@TextButton;work{db.finance().deleteExpense(id);deleteId=null}}){Text(stringResource(R.string.delete))}},dismissButton={TextButton(onClick={deleteId=null}){Text(stringResource(R.string.back))}})
 LazyColumn(modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
  if(busy)item{LinearProgressIndicator(Modifier.fillMaxWidth())}
  if(failed)item{Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)}
  item{Text(stringResource(R.string.expenses),style=MaterialTheme.typography.headlineSmall)
   Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){Button(onClick={editManual=""},enabled=!busy){Text("+ "+stringResource(R.string.expenses))};OutlinedButton(onClick={oldBudget=null;budgetEditor=true},enabled=!busy){Text("+ "+stringResource(R.string.f_budget))}}
   FinanceField(search,{search=it},R.string.search)
   FinanceChoice(month,listOf("" to stringResource(R.string.f_all))+months.map{it to it},R.string.f_month,{month=it})
   FinanceChoice(currency,listOf("" to stringResource(R.string.f_all))+currencies.map{it to it},R.string.currency,{currency=it})
   FinanceChoice(category,listOf("" to stringResource(R.string.f_all))+categories.map{it to categoryName(it)},R.string.item_category,{category=it})
   if(recordFilter.isNotBlank())TextButton(onClick={recordFilter=""}){Text(stringResource(R.string.f_all))}
   Row{Checkbox(showHidden,{showHidden=it});Text(stringResource(R.string.f_show_excluded))}
   OutlinedButton(onClick={premium.run{report=FinanceReport(totals.toList(),budgetRows.toList(),entries.toList(),filter);exporter.launch("MyNest-expenses-"+LocalDate.now()+".pdf")}},enabled=!busy){Text(stringResource(R.string.export_document)+" PDF"+premium.suffix)}
   Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
    OutlinedButton(onClick={premium.run{tableRows=totals.toList();csv.launch("MyNest-expenses-"+LocalDate.now()+".csv")}},enabled=!busy){Text("CSV"+premium.suffix)}
    OutlinedButton(onClick={premium.run{tableRows=totals.toList();xlsx.launch("MyNest-expenses-"+LocalDate.now()+".xlsx")}},enabled=!busy){Text("Excel"+premium.suffix)}
   }
  }
  item{Card{Column(Modifier.fillMaxWidth().padding(12.dp)){
   Text(stringResource(R.string.receipt_total),style=MaterialTheme.typography.titleMedium)
   totals.groupBy{it.currency}.toSortedMap().forEach{(cur,values)->Text(moneyText(expenseTotal(values),cur),style=MaterialTheme.typography.titleLarge)}
  }}}
  item{Text(stringResource(R.string.f_budget),style=MaterialTheme.typography.titleLarge)}
  items(budgetRows,key={it.month+"|"+it.currency+"|"+it.category}){b->
   val spent=budgetSpent(b,entries);val limit=BigInteger.valueOf(b.limitMinor);val remaining=limit-spent
   Card(onClick={oldBudget=b;budgetEditor=true}){Column(Modifier.fillMaxWidth().padding(12.dp)){
    Text(b.month+" · "+categoryName(b.category)+" · "+moneyText(limit,b.currency))
    LinearProgressIndicator(progress={ratio(spent,limit)},modifier=Modifier.fillMaxWidth())
    Text(moneyText(spent,b.currency)+" / "+moneyText(limit,b.currency))
    Text(stringResource(if(remaining.signum()<0)R.string.f_over_budget else R.string.f_remaining)+": "+moneyText(remaining.abs(),b.currency),color=if(remaining.signum()<0)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
   }}
  }
  item{Text(stringResource(R.string.v_statistics)+" · "+graphCurrency,style=MaterialTheme.typography.titleLarge)
   if(premium.allowed){
   Text(stringResource(R.string.premium_next_month)+" · "+forecast.month,style=MaterialTheme.typography.titleMedium)
   Text(moneyText(forecast.total,graphCurrency),style=MaterialTheme.typography.titleLarge)
   Text(stringResource(R.string.premium_forecast_hint),style=MaterialTheme.typography.bodySmall)
   if(forecast.historyMonths==0)Text(stringResource(R.string.smart_no_history))
   forecast.categories.forEach{(cat,total)->Text(categoryName(cat)+" · "+moneyText(total,graphCurrency))}
   OutlinedButton(onClick={forecastConfirm=true},enabled=!busy&&proposed.isNotEmpty()){Text(stringResource(R.string.premium_budget_plan))}
   val chartEntries=filterExpenses(entries,filter.copy(month="",currency=graphCurrency)).filter{recordFilter.isBlank()||it.key==recordFilter||recordFilter in it.sourceKeys}
   FinanceBars(monthlySeries(chartEntries,graphCurrency,runCatching{YearMonth.parse(month)}.getOrDefault(YearMonth.now())),graphCurrency)
   Text(stringResource(R.string.item_category),style=MaterialTheme.typography.titleMedium)
   FinanceBars(categorySeries(totals,graphCurrency).map{categoryName(it.first) to it.second},graphCurrency)
   }else OutlinedButton(onClick=premium.open){Text(stringResource(R.string.v_statistics)+" · Premium")}
  }
  item{Text(stringResource(R.string.v_history),style=MaterialTheme.typography.titleLarge)}
  items(visible,key={it.key}){e->Card{Column(Modifier.fillMaxWidth().padding(12.dp)){
   Text(e.title.ifBlank{stringResource(R.string.expenses)},style=MaterialTheme.typography.titleMedium)
   Text(e.date+" · "+moneyText(BigInteger.valueOf(e.minor),e.currency)+" · "+categoryName(e.category))
   if(e.hidden)Text(stringResource(R.string.f_excluded))
   if(e.notes.isNotBlank())Text(e.notes)
   if(e.documentId!=null)TextButton(onClick={onOpen("documents",e.documentId)}){Text(stringResource(R.string.open_document))}
   e.origins.filter{it.recordId.isNotBlank()&&it.module.isNotBlank()&&it.module!="documents"&&links[it.module].orEmpty().any{link->link.first==it.recordId}}.distinctBy{it.module to it.recordId}.forEach{origin->
    TextButton(onClick={onOpen(origin.module,origin.recordId)}){Text((if(origin.module=="calendar")stringResource(R.string.calendar)else categoryName(origin.module))+" · "+origin.title)}
   }
   TextButton(onClick={editLabel=e.key},enabled=!busy){Text(stringResource(R.string.item_category)+" / "+stringResource(R.string.edit))}
   e.origins.filter{it.key!=e.key&&it.key in e.sourceKeys&&labels.any{l->l.sourceKey==it.key}}.forEach{origin->
    TextButton(onClick={editLabel=origin.key},enabled=!busy){Text(stringResource(R.string.edit)+" · "+origin.title)}
   }
   e.sourceKeys.filter{it.startsWith("manual:")}.forEach{key->
    val id=key.removePrefix("manual:");val m=manual.firstOrNull{it.id==id}
    if(m!=null){Text(m.title);Row{TextButton(onClick={editManual=id},enabled=!busy){Text(stringResource(R.string.edit))};TextButton(onClick={deleteId=id},enabled=!busy){Text(stringResource(R.string.delete))}}}
   }
  }}}
 }
}
private fun ratio(value:BigInteger,max:BigInteger):Float=if(max.signum()<=0)0f else (value.toDouble()/max.toDouble()).toFloat().coerceIn(0f,1f)
@Composable private fun FinanceBars(series:List<Pair<String,BigInteger>>,currency:String){
 val max=series.maxOfOrNull{it.second}?:BigInteger.ZERO
 Column(verticalArrangement=Arrangement.spacedBy(4.dp)){series.forEach{(label,value)->
  Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(label,modifier=Modifier.weight(1f));Text(moneyText(value,currency))}
  LinearProgressIndicator(progress={ratio(value,max)},modifier=Modifier.fillMaxWidth().height(9.dp))
 }}
}
@Composable private fun ManualEditor(db:NestDatabase,old:ManualExpense?,defaultCurrency:String,categories:List<String>,docs:List<NestDocument>,links:Map<String,List<Pair<String,String>>>,busy:Boolean,failed:Boolean,onClose:()->Unit,onSave:(ManualExpense)->Unit){
 val id=rememberSaveable{old?.id?:UUID.randomUUID().toString()}
 var title by rememberSaveable{mutableStateOf(old?.title.orEmpty())};var date by rememberSaveable{mutableStateOf(old?.date?:LocalDate.now().toString())}
 var cur by rememberSaveable{mutableStateOf(old?.currency?:defaultCurrency)};var amount by rememberSaveable{mutableStateOf(old?.let{formatMoneyMinor(it.minor,it.currency)}.orEmpty())}
 var category by rememberSaveable{mutableStateOf(old?.category?:"personal")};var notes by rememberSaveable{mutableStateOf(old?.notes.orEmpty())}
 var doc by rememberSaveable{mutableStateOf(old?.documentId.orEmpty())};var module by rememberSaveable{mutableStateOf(old?.module.orEmpty())};var record by rememberSaveable{mutableStateOf(old?.recordId.orEmpty())}
 val context=LocalContext.current.applicationContext
 val store=remember(db){DocumentStore(context,db)}
 val scope=rememberCoroutineScope()
 var importing by remember{mutableStateOf(false)}
 var importFailed by remember{mutableStateOf(false)}
 val locked=busy||importing
 val result=runCatching{val c=cur.trim().uppercase(Locale.ROOT);validateExpenseCurrency(c);require(title.isNotBlank()&&validExpenseCategory(category));val d=LocalDate.parse(date);require(d<=LocalDate.now());require(module.isBlank()==record.isBlank());ManualExpense(id,title.trim(),d.toString(),c,parseMoneyMinor(amount,c)?:error("Amount required"),category,notes,doc.ifBlank{null},module,record)}.getOrNull()
 AlertDialog(onDismissRequest={if(!locked)onClose()},title={Text(stringResource(R.string.expenses))},text={Column(Modifier.verticalScroll(rememberScrollState())){
  FinanceField(title,{title=it},R.string.item_title,!locked);FinanceField(date,{date=it},R.string.event_date,!locked);Text("YYYY-MM-DD")
  FinanceField(amount,{amount=it},R.string.price,!locked);FinanceField(cur,{cur=it},R.string.currency,!locked)
  CategoryEditor(category,{category=it},categories,enabled=!locked);FinanceField(notes,{notes=it},R.string.notes,!locked)
  FinanceChoice(doc,listOf("" to stringResource(R.string.no_link))+docs.map{it.id to it.title},R.string.link_document,{doc=it},!locked)
  GalleryPhotoButton(enabled=!locked,onPhoto={uri->
   importing=true;importFailed=false
   scope.launch{try{doc=store.import(uri)}catch(e:CancellationException){throw e}catch(_:Exception){importFailed=true}finally{importing=false}}
  })
  if(importing)LinearProgressIndicator(Modifier.fillMaxWidth())
  if(importFailed)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
  Text(stringResource(R.string.f_receipt_priority),style=MaterialTheme.typography.bodySmall)
  FinanceChoice(module,listOf("" to stringResource(R.string.no_link))+links.keys.map{it to if(it=="calendar")stringResource(R.string.calendar)else categoryName(it)},R.string.link_record,{module=it;record=""},!locked)
  if(module.isNotBlank())FinanceChoice(record,links[module].orEmpty(),R.string.link_record,{record=it},!locked)
  if(failed)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
 }},confirmButton={TextButton(enabled=result!=null&&!locked,onClick={result?.let(onSave)}){Text(stringResource(R.string.save))}},dismissButton={TextButton(enabled=!locked,onClick=onClose){Text(stringResource(R.string.back))}})
}
@Composable private fun LabelEditor(entry:ExpenseEntry,labels:List<ExpenseLabel>,categories:List<String>,receipts:List<Receipt>,docs:List<NestDocument>,busy:Boolean,failed:Boolean,onClose:()->Unit,onSave:(ExpenseLabel)->Unit,onReset:(String)->Unit){
 val old=labels.firstOrNull{it.sourceKey==entry.key}
 var category by rememberSaveable{mutableStateOf(old?.category?.ifBlank{entry.category}?:entry.category)}
 var receipt by rememberSaveable{mutableStateOf(old?.receiptId.orEmpty())}
 var excluded by rememberSaveable{mutableStateOf(old?.excluded?:entry.hidden)}
 AlertDialog(onDismissRequest={if(!busy)onClose()},title={Text(entry.title)},text={Column(Modifier.verticalScroll(rememberScrollState())){
  CategoryEditor(category,{category=it},categories,enabled=!busy)
  if(!entry.key.startsWith("receipt:"))FinanceChoice(receipt,listOf("" to stringResource(R.string.no_link))+receipts.filter{it.totalMinor!=null}.map{it.documentId to (docs.firstOrNull{d->d.id==it.documentId}?.title?:it.merchant)},R.string.f_merge_receipt,{receipt=it},!busy)
  Text(stringResource(R.string.f_receipt_priority),style=MaterialTheme.typography.bodySmall)
  Row{Checkbox(excluded,{excluded=it},enabled=!busy);Text(stringResource(R.string.f_excluded))}
  if(failed)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
  if(old!=null)TextButton(onClick={onReset(entry.key)},enabled=!busy){Text(stringResource(R.string.reset_layout))}
 }},confirmButton={TextButton(enabled=validExpenseCategory(category)&&!busy,onClick={onSave(ExpenseLabel(entry.key,category,receipt.ifBlank{null},excluded))}){Text(stringResource(R.string.save))}},dismissButton={TextButton(enabled=!busy,onClick=onClose){Text(stringResource(R.string.back))}})
}
@Composable private fun BudgetEditor(old:ExpenseBudget?,defaultMonth:String,defaultCurrency:String,categories:List<String>,busy:Boolean,failed:Boolean,onClose:()->Unit,onSave:(ExpenseBudget)->Unit,onDelete:(ExpenseBudget)->Unit){
 var month by rememberSaveable{mutableStateOf(old?.month?:defaultMonth)}
 var cur by rememberSaveable{mutableStateOf(old?.currency?:defaultCurrency)}
 var category by rememberSaveable{mutableStateOf(old?.category.orEmpty())}
 var limit by rememberSaveable{mutableStateOf(old?.let{formatMoneyMinor(it.limitMinor,it.currency)}.orEmpty())}
 val result=runCatching{val c=cur.trim().uppercase(Locale.ROOT);validateExpenseCurrency(c);require(category.isBlank()||validExpenseCategory(category));val minor=parseMoneyMinor(limit,c)?:error("Limit required");require(minor>0);ExpenseBudget(YearMonth.parse(month).toString(),c,category,minor)}.getOrNull()
 AlertDialog(onDismissRequest={if(!busy)onClose()},title={Text(stringResource(R.string.f_budget))},text={Column(Modifier.verticalScroll(rememberScrollState())){
  FinanceField(month,{month=it},R.string.f_month,!busy&&old==null);Text("YYYY-MM")
  FinanceField(cur,{cur=it},R.string.currency,!busy&&old==null);CategoryEditor(category,{category=it},categories,true,!busy&&old==null)
  FinanceField(limit,{limit=it},R.string.price,!busy)
  if(failed)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
  if(old!=null)TextButton(onClick={onDelete(old)},enabled=!busy){Text(stringResource(R.string.delete))}
 }},confirmButton={TextButton(enabled=result!=null&&!busy,onClick={result?.let(onSave)}){Text(stringResource(R.string.save))}},dismissButton={TextButton(enabled=!busy,onClick=onClose){Text(stringResource(R.string.back))}})
}
