package fi.vladi.mynest.monetization

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.compose.ui.platform.LocalConfiguration
import java.time.Period
import java.util.Locale
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import fi.vladi.mynest.R
import fi.vladi.mynest.BuildConfig
import fi.vladi.mynest.core.TestPlan
import fi.vladi.mynest.core.AccessMode
import fi.vladi.mynest.core.LocalTrial
import fi.vladi.mynest.feature.security.DeleteDataDialog

private fun periodLabel(raw:String,locale:Locale,cycles:Int):String=runCatching{
    val period=Period.parse(raw).multipliedBy(cycles.coerceAtLeast(1))
    val measures=mutableListOf<Measure>()
    if(period.years!=0)measures.add(Measure(period.years,MeasureUnit.YEAR))
    if(period.months!=0)measures.add(Measure(period.months,MeasureUnit.MONTH))
    if(period.days!=0)measures.add(Measure(period.days,MeasureUnit.DAY))
    MeasureFormat.getInstance(locale,MeasureFormat.FormatWidth.WIDE).formatMeasures(*measures.toTypedArray())
}.getOrDefault(raw)
@Composable internal fun AccessScreen(activity:Activity,state:AccessState,access:PlayAccess,ads:AdController,blocked:Boolean,authenticate:((Boolean)->Unit)->Unit,openReview:(()->Unit)?=null,onClose:()->Unit){
    val locale=LocalConfiguration.current.locales[0]
    var showPrivacy by remember{mutableStateOf(false)}
    var reset by remember{mutableStateOf(false)}
    Dialog(onDismissRequest={if(!blocked)onClose()},properties=DialogProperties(dismissOnBackPress=!blocked,dismissOnClickOutside=false,usePlatformDefaultWidth=false)){
        Surface(Modifier.fillMaxWidth().safeDrawingPadding().padding(16.dp),shape=MaterialTheme.shapes.large){
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(6.dp)){
                    CrownMark(state.mode==AccessMode.PREMIUM,Modifier.size(60.dp))
                    Text("MyNest Premium",style=MaterialTheme.typography.headlineSmall)
                    Text(stringResource(planStatusLabel(state)),style=MaterialTheme.typography.titleMedium)
                }
                if(BuildConfig.DEBUG){
                    var authenticating by remember{mutableStateOf(false)}
                    var denied by remember{mutableStateOf(false)}
                    Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.secondaryContainer)){
                        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                            Text(stringResource(R.string.qa_title),style=MaterialTheme.typography.titleMedium)
                            TestPlan.entries.forEach{plan->
                                val label=when(plan){TestPlan.REAL->"Google Play";TestPlan.FREE->"Free";TestPlan.PREMIUM->"Premium"}
                                FilterChip(selected=state.testPlan==plan,onClick={
                                    authenticating=true;denied=false
                                    authenticate{ok->authenticating=false;denied=!ok;if(ok){access.selectTest(plan);onClose()}}
                                },label={Text(label)},enabled=!authenticating,modifier=Modifier.fillMaxWidth())
                            }
                            if(denied)Text(stringResource(R.string.sec_auth_failed),color=MaterialTheme.colorScheme.error)
                            Text(stringResource(R.string.qa_hint),style=MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                if(blocked)Text(stringResource(R.string.free_needs_internet),modifier=Modifier.testTag("free_offline_gate"),color=MaterialTheme.colorScheme.error)
                if (openReview != null) OutlinedButton(
                    onClick = openReview,
                    modifier = Modifier.fillMaxWidth().testTag("review_open"),
                ) { Text(stringResource(R.string.review_title)) }
                if(state.localTrial!=LocalTrial.HIDDEN) {
                    var trialError by remember { mutableStateOf(false) }
                    if(state.localTrial!=LocalTrial.ENDED) Text(stringResource(R.string.local_trial_terms),style=MaterialTheme.typography.bodyMedium)
                    if(state.localTrial==LocalTrial.AVAILABLE) Button(
                        onClick={trialError=!access.startLocalTrial();if(!trialError)onClose()},
                        enabled=!state.pending,
                        modifier=Modifier.fillMaxWidth().testTag("start_local_trial")
                    ){Text(stringResource(R.string.local_trial_start))}
                    if(trialError)Text(stringResource(R.string.local_trial_error),color=MaterialTheme.colorScheme.error)
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Card(Modifier.weight(1f),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceVariant)){
                        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                            CrownMark(false,Modifier.size(28.dp))
                            Text(stringResource(R.string.free_plan),style=MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.free_mode),style=MaterialTheme.typography.bodyMedium)
                            Text(stringResource(R.string.free_needs_internet),style=MaterialTheme.typography.bodySmall)
                        }
                    }
                    Card(Modifier.weight(1f),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.primaryContainer)){
                        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                            CrownMark(true,Modifier.size(28.dp))
                            Text("Premium",style=MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.premium_benefits),style=MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Text(stringResource(R.string.premium_extra),style=MaterialTheme.typography.bodyMedium)
                listOf(R.string.premium_stock_forecast,R.string.premium_basket,R.string.premium_next_month,R.string.premium_budget_plan,R.string.auto_backup_title,R.string.premium_homes).forEach{Text("• "+stringResource(it),style=MaterialTheme.typography.bodySmall)}
                Text(stringResource(R.string.offline_limit),style=MaterialTheme.typography.bodySmall)
                if(state.testPlan==TestPlan.REAL){
                if(state.busy)LinearProgressIndicator(Modifier.fillMaxWidth())
                if(state.error)Text(stringResource(R.string.billing_unavailable),color=MaterialTheme.colorScheme.error)
                if(state.pending)Text(stringResource(R.string.payment_pending))
                if(state.mode!=AccessMode.PREMIUM)state.offers.sortedByDescending{it.trial}.forEach{offer->
                    Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.secondaryContainer)){Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                        if(offer.trial)Text(stringResource(R.string.trial_offer))
                        offer.phases.forEach{phase->Text(phase.price+" / "+periodLabel(phase.period,locale,phase.cycles))}
                        Button(onClick={access.buy(activity,offer.token)},enabled=!state.busy&&!state.pending&&state.mode==AccessMode.FREE_ONLINE,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.subscribe))}
                    }}
                }
                Text(stringResource(R.string.subscription_terms),style=MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick={access.refresh()},enabled=!state.busy,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.restore_purchase))}
                OutlinedButton(onClick={runCatching{activity.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://play.google.com/store/account/subscriptions?sku=mynest_premium&package=fi.vladi.mynest")))}}){Text(stringResource(R.string.manage_subscription))}
                }
                TextButton(onClick={showPrivacy=!showPrivacy}){Text(stringResource(R.string.privacy_title))}
                if(showPrivacy){Text(stringResource(R.string.privacy_household));Text(stringResource(R.string.privacy_ads));Text(stringResource(R.string.privacy_permissions));Text(stringResource(R.string.privacy_delete))}
                if(ads.privacyRequired&&state.mode==AccessMode.FREE_ONLINE)TextButton(onClick={ads.privacy()}){Text(stringResource(R.string.ad_privacy))}
                if(blocked)TextButton(onClick={reset=true}){Text(stringResource(R.string.sec_delete_all),color=MaterialTheme.colorScheme.error)}
                if(blocked)TextButton(onClick={activity.finish()}){Text(stringResource(R.string.back))}
                else TextButton(onClick=onClose){Text(stringResource(R.string.back))}
            }
        }
    }
    if(reset)DeleteDataDialog(activity){reset=false}
}
