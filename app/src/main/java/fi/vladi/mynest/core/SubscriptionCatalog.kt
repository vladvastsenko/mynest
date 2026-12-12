package fi.vladi.mynest.core

/** Optional name templates, not a price list or a ranking. No subscription is created by browsing. */
internal val subscriptionCatalog=listOf(
    "Spotify", "Netflix", "Apple TV", "Disney+", "YouTube Premium",
    "Prime Video", "HBO Max", "Apple Music", "Amazon Prime", "Apple One",
    "YouTube Music", "Deezer", "TIDAL", "Amazon Music Unlimited", "SoundCloud Go+",
    "Audible", "Storytel", "BookBeat", "Nextory", "Kindle Unlimited",
    "Crunchyroll", "Paramount+", "SkyShowtime", "Viaplay", "MUBI",
    "iCloud+", "Google One", "Microsoft 365", "Dropbox", "Adobe Creative Cloud",
    "ChatGPT Plus", "ChatGPT Pro", "Google AI Pro", "Canva Pro", "Notion",
    "Duolingo Super", "Babbel", "LinkedIn Premium", "Strava", "Fitbit Premium",
    "Xbox Game Pass", "PlayStation Plus", "Nintendo Switch Online", "EA Play",
    "GeForce NOW", "Apple Arcade", "Discord Nitro", "Twitch Turbo",
    "NordVPN", "Surfshark", "Proton VPN", "ExpressVPN", "1Password", "Bitwarden Premium",
    "Ruutu+", "MTV Katsomo+", "Elisa Viihde"
)
internal fun subscriptionSuggestions(query:String):List<String>{
    val words=query.trim().split(Regex("\\s+")).filter{it.isNotBlank()}
    return subscriptionCatalog.filter{name->
        val searchName=if(name=="Apple TV")"$name Apple TV+" else name
        words.all{searchName.contains(it,true)}
    }
}
