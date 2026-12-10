package fi.vladi.mynest.core

import java.time.LocalDate
import java.util.Locale
import java.math.BigDecimal

data class ReceiptItemHint(val name:String="",val quantity:String="",val unitPrice:String="",val amount:String="")
data class ReceiptHints(val merchant:String="",val date:String="",val currency:String="",val total:String="",val items:List<ReceiptItemHint> = emptyList())

// Candidates only: missing values are never inferred from other amounts.
fun receiptHints(text:String,totalLabels:List<String>,merchantLabels:List<String>):ReceiptHints {
    val lines=text.lineSequence().map{it.trim()}.filter{it.isNotBlank()}.take(500).toList()
    val money= """-?[0-9]+[.,][0-9]{2}"""
    val amount=Regex("""("""+money+""")\s*(?:\p{Sc}|[A-Z]{3})?\s*$""",RegexOption.IGNORE_CASE)
    fun labels(values:List<String>)=values.filter{it.isNotBlank()}.distinct().joinToString("|"){Regex.escape(it)}
    val totalPattern=Regex("^(?:"+labels(totalLabels)+""")\s*[:=]?\s*("""+money+""")\s*(?:\p{Sc}|[A-Z]{3})?\s*$""",RegexOption.IGNORE_CASE)
    val merchantPattern=Regex("^(?:"+labels(merchantLabels)+""")\s*[:=]\s*(.+)$""",RegexOption.IGNORE_CASE)
    val iso=Regex("""(?<!\d)(\d{4})[-./](\d{1,2})[-./](\d{1,2})(?!\d)""")
    val local=Regex("""(?<!\d)(\d{1,2})([./-])(\d{1,2})\2(\d{4})(?!\d)""")
    val dates=lines.flatMap{line->
        iso.findAll(line).mapNotNull{m->runCatching{LocalDate.of(m.groupValues[1].toInt(),m.groupValues[2].toInt(),m.groupValues[3].toInt())}.getOrNull()}.toList()+
        local.findAll(line).mapNotNull{m->runCatching{
            val a=m.groupValues[1].toInt();val b=m.groupValues[3].toInt()
            require(a>12 || b>12 || a==b)
            LocalDate.of(m.groupValues[4].toInt(),if(a>12)b else a,if(a>12)a else b)
        }.getOrNull()}.toList()
    }.distinct()
    val codes=Regex("""(?<![\p{L}])(?:EUR|GBP|USD|SEK|NOK|DKK|PLN|CZK|HUF|RON|BGN|UAH|RUB|CHF|ISK|CAD|AUD)(?![\p{L}])""",RegexOption.IGNORE_CASE)
    val currencies=(codes.findAll(text).map{it.value.uppercase(Locale.ROOT)}.toList()+listOfNotNull("EUR".takeIf{'€' in text},"GBP".takeIf{'£' in text})).distinct()
    val totals=lines.mapNotNull{totalPattern.matchEntire(it)?.groupValues?.get(1)}.map{it.replace(',','.')}.distinct()
    val merchants=lines.mapNotNull{merchantPattern.matchEntire(it)?.groupValues?.get(1)?.trim()}.distinct()
    val totalIndex=lines.indexOfFirst{totalPattern.matches(it)}.let{if(it<0)lines.size else it}
    val items=lines.take(totalIndex).mapNotNull{line->
        if(merchantPattern.matches(line)||iso.containsMatchIn(line)||local.containsMatchIn(line))return@mapNotNull null
        val match=amount.find(line)?:return@mapNotNull null
        val name=line.substring(0,match.range.first).trim().trimEnd(':')
        if(name.none{it.isLetter()}||name.length>180)return@mapNotNull null
        val detail=Regex("""^(.+?)\s+(\d+(?:[.,]\d+)?)\s*[x×*]\s*("""+money+""")\s*$""",RegexOption.IGNORE_CASE).matchEntire(name)
        ReceiptItemHint(detail?.groupValues?.get(1)?:name,detail?.groupValues?.get(2)?.replace(',','.').orEmpty(),detail?.groupValues?.get(3)?.replace(',','.').orEmpty(),match.groupValues[1].replace(',','.'))
    }.take(100)
    return ReceiptHints(merchants.singleOrNull().orEmpty(),dates.singleOrNull()?.toString().orEmpty(),currencies.singleOrNull().orEmpty(),totals.singleOrNull().orEmpty(),items)
}
fun validateReceiptQuantity(value:String):String {
    if(value.isBlank())return ""
    val q=BigDecimal(value.trim().replace(',','.'))
    require(q.signum()>0 && q.scale()<=6 && q.precision()<=15)
    return q.stripTrailingZeros().toPlainString()
}
fun receiptMinor(value:String,currency:String):Long? {
    if(value.isBlank())return null
    val scale=java.util.Currency.getInstance(currency).defaultFractionDigits
    require(scale in 0..4)
    return BigDecimal(value.trim().replace(',','.')).movePointRight(scale).longValueExact()
}
