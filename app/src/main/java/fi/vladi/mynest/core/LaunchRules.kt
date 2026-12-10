package fi.vladi.mynest.core

const val WELCOME_MS=2_000L
internal fun welcomeRemaining(deadline:Long,now:Long)=
    (deadline-now).coerceIn(0L,WELCOME_MS)

// Representative language flags, not a country/region selection.
private val languageFlags=mapOf(
 "en" to "GB","fi" to "FI","ru" to "RU","et" to "EE","sv" to "SE",
 "nb" to "NO","da" to "DK","de" to "DE","fr" to "FR","es" to "ES",
 "it" to "IT","pl" to "PL","lt" to "LT","lv" to "LV","nl" to "NL",
 "pt" to "PT","cs" to "CZ","sk" to "SK","hu" to "HU","ro" to "RO",
 "bg" to "BG","hr" to "HR","sl" to "SI","el" to "GR","uk" to "UA"
)
internal fun languageFlag(tag:String):String=languageFlags.getValue(tag)
    .map{String(Character.toChars(0x1F1E6+it.code-'A'.code))}.joinToString("")
