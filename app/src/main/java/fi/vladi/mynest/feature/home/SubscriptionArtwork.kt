package fi.vladi.mynest.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fi.vladi.mynest.feature.home.SubscriptionArtworkCategory.*
import java.util.Locale

internal enum class SubscriptionArtworkCategory { Music, Video, Shopping, Audio, Reading, Cloud, Work, AI, Learning, Fitness, Gaming, Chat, Security }

internal enum class SubscriptionArtworkPalette(val start: Long, val end: Long, val tint: Long) {
    Violet(0xFF6950A6, 0xFF3C2A72, 0xFFF7E9FF),
    Teal(0xFF23766E, 0xFF174B4B, 0xFFCFFFF1),
    Plum(0xFF934871, 0xFF5F305E, 0xFFFFE7F5),
    Blue(0xFF345D9C, 0xFF243965, 0xFFE6F4FF),
    Forest(0xFF55723F, 0xFF2C493B, 0xFFEAFFD6),
    Amber(0xFF925B32, 0xFF613C31, 0xFFFFE9C9),
}

internal data class SubscriptionIconStyle(val category: SubscriptionArtworkCategory, val palette: SubscriptionArtworkPalette, val icon: ImageVector)

private fun artwork(category: SubscriptionArtworkCategory, palette: SubscriptionArtworkPalette, icon: ImageVector) =
    SubscriptionIconStyle(category, palette, icon)

// These are distinct, in-app pictograms, not service logos. No graphics are fetched remotely.
private val catalogArtwork = mapOf(
    // Music
    "spotify" to artwork(Music, SubscriptionArtworkPalette.Violet, Icons.Outlined.GraphicEq),
    "apple music" to artwork(Music, SubscriptionArtworkPalette.Teal, Icons.Outlined.LibraryMusic),
    "youtube music" to artwork(Music, SubscriptionArtworkPalette.Plum, Icons.Outlined.QueueMusic),
    "deezer" to artwork(Music, SubscriptionArtworkPalette.Blue, Icons.Outlined.Equalizer),
    "tidal" to artwork(Music, SubscriptionArtworkPalette.Forest, Icons.Outlined.MusicNote),
    "amazon music unlimited" to artwork(Music, SubscriptionArtworkPalette.Amber, Icons.Outlined.Headset),
    "soundcloud go+" to artwork(Music, SubscriptionArtworkPalette.Violet, Icons.Outlined.CloudQueue),
    // Video
    "netflix" to artwork(Video, SubscriptionArtworkPalette.Plum, Icons.Outlined.Theaters),
    "apple tv" to artwork(Video, SubscriptionArtworkPalette.Amber, Icons.Outlined.Tv),
    "apple tv+" to artwork(Video, SubscriptionArtworkPalette.Amber, Icons.Outlined.Tv),
    "disney+" to artwork(Video, SubscriptionArtworkPalette.Plum, Icons.Outlined.AutoAwesome),
    "youtube premium" to artwork(Video, SubscriptionArtworkPalette.Violet, Icons.Outlined.OndemandVideo),
    "prime video" to artwork(Video, SubscriptionArtworkPalette.Forest, Icons.Outlined.VideoLibrary),
    "hbo max" to artwork(Video, SubscriptionArtworkPalette.Blue, Icons.Outlined.Movie),
    "crunchyroll" to artwork(Video, SubscriptionArtworkPalette.Blue, Icons.Outlined.Animation),
    "paramount+" to artwork(Video, SubscriptionArtworkPalette.Teal, Icons.Outlined.Landscape),
    "skyshowtime" to artwork(Video, SubscriptionArtworkPalette.Plum, Icons.Outlined.NightsStay),
    "viaplay" to artwork(Video, SubscriptionArtworkPalette.Amber, Icons.Outlined.Slideshow),
    "mubi" to artwork(Video, SubscriptionArtworkPalette.Teal, Icons.Outlined.LocalMovies),
    "ruutu+" to artwork(Video, SubscriptionArtworkPalette.Amber, Icons.Outlined.LiveTv),
    "mtv katsomo+" to artwork(Video, SubscriptionArtworkPalette.Forest, Icons.Outlined.VideoCameraFront),
    "elisa viihde" to artwork(Video, SubscriptionArtworkPalette.Blue, Icons.Outlined.Weekend),
    // Shopping
    "amazon prime" to artwork(Shopping, SubscriptionArtworkPalette.Amber, Icons.Outlined.LocalShipping),
    "apple one" to artwork(Shopping, SubscriptionArtworkPalette.Violet, Icons.Outlined.Inventory2),
    // Audio
    "audible" to artwork(Audio, SubscriptionArtworkPalette.Teal, Icons.Outlined.Hearing),
    "storytel" to artwork(Audio, SubscriptionArtworkPalette.Plum, Icons.Outlined.RecordVoiceOver),
    "bookbeat" to artwork(Audio, SubscriptionArtworkPalette.Blue, Icons.Outlined.Headphones),
    "nextory" to artwork(Audio, SubscriptionArtworkPalette.Forest, Icons.Outlined.MenuBook),
    // Reading
    "kindle unlimited" to artwork(Reading, SubscriptionArtworkPalette.Plum, Icons.Outlined.AutoStories),
    // Cloud
    "icloud+" to artwork(Cloud, SubscriptionArtworkPalette.Blue, Icons.Outlined.Cloud),
    "google one" to artwork(Cloud, SubscriptionArtworkPalette.Forest, Icons.Outlined.Backup),
    "dropbox" to artwork(Cloud, SubscriptionArtworkPalette.Amber, Icons.Outlined.FolderOpen),
    // Work
    "microsoft 365" to artwork(Work, SubscriptionArtworkPalette.Teal, Icons.Outlined.Workspaces),
    "adobe creative cloud" to artwork(Work, SubscriptionArtworkPalette.Plum, Icons.Outlined.Palette),
    "canva pro" to artwork(Work, SubscriptionArtworkPalette.Blue, Icons.Outlined.Brush),
    "notion" to artwork(Work, SubscriptionArtworkPalette.Forest, Icons.Outlined.Description),
    "linkedin premium" to artwork(Work, SubscriptionArtworkPalette.Amber, Icons.Outlined.Work),
    // AI
    "chatgpt plus" to artwork(AI, SubscriptionArtworkPalette.Violet, Icons.Outlined.TipsAndUpdates),
    "chatgpt pro" to artwork(AI, SubscriptionArtworkPalette.Teal, Icons.Outlined.Psychology),
    "google ai pro" to artwork(AI, SubscriptionArtworkPalette.Plum, Icons.Outlined.Extension),
    // Learning
    "duolingo super" to artwork(Learning, SubscriptionArtworkPalette.Amber, Icons.Outlined.Translate),
    "babbel" to artwork(Learning, SubscriptionArtworkPalette.Violet, Icons.Outlined.School),
    // Fitness
    "strava" to artwork(Fitness, SubscriptionArtworkPalette.Forest, Icons.Outlined.DirectionsRun),
    "fitbit premium" to artwork(Fitness, SubscriptionArtworkPalette.Amber, Icons.Outlined.MonitorHeart),
    // Gaming
    "xbox game pass" to artwork(Gaming, SubscriptionArtworkPalette.Blue, Icons.Outlined.SportsEsports),
    "playstation plus" to artwork(Gaming, SubscriptionArtworkPalette.Forest, Icons.Outlined.VideogameAsset),
    "nintendo switch online" to artwork(Gaming, SubscriptionArtworkPalette.Amber, Icons.Outlined.Gamepad),
    "ea play" to artwork(Gaming, SubscriptionArtworkPalette.Violet, Icons.Outlined.SportsSoccer),
    "geforce now" to artwork(Gaming, SubscriptionArtworkPalette.Teal, Icons.Outlined.DesktopWindows),
    "apple arcade" to artwork(Gaming, SubscriptionArtworkPalette.Plum, Icons.Outlined.Casino),
    "twitch turbo" to artwork(Gaming, SubscriptionArtworkPalette.Blue, Icons.Outlined.FlashOn),
    // Chat
    "discord nitro" to artwork(Chat, SubscriptionArtworkPalette.Plum, Icons.Outlined.Forum),
    // Security
    "nordvpn" to artwork(Security, SubscriptionArtworkPalette.Forest, Icons.Outlined.Security),
    "surfshark" to artwork(Security, SubscriptionArtworkPalette.Amber, Icons.Outlined.Waves),
    "proton vpn" to artwork(Security, SubscriptionArtworkPalette.Violet, Icons.Outlined.VerifiedUser),
    "expressvpn" to artwork(Security, SubscriptionArtworkPalette.Teal, Icons.Outlined.Speed),
    "1password" to artwork(Security, SubscriptionArtworkPalette.Plum, Icons.Outlined.Key),
    "bitwarden premium" to artwork(Security, SubscriptionArtworkPalette.Blue, Icons.Outlined.Lock),
)

internal fun subscriptionIconStyle(name: String): SubscriptionIconStyle? =
    catalogArtwork[name.trim().lowercase(Locale.ROOT)]

internal fun subscriptionArtworkCategory(name: String): SubscriptionArtworkCategory? =
    subscriptionIconStyle(name)?.category

private val fallbackColors = listOf(0xFF315C89, 0xFF7048A0, 0xFF24796C, 0xFF9A4A38, 0xFF866323, 0xFF466C45)

@Composable
internal fun SubscriptionArtwork(name: String, modifier: Modifier = Modifier) {
    val style = subscriptionIconStyle(name)
    val tile = modifier.size(42.dp)
    val shape = RoundedCornerShape(11.dp)
    if (style != null) {
        Box(
            tile.background(Brush.linearGradient(listOf(Color(style.palette.start), Color(style.palette.end))), shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(style.icon, contentDescription = null, tint = Color(style.palette.tint), modifier = Modifier.size(25.dp))
        }
    } else {
        val normalized = name.trim().lowercase(Locale.ROOT)
        val initials = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            .take(2).map { it.first().uppercaseChar() }.joinToString("").ifBlank { "+" }
        val color = Color(fallbackColors[Math.floorMod(normalized.hashCode(), fallbackColors.size)])
        Box(tile.background(color, shape), contentAlignment = Alignment.Center) {
            Text(initials, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
        }
    }
}
