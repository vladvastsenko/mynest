package fi.vladi.mynest.core

data class PlateHints(val model: String = "", val serial: String = "")
/** Only unambiguous explicitly labelled values; all fields are reviewed before saving. */
fun plateHints(text: String, modelLabel: String, serialLabel: String): PlateHints {
    fun find(labels: List<String>): String {
        val pattern = Regex("^\\s*(?:" + labels.filter { it.isNotBlank() }.distinct().joinToString("|") { Regex.escape(it) } + ")\\s*[:=]\\s*([\\p{L}\\p{N}][\\p{L}\\p{N} ./_+\\-]{0,79})\\s*$", RegexOption.IGNORE_CASE)
        return text.lineSequence().mapNotNull { pattern.matchEntire(it)?.groupValues?.get(1)?.trim() }
            .distinct().toList().singleOrNull().orEmpty()
    }
    return PlateHints(find(listOf(modelLabel,"Model","Model No.","Type")),find(listOf(serialLabel,"Serial number","Serial No.","S/N","SN")))
}
