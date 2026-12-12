package fi.vladi.mynest.feature.inventory
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import fi.vladi.mynest.R
import fi.vladi.mynest.core.*
import fi.vladi.mynest.data.*
import fi.vladi.mynest.feature.finance.*
import java.util.Locale

@Composable internal fun ReceiptEditor(docId:String,existing:ReceiptBundle?,hints:ReceiptHints,saving:Boolean,failed:Boolean,onClose:()->Unit,onSave:(Receipt,List<ReceiptLine>,Boolean)->Unit) {
    val expenseChoice=rememberExpenseChoice("receipt:"+docId,existing!=null)
    var merchant by rememberSaveable{mutableStateOf(existing?.receipt?.merchant?:hints.merchant)}
    var date by rememberSaveable{mutableStateOf(existing?.receipt?.date?:hints.date)}
    var currency by rememberSaveable{mutableStateOf(existing?.receipt?.currency?:hints.currency)}
    var total by rememberSaveable{mutableStateOf(existing?.receipt?.let{formatMoneyMinor(it.totalMinor,it.currency)}?:hints.total)}
    val rows=remember{mutableStateListOf<ReceiptItemHint>().apply{
        addAll(existing?.let{bundle->bundle.lines.sortedBy{it.position}.map{ReceiptItemHint(it.name,it.quantity,formatMoneyMinor(it.unitMinor,bundle.receipt.currency),formatMoneyMinor(it.amountMinor,bundle.receipt.currency))}}?:hints.items)
    }}
    val cur=currency.trim().uppercase(Locale.ROOT)
    val candidate=runCatching{
        val hasMoney=total.isNotBlank()||rows.any{it.unitPrice.isNotBlank()||it.amount.isNotBlank()}
        if(hasMoney||cur.isNotBlank())require(java.util.Currency.getInstance(cur).defaultFractionDigits in 0..4)
        val receipt=Receipt(docId,merchant.trim(),parseIsoDate(date)?.toString().orEmpty(),cur,receiptMinor(total,cur))
        val lines=rows.mapIndexed{i,row->
            require(row.name.isNotBlank())
            ReceiptLine(docId,i,row.name.trim(),validateReceiptQuantity(row.quantity),receiptMinor(row.unitPrice,cur),receiptMinor(row.amount,cur))
        }
        receipt to lines
    }.getOrNull()
    val mismatch=candidate?.let{(receipt,lines)->
        receipt.totalMinor!=null&&lines.isNotEmpty()&&lines.all{it.amountMinor!=null}&&runCatching{lines.fold(0L){s,l->Math.addExact(s,l.amountMinor!!)}!=receipt.totalMinor}.getOrDefault(true)
    }?:false
    Dialog(onDismissRequest={if(!saving)onClose()},properties=DialogProperties(usePlatformDefaultWidth=false)){
        Surface(Modifier.fillMaxSize().safeDrawingPadding()){
            LazyColumn(contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                item { Text(stringResource(R.string.receipt_category),style=MaterialTheme.typography.headlineSmall);Text(stringResource(R.string.receipt_review)) }
                item { ReceiptField(merchant,{merchant=it},R.string.shop);ReceiptField(date,{date=it},R.string.purchase_date);Text("YYYY-MM-DD");ReceiptField(currency,{currency=it},R.string.currency);ReceiptField(total,{total=it},R.string.receipt_total);IncludeExpenseField(expenseChoice,!saving) }
                itemsIndexed(rows){i,row->
                    Card{Column(Modifier.padding(12.dp)){
                        ReceiptField(row.name,{rows[i]=row.copy(name=it)},R.string.item_title)
                        ReceiptField(row.quantity,{rows[i]=row.copy(quantity=it)},R.string.receipt_quantity)
                        ReceiptField(row.unitPrice,{rows[i]=row.copy(unitPrice=it)},R.string.receipt_unit_price)
                        ReceiptField(row.amount,{rows[i]=row.copy(amount=it)},R.string.price)
                        TextButton(onClick={rows.removeAt(i)}){Text(stringResource(R.string.delete))}
                    }}
                }
                item { OutlinedButton(onClick={rows.add(ReceiptItemHint())},enabled=rows.size<100){Text("+") } }
                if(mismatch)item{Text(stringResource(R.string.receipt_mismatch),color=MaterialTheme.colorScheme.error)}
                if(candidate==null)item{Text(stringResource(R.string.invalid_fields),color=MaterialTheme.colorScheme.error)}
                if(failed)item{Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)}
                if(saving)item{LinearProgressIndicator(Modifier.fillMaxWidth())}
                item { Button(enabled=candidate!=null&&expenseChoice.ready&&!saving,onClick={candidate?.let{onSave(it.first,it.second,expenseChoice.included)}},modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.save))} }
                item { TextButton(onClick=onClose,enabled=!saving){Text(stringResource(R.string.back))} }
            }
        }
    }
}
@Composable private fun ReceiptField(value:String,change:(String)->Unit,label:Int){
    OutlinedTextField(value,change,label={Text(stringResource(label))},singleLine=true,modifier=Modifier.fillMaxWidth())
}
