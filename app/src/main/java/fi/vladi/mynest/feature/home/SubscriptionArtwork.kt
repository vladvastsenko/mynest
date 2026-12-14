package fi.vladi.mynest.feature.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fi.vladi.mynest.BuildConfig
import fi.vladi.mynest.R
import java.util.Locale

private val brandMarks=mapOf(
 "spotify" to "spotify","netflix" to "netflix","apple tv" to "appletv","apple tv+" to "appletv",
 "youtube premium" to "youtube","youtube music" to "youtube","apple music" to "applemusic",
 "hbo max" to "hbo","icloud+" to "icloud","google one" to "google","dropbox" to "dropbox",
 "notion" to "notion","discord nitro" to "discord","deezer" to "deezer","tidal" to "tidal",
 "soundcloud go+" to "soundcloud","audible" to "audible","crunchyroll" to "crunchyroll",
 "paramount+" to "paramountplus","mubi" to "mubi","duolingo super" to "duolingo",
 "strava" to "strava","fitbit premium" to "fitbit","playstation plus" to "playstation",
 "apple arcade" to "applearcade","twitch turbo" to "twitch","nordvpn" to "nordvpn","surfshark" to "surfshark"
)
private val palette=listOf(0xFF315C89,0xFF7048A0,0xFF24796C,0xFF9A4A38,0xFF866323,0xFF466C45)
@Composable internal fun SubscriptionArtwork(name:String,modifier:Modifier=Modifier){
 val context=LocalContext.current
 val normalized=name.trim().lowercase(Locale.ROOT)
 val logo=remember(normalized,context){
  if(BuildConfig.DEBUG)brandMarks[normalized]?.let{context.resources.getIdentifier("sub_brand_"+it,"drawable",context.packageName)}?:0 else 0
 }
 val initials=name.trim().split(Regex("\\s+")).filter{it.isNotBlank()}.take(2).map{it.first().uppercaseChar()}.joinToString("").ifBlank{"+"}
 val color=Color(palette[Math.floorMod(normalized.hashCode(),palette.size)])
 Box(modifier.size(42.dp).background(if(logo!=0)Color(0xFF17212B)else color,RoundedCornerShape(11.dp)),contentAlignment=Alignment.Center){
  if(logo!=0)Image(painterResource(logo),contentDescription=null,modifier=Modifier.size(29.dp))
  else Text(initials,color=Color.White,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleMedium)
 }
}
