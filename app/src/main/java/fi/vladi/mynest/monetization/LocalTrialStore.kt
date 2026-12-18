package fi.vladi.mynest.monetization

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import fi.vladi.mynest.core.*

/** Installation state only; not included in household backups or paid entitlement storage. */
internal class LocalTrialStore(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("mynest-local-trial-v1", Context.MODE_PRIVATE)

    private fun now() = TrialClock(System.currentTimeMillis(), SystemClock.elapsedRealtime(),
        runCatching { Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, -1) }.getOrDefault(-1))

    fun status(): LocalTrial = synchronized(lock) {
        runCatching {
            val raw = prefs.getString("trial", null) ?: return@synchronized LocalTrial.AVAILABLE
            if (raw == "ended") return@synchronized LocalTrial.ENDED
            val p = raw.split(':')
            val record = TrialRecord(TrialClock(p[0].toLong(), p[1].toLong(), p[2].toInt()), p[3].toLong())
            val clock = now()
            if (record.remaining(clock) == 0L) {
                prefs.edit().putString("trial", "ended").commit()
                return@synchronized LocalTrial.ENDED
            }
            if (clock.wall - record.wallCheckpoint >= 60_000 &&
                !prefs.edit().putString("trial", encode(record.copy(wallCheckpoint = clock.wall))).commit()) {
                return@synchronized LocalTrial.ENDED
            }
            LocalTrial.ACTIVE
        }.getOrDefault(LocalTrial.ENDED)
    }

    fun start(): Boolean = synchronized(lock) {
        if (status() != LocalTrial.AVAILABLE) return@synchronized false
        val clock = now()
        if (clock.wall <= 0 || clock.elapsed < 0) return@synchronized false
        runCatching { prefs.edit().putString("trial", encode(TrialRecord(clock))).commit() }.getOrDefault(false)
    }

    private fun encode(record: TrialRecord) = with(record) {
        "${started.wall}:${started.elapsed}:${started.boot}:$wallCheckpoint"
    }

    private companion object { val lock = Any() }
}
