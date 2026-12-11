package fi.vladi.mynest.feature.stock

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fi.vladi.mynest.R
import fi.vladi.mynest.monetization.LocalPremiumUi
import fi.vladi.mynest.data.*
import java.time.LocalDate
import java.time.YearMonth
import java.math.BigInteger

@Composable internal fun SmartShoppingPanel(db:NestDatabase,tab:Int,listName:String,busy:Boolean,onAdd:(List<ShoppingSuggestion>)->Unit){
 val premium=LocalPremiumUi.current
 val products by remember(db){db.stock().products()}.collectAsStateWithLifecycle(emptyList())
 val batches by remember(db){db.stock().batches()}.collectAsStateWithLifecycle(emptyList())
 val moves by remember(db){db.stock().movements()}.collectAsStateWithLifecycle(emptyList())
 val receipts by remember(db){db.receipts().bundles()}.collectAsStateWithLifecycle(emptyList())
 val manual by remember(db){db.shopping().purchases()}.collectAsStateWithLifecycle(emptyList())
 val imports by remember(db){db.shopping().imports()}.collectAsStateWithLifecycle(emptyList())
 val items by remember(db){db.shopping().items()}.collectAsStateWithLifecycle(emptyList())
 val preferences by remember(db){db.home().preferences()}.collectAsStateWithLifecycle(emptyList())
 val today=LocalDate.now()
 if(tab==3){
  FavoritesPanel(db,preferences,products,receipts,manual,items,busy,onAdd)
 }else if(tab==2){
  val suggestions=remember(products,batches,moves,receipts,manual,imports,items,today){shoppingSuggestions(products,batches,moves,receipts,manual,imports,items,today)}
  var picked by rememberSaveable{mutableStateOf(arrayListOf<String>())}
  Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
   Text(stringResource(R.string.smart_suggestion_hint),style=MaterialTheme.typography.bodySmall)
   if(suggestions.isEmpty())Text(stringResource(R.string.smart_no_history))
   suggestions.forEach{s->
    Card(Modifier.fillMaxWidth()){Row(Modifier.padding(8.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
     Checkbox(s.key in picked,{checked->picked=ArrayList(if(checked)picked+s.key else picked-s.key)},enabled=!busy)
     Column(Modifier.weight(1f)){
      Text(s.title,style=MaterialTheme.typography.titleMedium)
      if(s.low)Text(stringResource(R.string.s_low),color=MaterialTheme.colorScheme.error)
      if(s.due)Text(stringResource(R.string.smart_due),color=MaterialTheme.colorScheme.primary)
      s.days?.let{Text(stringResource(R.string.smart_interval,it))}
      s.last?.let{Text(stringResource(R.string.smart_last)+": "+it)}
      if(s.quantity.isNotBlank())Text(s.quantity+" "+s.unit)
     }
    }}
   }
   Button(onClick={onAdd(suggestions.filter{it.key in picked})},enabled=!busy&&suggestions.any{it.key in picked},modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.smart_add_selected))}
  }
 }else{
  var month by rememberSaveable{mutableStateOf(YearMonth.now().toString())}
  var search by rememberSaveable{mutableStateOf("")}
  val end=YearMonth.parse(month)
  val current=receipts.filter{it.receipt.date.startsWith(month+"-")}
  val currencies=current.map{it.receipt.currency}.plus(receipts.map{it.receipt.currency}).distinct().filter{runCatching{validateExpenseCurrency(it)}.isSuccess}.sorted()
  Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
    TextButton(onClick={month=end.minusMonths(1).toString()}){Text("‹")}
    Text(month,style=MaterialTheme.typography.titleLarge)
    TextButton(onClick={month=end.plusMonths(1).toString()},enabled=end<YearMonth.now()){Text("›")}
   }
   Text(stringResource(R.string.smart_receipt_count,current.size))
   Text(stringResource(R.string.smart_confirmed_count,manual.count{it.date.startsWith(month+"-")}))
   Text(stringResource(R.string.smart_stats_hint),style=MaterialTheme.typography.bodySmall)
   for(code in currencies){
    val series=purchaseMonths(receipts,code,end)
    val max=series.maxOfOrNull{it.total.abs()}?:BigInteger.ZERO
    Card(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
     Text(moneyText(series.last().total,code),style=MaterialTheme.typography.headlineSmall)
     if(premium.allowed){
     series.forEach{row->
      Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(row.month);Text(moneyText(row.total,code))}
      LinearProgressIndicator(progress={if(max.signum()==0)0f else (row.total.abs().toDouble()/max.toDouble()).toFloat().coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth())
     }
     Text(stringResource(R.string.h_category_totals),style=MaterialTheme.typography.titleMedium)
     val categoryRows=purchaseCategoryTotals(receipts,code,month,preferences,products,batches,imports)
     val categoryMax=categoryRows.maxOfOrNull{it.second.abs()}?:BigInteger.ZERO
     categoryRows.forEach{(category,total)->
      Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(category.ifBlank{stringResource(R.string.h_uncategorized)},modifier=Modifier.weight(1f));Text(moneyText(total,code))}
      LinearProgressIndicator(progress={if(categoryMax.signum()==0)0f else (total.abs().toDouble()/categoryMax.toDouble()).toFloat().coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth())
     }
     Text(stringResource(R.string.h_category_hint),style=MaterialTheme.typography.bodySmall)
     current.filter{it.receipt.currency==code&&it.receipt.totalMinor!=null}.groupBy{it.receipt.merchant}.entries.sortedByDescending{e->e.value.sumOf{it.receipt.totalMinor?:0L}}.forEach{(merchant,rows)->
      if(merchant.isNotBlank())Text(merchant+" · "+moneyText(rows.fold(BigInteger.ZERO){a,b->a+BigInteger.valueOf(b.receipt.totalMinor!!)},code))
     }
     }else OutlinedButton(onClick=premium.open){Text(stringResource(R.string.v_statistics)+" · Premium")}
    }}
   }
   if(premium.allowed){
   Text(stringResource(R.string.smart_price_history),style=MaterialTheme.typography.titleLarge)
   OutlinedTextField(search,{search=it},label={Text(stringResource(R.string.search))},singleLine=true,modifier=Modifier.fillMaxWidth())
   val prices=remember(receipts){purchasePrices(receipts)}
   if(search.isNotBlank()){
    val exact=prices.filter{purchaseKey(it.title)==purchaseKey(search)}
    exact.map{it.currency}.distinct().filter{runCatching{validateExpenseCurrency(it)}.isSuccess}.forEach{code->
     Text(stringResource(R.string.premium_compare_prices)+" · "+code,style=MaterialTheme.typography.titleMedium)
     latestPricesByStore(exact,search,code).forEach{p->Text(p.merchant+" · "+p.date+" · "+moneyText(BigInteger.valueOf(p.minor),code))}
    }
   }
   currencies.forEach{code->
    val estimate=basketEstimate(items.filter{listName.isBlank()||it.listName==listName},prices,code)
    if(estimate.items>0)Text(stringResource(R.string.premium_basket)+": "+moneyText(estimate.total,code)+" ("+estimate.matched+"/"+estimate.items+")")
   }
   Text(stringResource(R.string.premium_price_hint),style=MaterialTheme.typography.bodySmall)
   if(search.isNotBlank())prices.filter{it.title.contains(search,true)&&runCatching{validateExpenseCurrency(it.currency)}.isSuccess}.take(100).forEach{p->
    ListItem(headlineContent={Text(p.title)},supportingContent={Text(p.merchant+" · "+p.date)},trailingContent={Text(moneyText(BigInteger.valueOf(p.minor),p.currency))})
   }
   }
   Text(stringResource(R.string.smart_manual_history),style=MaterialTheme.typography.titleLarge)
   manual.filter{it.date.startsWith(month+"-")}.take(100).forEach{p->ListItem(headlineContent={Text(p.title)},supportingContent={Text(p.date+" · "+p.quantity+" "+p.unit)})}
  }
 }
}
