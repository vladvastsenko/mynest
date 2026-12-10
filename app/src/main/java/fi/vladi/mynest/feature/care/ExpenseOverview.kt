package fi.vladi.mynest.feature.care
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fi.vladi.mynest.R
import fi.vladi.mynest.data.*
import java.math.BigInteger
import java.math.BigDecimal
import java.util.Currency

@Composable internal fun ExpenseOverview(db:NestDatabase,modifier:Modifier=Modifier,onOpen:(String,String)->Unit){
 val receipts by remember(db){db.receipts().all()}.collectAsStateWithLifecycle(emptyList())
 val vehicles by remember(db){db.transport().logs()}.collectAsStateWithLifecycle(emptyList())
 val care by remember(db){db.care().logs()}.collectAsStateWithLifecycle(emptyList())
 val entries=remember(receipts,vehicles,care){expenseEntries(receipts,vehicles,care)}
 var search by remember{mutableStateOf("")}
 val visible=entries.filter{it.title.contains(search,true)||it.date.contains(search)||it.currency.contains(search,true)}
 fun display(minor:BigInteger,code:String):String=runCatching{BigDecimal(minor,Currency.getInstance(code).defaultFractionDigits).toPlainString()+" "+code}.getOrDefault(minor.toString()+" "+code)
 LazyColumn(modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
  item{Text(stringResource(R.string.expenses),style=MaterialTheme.typography.headlineSmall)
   OutlinedTextField(search,{search=it},label={Text(stringResource(R.string.search))},singleLine=true,modifier=Modifier.fillMaxWidth())}
  item{Card{Column(Modifier.fillMaxWidth().padding(12.dp)){
   Text(stringResource(R.string.receipt_total),style=MaterialTheme.typography.titleMedium)
   visible.groupBy{it.currency}.toSortedMap().forEach{(cur,values)->
    Text(display(values.fold(BigInteger.ZERO){a,e->a+BigInteger.valueOf(e.minor)},cur),style=MaterialTheme.typography.titleLarge)
   }
  }}}
  items(visible,key={it.key}){e->Card{Column(Modifier.fillMaxWidth().padding(12.dp)){
   Text(e.title.ifBlank{stringResource(R.string.expenses)},style=MaterialTheme.typography.titleMedium)
   Text(e.date+" · "+display(BigInteger.valueOf(e.minor),e.currency))
   if(e.documentId!=null)TextButton(onClick={onOpen("documents",e.documentId)}){Text(stringResource(R.string.open_document))}
   else if(e.recordId.isNotBlank())TextButton(onClick={onOpen(e.module,e.recordId)}){Text(stringResource(R.string.open_record))}
  }}}
 }
}
