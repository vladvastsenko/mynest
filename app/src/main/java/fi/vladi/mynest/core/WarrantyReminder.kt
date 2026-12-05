package fi.vladi.mynest.core

import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.LocalTime
import java.security.MessageDigest

fun warrantyDue(today: LocalDate, end: String, leadDays: Int): Boolean = runCatching {
    require(leadDays in 0..3650)
    val expires = LocalDate.parse(end)
    !today.isBefore(expires.minusDays(leadDays.toLong())) && !today.isAfter(expires)
}.getOrDefault(false)
fun nextWarrantyCheck(now: ZonedDateTime): ZonedDateTime {
    val today = now.toLocalDate().atTime(LocalTime.of(9,0)).atZone(now.zone)
    return if (today.isAfter(now)) today else now.toLocalDate().plusDays(1).atTime(LocalTime.of(9,0)).atZone(now.zone)
}
fun warrantyReminderKey(id: String, end: String, leadDays: Int): String =
    MessageDigest.getInstance("SHA-256").digest("$id|$end|$leadDays".toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
