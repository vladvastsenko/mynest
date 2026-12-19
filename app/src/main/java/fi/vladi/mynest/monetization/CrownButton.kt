package fi.vladi.mynest.monetization

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fi.vladi.mynest.R
import fi.vladi.mynest.core.AccessMode
import fi.vladi.mynest.core.LocalTrial

internal fun planStatusLabel(state:AccessState):Int=when{
    state.localTrial==LocalTrial.ACTIVE->R.string.local_trial_active
    state.localTrial==LocalTrial.ENDED&&!state.pending&&!state.error->R.string.local_trial_ended
    state.mode==AccessMode.PREMIUM->R.string.premium_active
    state.pending->R.string.payment_pending
    state.error->R.string.billing_unavailable
    state.mode==AccessMode.FREE_OFFLINE->R.string.free_needs_internet
    else->R.string.free_mode
}

@Composable internal fun CrownMark(premium:Boolean,modifier:Modifier=Modifier){
    val color=if(premium)Color(0xFFD4A72C)else MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(modifier){
        val w=size.width;val h=size.height
        val p=Path().apply{
            moveTo(w*.08f,h*.23f);lineTo(w*.30f,h*.43f);lineTo(w*.50f,h*.09f)
            lineTo(w*.70f,h*.43f);lineTo(w*.92f,h*.23f);lineTo(w*.80f,h*.80f);lineTo(w*.20f,h*.80f);close()
        }
        if(premium)drawPath(p,color)else drawPath(p,color,style=Stroke(w*.065f))
        drawLine(color,Offset(w*.22f,h*.94f),Offset(w*.78f,h*.94f),strokeWidth=w*.07f)
    }
}

@Composable internal fun CrownButton(state:AccessState,onClick:()->Unit){
    val premium=state.mode==AccessMode.PREMIUM
    val description=stringResource(planStatusLabel(state))+" · MyNest Premium"
    IconButton(onClick=onClick,modifier=Modifier.semantics{contentDescription=description}){
        CrownMark(premium,Modifier.size(28.dp))
    }
}

@Composable internal fun PremiumStatusCard(state:AccessState,onClick:()->Unit){
    val premium=state.mode==AccessMode.PREMIUM
    Card(onClick=onClick,modifier=Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=if(premium)MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)){
        Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
            CrownMark(premium,Modifier.size(36.dp))
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
                Text(if(premium)"MyNest Premium" else "MyNest · "+stringResource(R.string.free_plan),style=MaterialTheme.typography.titleMedium)
                Text(stringResource(planStatusLabel(state)),style=MaterialTheme.typography.bodySmall)
            }
        }
    }
}
