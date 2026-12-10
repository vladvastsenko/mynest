package fi.vladi.mynest.monetization

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import fi.vladi.mynest.R
import fi.vladi.mynest.core.AccessMode

@Composable internal fun AccessScreen(activity:Activity,state:AccessState,access:PlayAccess,ads:AdController,blocked:Boolean,onClose:()->Unit){
    Dialog(onDismissRequest={if(!blocked)onClose()},properties=DialogProperties(dismissOnBackPress=!blocked,dismissOnClickOutside=false,usePlatformDefaultWidth=false)){
        Surface(Modifier.fillMaxWidth().safeDrawingPadding().padding(16.dp),shape=MaterialTheme.shapes.large){
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                Text("MyNest Premium",style=MaterialTheme.typography.headlineSmall)
                Text(stringResource(if(state.mode==AccessMode.PREMIUM)R.string.premium_active else if(blocked)R.string.free_needs_internet else R.string.free_mode))
                Text(stringResource(R.string.premium_benefits))
                Text(stringResource(R.string.offline_limit),style=MaterialTheme.typography.bodySmall)
                if(state.busy)LinearProgressIndicator(Modifier.fillMaxWidth())
                if(state.error)Text(stringResource(R.string.billing_unavailable),color=MaterialTheme.colorScheme.error)
                if(state.pending)Text(stringResource(R.string.payment_pending))
                if(state.mode!=AccessMode.PREMIUM)state.offers.forEach{offer->
                    Card{Column(Modifier.padding(12.dp)){
                        if(offer.trial)Text(stringResource(R.string.trial_offer))
                        offer.phases.forEach{Text(it)}
                        Button(onClick={access.buy(activity,offer.token)},enabled=!state.busy&&!state.pending&&state.mode==AccessMode.FREE_ONLINE){Text(stringResource(R.string.subscribe))}
                    }}
                }
                Text(stringResource(R.string.subscription_terms),style=MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick={access.refresh()},enabled=!state.busy){Text(stringResource(R.string.restore_purchase))}
                OutlinedButton(onClick={runCatching{activity.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://play.google.com/store/account/subscriptions?sku=mynest_premium&package=fi.vladi.mynest")))}}){Text(stringResource(R.string.manage_subscription))}
                if(ads.privacyRequired&&state.mode!=AccessMode.PREMIUM)TextButton(onClick={ads.privacy()}){Text(stringResource(R.string.ad_privacy))}
                if(blocked)TextButton(onClick={activity.finish()}){Text(stringResource(R.string.back))}
                else TextButton(onClick=onClose){Text(stringResource(R.string.back))}
            }
        }
    }
}
