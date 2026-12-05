package fi.vladi.mynest.core

import java.time.LocalDate
import java.math.BigDecimal
import java.util.Currency
import java.util.Locale

fun parseIsoDate(value: String): LocalDate? = if (value.isBlank()) null else LocalDate.parse(value.trim())
fun warrantyEnd(purchased: LocalDate?, months: Int?): LocalDate? {
    require(months == null || months in 0..1200)
    return if (purchased != null && months != null) purchased.plusMonths(months.toLong()) else null
}
fun parseMoneyMinor(value: String, currency: String): Long? {
    if (value.isBlank()) return null
    val scale = Currency.getInstance(currency.uppercase(Locale.ROOT)).defaultFractionDigits
    require(scale in 0..4)
    val decimal = BigDecimal(value.trim().replace(',', '.'))
    require(decimal.signum() >= 0)
    return decimal.movePointRight(scale).longValueExact()
}
fun formatMoneyMinor(value: Long?, currency: String): String = value?.let {
    BigDecimal.valueOf(it, Currency.getInstance(currency).defaultFractionDigits).toPlainString()
}.orEmpty()
