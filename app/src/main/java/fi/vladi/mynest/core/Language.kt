package fi.vladi.mynest.core

data class Language(val tag: String, val label: String)
val languages = listOf(
    Language("en", "English"),
    Language("fi", "Suomi"),
    Language("ru", "Русский"),
    Language("et", "Eesti"),
    Language("sv", "Svenska"),
    Language("nb", "Norsk"),
    Language("da", "Dansk"),
    Language("de", "Deutsch"),
    Language("fr", "Français"),
    Language("es", "Español"),
    Language("it", "Italiano"),
    Language("pl", "Polski"),
    Language("lt", "Lietuvių"),
    Language("lv", "Latviešu"),
    Language("nl", "Nederlands"),
    Language("pt", "Português"),
    Language("cs", "Čeština"),
    Language("sk", "Slovenčina"),
    Language("hu", "Magyar"),
    Language("ro", "Română"),
    Language("bg", "Български"),
    Language("hr", "Hrvatski"),
    Language("sl", "Slovenščina"),
    Language("el", "Ελληνικά"),
    Language("uk", "Українська")
)
fun suggestedLanguage(tag: String): String {
    val code = tag.substringBefore('-').lowercase()
    return if (code == "no" || code == "nn") "nb" else languages.firstOrNull { it.tag == code }?.tag ?: "en"
}
enum class Greeting { MORNING, AFTERNOON, EVENING }
fun greeting(hour: Int): Greeting {
    require(hour in 0..23)
    return when (hour) { in 5..11 -> Greeting.MORNING; in 12..17 -> Greeting.AFTERNOON; else -> Greeting.EVENING }
}
