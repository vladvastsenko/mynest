package fi.vladi.mynest.feature.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import fi.vladi.mynest.R
import fi.vladi.mynest.core.subscriptionSuggestions

@Composable internal fun SubscriptionCatalogDialog(busy:Boolean,onClose:()->Unit,onSelect:(String)->Unit){
    var search by rememberSaveable{mutableStateOf("")}
    val names=remember(search){subscriptionSuggestions(search)}
    AlertDialog(
        onDismissRequest=onClose,
        title={Text(stringResource(R.string.subscription_catalog))},
        text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedTextField(search,{search=it},label={Text(stringResource(R.string.search))},
                singleLine=true,modifier=Modifier.fillMaxWidth())
            LazyColumn(Modifier.fillMaxWidth().heightIn(max=400.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                items(names,key={it}){name->
                    TextButton(onClick={onSelect(name)},enabled=!busy,modifier=Modifier.fillMaxWidth()){
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                            SubscriptionArtwork(name)
                            Text(name,modifier=Modifier.weight(1f))
                        }
                    }
                }
            }
            OutlinedButton(onClick={onSelect(search.trim())},enabled=!busy,modifier=Modifier.fillMaxWidth()){
                Text(stringResource(R.string.subscription_custom))
            }
        }},
        confirmButton={TextButton(onClick=onClose){Text(stringResource(R.string.back))}}
    )
}
@Composable internal fun SubscriptionCatalogPicker(busy:Boolean,onSelect:(String)->Unit){
    var open by rememberSaveable{mutableStateOf(false)}
    OutlinedButton(onClick={open=true},enabled=!busy,modifier=Modifier.fillMaxWidth()){
        Text(stringResource(R.string.subscription_catalog))
    }
    if(open)SubscriptionCatalogDialog(busy,{open=false}){name->onSelect(name);open=false}
}
