package fi.vladi.mynest.feature.finance

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fi.vladi.mynest.R
import fi.vladi.mynest.core.*
import fi.vladi.mynest.data.*
import kotlinx.coroutines.CancellationException
import java.time.LocalDate
import java.util.Locale

internal val LocalExpenseDb=staticCompositionLocalOf<NestDatabase?>{null}
internal val LocalExpenseCurrency=staticCompositionLocalOf{"EUR"}

internal class ExpenseChoice(val included:Boolean,val ready:Boolean,val failed:Boolean,val set:(Boolean)->Unit)

@Composable internal fun rememberExpenseChoice(source:String,initial:Boolean):ExpenseChoice{
    val db=LocalExpenseDb.current
    var included by rememberSaveable(source){mutableStateOf(initial)}
    var initialized by rememberSaveable(source){mutableStateOf(false)}
    var ready by remember(source){mutableStateOf(false)}
    var failed by remember(source){mutableStateOf(false)}
    LaunchedEffect(db,source){
        try{
            if(!initialized){included=db?.finance()?.label(source)?.let{!it.excluded}?:initial;initialized=true}
            ready=true
        }catch(e:CancellationException){throw e}catch(_:Exception){failed=true}
    }
    return ExpenseChoice(included,ready,failed){included=it}
}

@Composable internal fun IncludeExpenseField(choice:ExpenseChoice,enabled:Boolean=true){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Checkbox(choice.included,{choice.set(it)},enabled=enabled&&choice.ready)
        Text(stringResource(R.string.add_to_expenses))
    }
    if(choice.failed)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
}

internal class CostDraft(
    val amount:String,val currency:String,val date:String,val include:Boolean,val ready:Boolean,val failed:Boolean,
    val setAmount:(String)->Unit,val setCurrency:(String)->Unit,val setDate:(String)->Unit,val setInclude:(Boolean)->Unit
){
    val value:RecordCost? get()=if(!ready)null else runCatching{
        if(amount.isBlank()){require(!include);RecordCost(null,currency,date,false)}
        else{
            val code=currency.trim().uppercase(Locale.ROOT)
            validateExpenseCurrency(code)
            require(LocalDate.parse(date)<=LocalDate.now())
            val minor=parseMoneyMinor(amount,code)?:error("Missing amount")
            require(minor>=0)
            RecordCost(minor,code,date,include)
        }
    }.getOrNull()
}

@Composable internal fun rememberCostDraft(kind:String,id:String):CostDraft{
    val db=LocalExpenseDb.current
    val defaultCurrency=LocalExpenseCurrency.current
    val key=recordCostId(kind,id)
    var amount by rememberSaveable(key){mutableStateOf("")}
    var currency by rememberSaveable(key){mutableStateOf(defaultCurrency)}
    var date by rememberSaveable(key){mutableStateOf(LocalDate.now().toString())}
    var included by rememberSaveable(key){mutableStateOf(false)}
    var initialized by rememberSaveable(key){mutableStateOf(false)}
    var ready by remember(key){mutableStateOf(false)}
    var failed by remember(key){mutableStateOf(false)}
    LaunchedEffect(db,key){
        try{
            if(!initialized){
                val old=db?.finance()?.expense(key)
                if(old!=null){
                    currency=old.currency;amount=formatMoneyMinor(old.minor,old.currency);date=old.date
                    included=db?.finance()?.label("manual:$key")?.excluded!=true
                }
                initialized=true
            }
            ready=true
        }catch(e:CancellationException){throw e}catch(_:Exception){failed=true}
    }
    return CostDraft(amount,currency,date,included,ready,failed,{amount=it},{currency=it},{date=it},{included=it})
}

@Composable internal fun RecordCostFields(draft:CostDraft,enabled:Boolean=true){
    val canEdit=enabled&&draft.ready
    OutlinedTextField(draft.amount,draft.setAmount,label={Text(stringResource(R.string.record_cost))},singleLine=true,
        enabled=canEdit,modifier=Modifier.fillMaxWidth(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal))
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Checkbox(draft.include,draft.setInclude,enabled=canEdit)
        Text(stringResource(R.string.add_to_expenses))
    }
    if(draft.include||draft.amount.isNotBlank()){
        OutlinedTextField(draft.currency,draft.setCurrency,label={Text(stringResource(R.string.currency))},singleLine=true,enabled=canEdit,modifier=Modifier.fillMaxWidth())
        OutlinedTextField(draft.date,draft.setDate,label={Text(stringResource(R.string.purchase_date)+" (YYYY-MM-DD)")},singleLine=true,enabled=canEdit,modifier=Modifier.fillMaxWidth())
    }
    if(draft.failed)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
    else if(draft.ready&&draft.value==null)Text(stringResource(R.string.invalid_fields),color=MaterialTheme.colorScheme.error)
}
