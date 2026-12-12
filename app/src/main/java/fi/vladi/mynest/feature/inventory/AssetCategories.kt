package fi.vladi.mynest.feature.inventory

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import fi.vladi.mynest.R

@Composable internal fun CategorySelector(value:String?,categories:List<String>,allowAll:Boolean,enabled:Boolean,onSelect:(String?)->Unit){
    var open by remember{mutableStateOf(false)}
    val label=when(value){null->stringResource(R.string.f_all);""->stringResource(R.string.ac_uncategorized);else->value}
    Box(Modifier.fillMaxWidth()){
        OutlinedButton(onClick={open=true},enabled=enabled,modifier=Modifier.fillMaxWidth()){
            Text(stringResource(R.string.item_category)+": "+label)
        }
        DropdownMenu(expanded=open,onDismissRequest={open=false}){
            if(allowAll)DropdownMenuItem(text={Text(stringResource(R.string.f_all))},onClick={onSelect(null);open=false})
            DropdownMenuItem(text={Text(stringResource(R.string.ac_uncategorized))},onClick={onSelect("");open=false})
            categories.forEach{category->DropdownMenuItem(text={Text(category)},onClick={onSelect(category);open=false})}
        }
    }
}

@Composable internal fun CategoryManager(categories:List<String>,busy:Boolean,error:Boolean,onClose:()->Unit,
    onSave:(String?,String,()->Unit)->Unit,onDelete:(String,()->Unit)->Unit){
    var editing by rememberSaveable{mutableStateOf<String?>(null)}
    var name by rememberSaveable{mutableStateOf("")}
    var deleting by rememberSaveable{mutableStateOf<String?>(null)}
    if(deleting!=null){
        val target=deleting!!
        AlertDialog(onDismissRequest={if(!busy)deleting=null},title={Text(stringResource(R.string.delete)+": "+target)},
            text={Column{Text(stringResource(R.string.ac_delete_hint));if(error)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)}},
            confirmButton={TextButton(enabled=!busy,onClick={onDelete(target){deleting=null}}){Text(stringResource(R.string.delete))}},
            dismissButton={TextButton(enabled=!busy,onClick={deleting=null}){Text(stringResource(R.string.back))}})
    }else if(editing!=null){
        val old=editing!!.takeIf{it.isNotEmpty()}
        val valid=name.trim().isNotEmpty()&&name.trim().length<=100&&categories.none{it!=old&&it.equals(name.trim(),true)}
        AlertDialog(onDismissRequest={if(!busy)editing=null},title={Text(stringResource(R.string.item_category))},
            text={Column{
                OutlinedTextField(name,{name=it.take(100)},label={Text(stringResource(R.string.item_title))},enabled=!busy,singleLine=true,isError=name.isNotBlank()&&!valid)
                if(error)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
            }},
            confirmButton={TextButton(enabled=valid&&!busy,onClick={onSave(old,name){editing=null}}){Text(stringResource(R.string.save))}},
            dismissButton={TextButton(enabled=!busy,onClick={editing=null}){Text(stringResource(R.string.back))}})
    }else AlertDialog(onDismissRequest={if(!busy)onClose()},title={Text(stringResource(R.string.ac_manage))},
        text={LazyColumn(Modifier.heightIn(max=400.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
            item{Button(onClick={editing="";name=""},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("+ "+stringResource(R.string.item_category))}}
            items(categories,key={it}){category->
                Column(Modifier.fillMaxWidth()){
                    Text(category,style=MaterialTheme.typography.titleMedium)
                    Row{
                        TextButton(onClick={editing=category;name=category},enabled=!busy){Text(stringResource(R.string.edit))}
                        TextButton(onClick={deleting=category},enabled=!busy){Text(stringResource(R.string.delete))}
                    }
                    HorizontalDivider()
                }
            }
        }},confirmButton={TextButton(enabled=!busy,onClick=onClose){Text(stringResource(R.string.back))}})
}
