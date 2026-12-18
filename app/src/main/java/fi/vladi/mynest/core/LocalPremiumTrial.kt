package fi.vladi.mynest.core

internal const val LOCAL_TRIAL_MS = 7L * 24 * 60 * 60 * 1000
internal data class TrialClock(val wall: Long, val elapsed: Long, val boot: Int)

internal data class TrialRecord(val started: TrialClock, val wallCheckpoint: Long = started.wall) {
    fun remaining(now: TrialClock): Long {
        if (started.wall <= 0 || started.elapsed < 0 || now.wall < wallCheckpoint) return 0
        val wallUsed = now.wall - started.wall
        val used = if (started.boot >= 0 && started.boot == now.boot) {
            if (now.elapsed < started.elapsed) return 0
            maxOf(wallUsed, now.elapsed - started.elapsed)
        } else wallUsed
        return (LOCAL_TRIAL_MS - used).coerceIn(0L, LOCAL_TRIAL_MS)
    }
}
internal enum class LocalTrial { AVAILABLE, ACTIVE, ENDED, HIDDEN }
internal fun accessWithTrial(online: Boolean, paid: Boolean, debug: Boolean, test: TestPlan, trial: LocalTrial): AccessMode =
    effectiveAccess(online, paid || trial == LocalTrial.ACTIVE, debug, test)
