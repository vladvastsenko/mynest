package fi.vladi.mynest.feature.home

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
import fi.vladi.mynest.core.subscriptionSuggestions

@Composable internal fun SubscriptionCatalogPicker(busy:Boolean,onSelect:(String)->Unit){
    var open by rememberSaveable{mutableStateOf(false)}
    var search by rememberSaveable{mutableStateOf("")}
    OutlinedButton(onClick={search="";open=true},enabled=!busy,modifier=Modifier.fillMaxWidth()){
        Text(stringResource(R.string.subscription_catalog))
    }
    if(open){
        val names=remember(search){subscriptionSuggestions(search)}
        AlertDialog(
            onDismissRequest={open=false},
            title={Text(stringResource(R.string.subscription_catalog))},
            text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                OutlinedTextField(search,{search=it},label={Text(stringResource(R.string.search))},
                    singleLine=true,modifier=Modifier.fillMaxWidth())
                LazyColumn(Modifier.fillMaxWidth().heightIn(max=320.dp)){
                    items(names,key={it}){name->
                        TextButton(onClick={onSelect(name);open=false},enabled=!busy,modifier=Modifier.fillMaxWidth()){
                            Text(name,modifier=Modifier.fillMaxWidth())
                        }
                    }
                    item{TextButton(onClick={if(search.isNotBlank())onSelect(search.trim());open=false},modifier=Modifier.fillMaxWidth()){
                        Text(stringResource(R.string.subscription_custom))
                    }}
                }
            }},
            confirmButton={TextButton(onClick={open=false}){Text(stringResource(R.string.back))}}
        )
    }
}
