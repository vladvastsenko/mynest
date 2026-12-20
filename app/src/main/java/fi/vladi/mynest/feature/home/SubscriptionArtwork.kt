package fi.vladi.mynest.feature.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Work
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
internal enum class SubscriptionArtworkCategory { Music, Video, Shopping, Audio, Reading, Cloud, Work, AI, Learning, Fitness, Gaming, Chat, Security }

// Release uses generic pictograms, not third-party marks. All of these icons are packaged in the app.
private val catalogArtwork = buildMap {
    fun group(category: SubscriptionArtworkCategory, vararg names: String) {
        for (name in names) put(name.lowercase(Locale.ROOT), category)
    }
    group(SubscriptionArtworkCategory.Music, "Spotify", "Apple Music", "YouTube Music", "Deezer", "TIDAL", "Amazon Music Unlimited", "SoundCloud Go+")
    group(SubscriptionArtworkCategory.Video, "Netflix", "Apple TV", "Apple TV+", "Disney+", "YouTube Premium", "Prime Video", "HBO Max", "Crunchyroll", "Paramount+", "SkyShowtime", "Viaplay", "MUBI", "Ruutu+", "MTV Katsomo+", "Elisa Viihde")
    group(SubscriptionArtworkCategory.Shopping, "Amazon Prime", "Apple One")
    group(SubscriptionArtworkCategory.Audio, "Audible", "Storytel", "BookBeat", "Nextory")
    group(SubscriptionArtworkCategory.Reading, "Kindle Unlimited")
    group(SubscriptionArtworkCategory.Cloud, "iCloud+", "Google One", "Dropbox")
    group(SubscriptionArtworkCategory.Work, "Microsoft 365", "Adobe Creative Cloud", "Canva Pro", "Notion", "LinkedIn Premium")
    group(SubscriptionArtworkCategory.AI, "ChatGPT Plus", "ChatGPT Pro", "Google AI Pro")
    group(SubscriptionArtworkCategory.Learning, "Duolingo Super", "Babbel")
    group(SubscriptionArtworkCategory.Fitness, "Strava", "Fitbit Premium")
    group(SubscriptionArtworkCategory.Gaming, "Xbox Game Pass", "PlayStation Plus", "Nintendo Switch Online", "EA Play", "GeForce NOW", "Apple Arcade", "Twitch Turbo")
    group(SubscriptionArtworkCategory.Chat, "Discord Nitro")
    group(SubscriptionArtworkCategory.Security, "NordVPN", "Surfshark", "Proton VPN", "ExpressVPN", "1Password", "Bitwarden Premium")
}

internal fun subscriptionArtworkCategory(name: String): SubscriptionArtworkCategory? =
    catalogArtwork[name.trim().lowercase(Locale.ROOT)]

private val SubscriptionArtworkCategory.pictogram: ImageVector
    get() = when (this) {
        SubscriptionArtworkCategory.Music -> Icons.Outlined.MusicNote
        SubscriptionArtworkCategory.Video -> Icons.Outlined.Movie
        SubscriptionArtworkCategory.Shopping -> Icons.Outlined.ShoppingCart
        SubscriptionArtworkCategory.Audio -> Icons.Outlined.Headphones
        SubscriptionArtworkCategory.Reading -> Icons.Outlined.MenuBook
        SubscriptionArtworkCategory.Cloud -> Icons.Outlined.Cloud
        SubscriptionArtworkCategory.Work -> Icons.Outlined.Work
        SubscriptionArtworkCategory.AI -> Icons.Outlined.AutoAwesome
        SubscriptionArtworkCategory.Learning -> Icons.Outlined.School
        SubscriptionArtworkCategory.Fitness -> Icons.Outlined.FitnessCenter
        SubscriptionArtworkCategory.Gaming -> Icons.Outlined.SportsEsports
        SubscriptionArtworkCategory.Chat -> Icons.Outlined.Chat
        SubscriptionArtworkCategory.Security -> Icons.Outlined.Security
    }

private val palette=listOf(0xFF315C89,0xFF7048A0,0xFF24796C,0xFF9A4A38,0xFF866323,0xFF466C45)
@Composable internal fun SubscriptionArtwork(name:String,modifier:Modifier=Modifier){
 val context=LocalContext.current
 val normalized=name.trim().lowercase(Locale.ROOT)
 val logo=remember(normalized,context){
  if(BuildConfig.DEBUG)brandMarks[normalized]?.let{context.resources.getIdentifier("sub_brand_"+it,"drawable",context.packageName)}?:0 else 0
 }
 val category=subscriptionArtworkCategory(name)
 val initials=name.trim().split(Regex("\\s+")).filter{it.isNotBlank()}.take(2).map{it.first().uppercaseChar()}.joinToString("").ifBlank{"+"}
 val color=Color(palette[Math.floorMod(normalized.hashCode(),palette.size)])
 Box(modifier.size(42.dp).background(if(logo!=0)Color(0xFF17212B)else color,RoundedCornerShape(11.dp)),contentAlignment=Alignment.Center){
  if(logo!=0)Image(painterResource(logo),contentDescription=null,modifier=Modifier.size(29.dp))
  else if(category!=null)Icon(category.pictogram,contentDescription=null,tint=Color.White,modifier=Modifier.size(24.dp))
  else Text(initials,color=Color.White,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleMedium)
 }
}
