package fi.vladi.mynest.feature.stock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import kotlinx.coroutines.*
import java.time.LocalDate

@Composable internal fun ReceiptStockDialog(db:NestDatabase,receipt:ReceiptBundle,onClose:()->Unit){
 val products by remember(db){db.stock().products()}.collectAsStateWithLifecycle(emptyList())
 val choices=remember(receipt.receipt.documentId){mutableStateMapOf<Int,ReceiptStockChoice>()}
 var busy by remember{mutableStateOf(false)}
 var failed by remember{mutableStateOf(false)}
 val scope=rememberCoroutineScope()
 val validDate=runCatching{LocalDate.parse(receipt.receipt.date)}.isSuccess
 val valid=validDate&&choices.isNotEmpty()&&choices.values.all{c->(products.any{it.id==c.productId}||c.newProduct?.let{it.title.isNotBlank()&&it.unit.isNotBlank()}==true)&&runCatching{require(stockAmount(c.quantity).signum()>0);parseIsoDate(c.expiry)}.isSuccess}
 AlertDialog(onDismissRequest={if(!busy)onClose()},title={Text(stringResource(R.string.s_from_receipt))},text={
  LazyColumn(Modifier.heightIn(max=420.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
   item{Text(stringResource(R.string.s_receipt_review));if(!validDate)Text(stringResource(R.string.invalid_fields),color=MaterialTheme.colorScheme.error)}
   items(receipt.lines.sortedBy{it.position},key={it.position}){line->
    var menu by remember{mutableStateOf(false)}
    val c=choices[line.position]
    Column{
     Text(line.name,style=MaterialTheme.typography.titleMedium)
     Box{
      OutlinedButton(onClick={menu=true},enabled=!busy){Text(c?.newProduct?.title?:products.firstOrNull{it.id==c?.productId}?.title?:stringResource(R.string.no_link))}
      DropdownMenu(expanded=menu,onDismissRequest={menu=false}){
       DropdownMenuItem(text={Text(stringResource(R.string.no_link))},onClick={choices.remove(line.position);menu=false})
       DropdownMenuItem(text={Text("+ "+stringResource(R.string.add_asset))},onClick={val p=StockProduct(title=line.name);choices[line.position]=ReceiptStockChoice(line.position,p.id,line.quantity,"",p);menu=false})
       products.forEach{p->DropdownMenuItem(text={Text(p.title+" · "+p.unit)},onClick={choices[line.position]=ReceiptStockChoice(line.position,p.id,line.quantity,"");menu=false})}
      }
     }
     if(c!=null){
      val draft=c.newProduct
      if(draft!=null){
       OutlinedTextField(draft.title,{choices[line.position]=c.copy(newProduct=draft.copy(title=it))},label={Text(stringResource(R.string.item_title))},enabled=!busy)
       OutlinedTextField(draft.unit,{choices[line.position]=c.copy(newProduct=draft.copy(unit=it))},label={Text(stringResource(R.string.units))},enabled=!busy)
       OutlinedTextField(draft.location,{choices[line.position]=c.copy(newProduct=draft.copy(location=it))},label={Text(stringResource(R.string.storage_place))},enabled=!busy)
      }else Text(products.firstOrNull{it.id==c.productId}?.unit.orEmpty())
      OutlinedTextField(c.quantity,{choices[line.position]=c.copy(quantity=it)},label={Text(stringResource(R.string.receipt_quantity))},enabled=!busy,singleLine=true)
      OutlinedTextField(c.expiry,{choices[line.position]=c.copy(expiry=it)},label={Text(stringResource(R.string.expiry_date)+" YYYY-MM-DD")},enabled=!busy,singleLine=true)
     }
    }
   }
   if(failed)item{Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)}
   if(busy)item{LinearProgressIndicator(Modifier.fillMaxWidth())}
  }
 },confirmButton={TextButton(enabled=valid&&!busy,onClick={
  busy=true;failed=false;val snapshot=choices.values.toList()
  scope.launch{try{db.importReceiptStock(receipt,snapshot);onClose()}catch(e:CancellationException){throw e}catch(_:Exception){failed=true}finally{busy=false}}
 }){Text(stringResource(R.string.save))}},dismissButton={TextButton(onClick=onClose,enabled=!busy){Text(stringResource(R.string.back))}})
}
