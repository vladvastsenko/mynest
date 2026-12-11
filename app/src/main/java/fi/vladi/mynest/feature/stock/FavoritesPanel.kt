package fi.vladi.mynest.feature.stock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import fi.vladi.mynest.R
import fi.vladi.mynest.core.stockAmount
import fi.vladi.mynest.data.*
import kotlinx.coroutines.*

@Composable internal fun FavoritesPanel(db:NestDatabase,preferences:List<ShoppingPreference>,products:List<StockProduct>,receipts:List<ReceiptBundle>,manual:List<ConfirmedPurchase>,items:List<ShoppingItem>,parentBusy:Boolean,onAdd:(List<ShoppingSuggestion>)->Unit){
 var search by rememberSaveable{mutableStateOf("")}
 var favoritesOnly by rememberSaveable{mutableStateOf(true)}
 var selected by rememberSaveable{mutableStateOf(arrayListOf<String>())}
 var editing by rememberSaveable{mutableStateOf<String?>(null)}
 var deleting by rememberSaveable{mutableStateOf<String?>(null)}
 var busy by remember{mutableStateOf(false)}
 var failed by remember{mutableStateOf(false)}
 val locked=busy||parentBusy
 val scope=rememberCoroutineScope()
 fun work(block:suspend()->Unit){if(!locked){busy=true;failed=false;scope.launch{try{block()}catch(e:CancellationException){throw e}catch(_:Exception){failed=true}finally{busy=false}}}}
 val grouped=products.groupBy{purchaseKey(it.title)}
 val known=remember(preferences,products,receipts,manual,items){
  val p=preferences.associateBy{it.id}
  val names=(preferences.map{it.title}+products.map{it.title}+receipts.flatMap{it.lines.filter{l->l.amountMinor==null||l.amountMinor>=0}.map{l->l.name}}+manual.map{it.title}+items.map{it.title}).filter{it.isNotBlank()}.distinctBy(::purchaseKey)
  names.map{title->val key=purchaseKey(title);val product=grouped[key]?.singleOrNull();p[key]?:ShoppingPreference(key,title,product?.category.orEmpty(),false,"",product?.unit.orEmpty())}.sortedBy{it.title.lowercase()}
 }
 if(editing!=null){
  val old=known.firstOrNull{it.id==editing}
  var title by rememberSaveable(editing){mutableStateOf(old?.title.orEmpty())}
  var category by rememberSaveable(editing){mutableStateOf(old?.category.orEmpty())}
  var quantity by rememberSaveable(editing){mutableStateOf(old?.quantity.orEmpty())}
  var unit by rememberSaveable(editing){mutableStateOf(old?.unit.orEmpty())}
  var favorite by rememberSaveable(editing){mutableStateOf(old?.favorite?:true)}
  val valid=title.isNotBlank()&&(quantity.isBlank()||runCatching{stockAmount(quantity).signum()>0}.getOrDefault(false))
  AlertDialog(onDismissRequest={if(!locked)editing=null},title={Text(stringResource(R.string.h_favorites))},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
   OutlinedTextField(title,{title=it},label={Text(stringResource(R.string.item_title))},enabled=old==null&&!locked)
   OutlinedTextField(category,{category=it},label={Text(stringResource(R.string.item_category))},enabled=!locked)
   OutlinedTextField(quantity,{quantity=it},label={Text(stringResource(R.string.receipt_quantity))},enabled=!locked)
   OutlinedTextField(unit,{unit=it},label={Text(stringResource(R.string.units))},enabled=!locked)
   Row{Checkbox(favorite,{favorite=it},enabled=!locked);Text(stringResource(R.string.h_favorite))}
   if(failed)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
  }},confirmButton={TextButton(enabled=valid&&!locked,onClick={work{db.home().savePreference(ShoppingPreference(purchaseKey(title),title.trim(),category.trim(),favorite,quantity.trim(),unit.trim()));editing=null}}){Text(stringResource(R.string.save))}},dismissButton={TextButton(onClick={editing=null},enabled=!locked){Text(stringResource(R.string.back))}})
 }
 if(deleting!=null)AlertDialog(onDismissRequest={if(!locked)deleting=null},title={Text(stringResource(R.string.delete))},text={Text(stringResource(R.string.confirm_delete))},confirmButton={TextButton(enabled=!locked,onClick={work{deleting?.let{db.home().deletePreference(it)};deleting=null}}){Text(stringResource(R.string.delete))}},dismissButton={TextButton(onClick={deleting=null},enabled=!locked){Text(stringResource(R.string.back))}})
 val suggestions=favoriteSuggestions(preferences,products,items)
 val allowed=suggestions.map{it.key}.toSet()
 Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
  if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
  if(failed)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
  Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
   FilterChip(favoritesOnly,{favoritesOnly=true},{Text(stringResource(R.string.h_favorites))})
   FilterChip(!favoritesOnly,{favoritesOnly=false},{Text(stringResource(R.string.f_all))})
  }
  OutlinedTextField(search,{search=it},label={Text(stringResource(R.string.search))},singleLine=true,modifier=Modifier.fillMaxWidth())
  Button(onClick={editing=""},enabled=!locked){Text("+ "+stringResource(R.string.h_favorite))}
  Text(stringResource(R.string.h_category_hint),style=MaterialTheme.typography.bodySmall)
  known.filter{(!favoritesOnly||it.favorite)&&it.title.contains(search,true)}.forEach{p->
   val key="f:"+p.id
   Card(Modifier.fillMaxWidth()){Column(Modifier.padding(8.dp)){
    Row(Modifier.fillMaxWidth()){
     if(p.favorite)Checkbox(key in selected,{checked->selected=ArrayList(if(checked)selected+key else selected-key)},enabled=!locked&&key in allowed)
     Column(Modifier.weight(1f)){Text((if(p.favorite)"★ " else "")+p.title,style=MaterialTheme.typography.titleMedium);Text(p.category.ifBlank{stringResource(R.string.h_uncategorized)});if(p.quantity.isNotBlank())Text(p.quantity+" "+p.unit)}
    }
    Row{
     TextButton(onClick={work{db.home().savePreference(p.copy(favorite=!p.favorite))}},enabled=!locked){Text((if(p.favorite)"★ " else "☆ ")+stringResource(R.string.h_favorite))}
     TextButton(onClick={editing=p.id},enabled=!locked){Text(stringResource(R.string.edit))}
     if(preferences.any{it.id==p.id})TextButton(onClick={deleting=p.id},enabled=!locked){Text(stringResource(R.string.delete))}
    }
   }}
  }
  Button(onClick={onAdd(suggestions.filter{it.key in selected})},enabled=!locked&&suggestions.any{it.key in selected},modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.smart_add_selected))}
 }
}
