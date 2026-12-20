package fi.vladi.mynest

import android.content.Context
import android.os.SystemClock
import android.provider.Settings

// Timestamps represent SDK-confirmed displays, not requests or failed attempts.
internal class BalancedInterstitial(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("balanced_interstitial_v1", Context.MODE_PRIVATE)
    private val boot = runCatching { Settings.Global.getInt(app.contentResolver, "boot_count", -1) }.getOrDefault(-1)
    private val eligibility = InterstitialWindow()

    @Synchronized fun completed() = eligibility.completed()

    @Synchronized fun clearActions() = eligibility.reset()

    @Synchronized fun transition(): Boolean {
        val now = clock()
        val latest = prefs.getLong("latest", -1)
        if (latest >= 0 && prefs.getInt("boot", -1) != boot) {
            // Do not assume time spent powered off; wait one window after reboot.
            return eligibility.transition(now, if (now < InterstitialWindow.THIRTY_MINUTES) now else -1, -1)
        }
        return eligibility.transition(now, latest, prefs.getLong("previous", -1))
    }

    @Synchronized fun displayed() {
        val previous = if (prefs.getInt("boot", -1) == boot) prefs.getLong("latest", -1) else -1
        prefs.edit().putInt("boot", boot).putLong("latest", clock())
            .putLong("previous", previous).commit()
        clearActions()
    }

    private fun clock() = if (boot >= 0) SystemClock.elapsedRealtime() else System.currentTimeMillis()
}
