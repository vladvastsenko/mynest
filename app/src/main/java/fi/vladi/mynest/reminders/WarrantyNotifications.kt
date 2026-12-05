package fi.vladi.mynest.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationCompat
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import fi.vladi.mynest.MainActivity
import fi.vladi.mynest.R
import fi.vladi.mynest.core.*
import fi.vladi.mynest.data.NestDatabase
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.ZonedDateTime

object WarrantyNotifications {
    private const val ACTION = "fi.vladi.mynest.CHECK_WARRANTIES"
    private const val CHANNEL = "warranty-reminders"
    private val lock = Mutex()

    fun schedule(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java)
        val intent = Intent(context, WarrantyReceiver::class.java).setAction(ACTION)
        val pending = PendingIntent.getBroadcast(context, 100, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextWarrantyCheck(ZonedDateTime.now()).toInstant().toEpochMilli(), pending)
    }
    fun allowed(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        return manager.areNotificationsEnabled() && (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)
    }
    suspend fun check(context: Context) = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!allowed(context)) return@withLock
            val manager = context.getSystemService(NotificationManager::class.java)
            val all = NestDatabase.get(context).inventory().allWarranties().first()
            val today = LocalDate.now()
            val prefs = context.getSharedPreferences("warranty-delivery", Context.MODE_PRIVATE)
            val delivered = prefs.getStringSet("delivered",emptySet()).orEmpty()
            val active = all.map { warrantyReminderKey(it.id,it.endsOn,it.reminderDays) }.toSet()
            val pending = all.filter { warrantyDue(today,it.endsOn,it.reminderDays) }.map { warrantyReminderKey(it.id,it.endsOn,it.reminderDays) }.filterNot { it in delivered }.toSet()
            // Notification text is generic; do not expose asset names or private documents on lock screen.
            if (pending.isNotEmpty()) {
                val localized = localizedContext(context)
                val channel = NotificationChannel(CHANNEL, localized.getString(R.string.warranty), NotificationManager.IMPORTANCE_DEFAULT)
                manager.createNotificationChannel(channel)
                if (manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return@withLock
                val open = PendingIntent.getActivity(context, 101, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                val notification = NotificationCompat.Builder(localized, CHANNEL)
                    .setSmallIcon(R.drawable.ic_reminder)
                    .setContentTitle(localized.getString(R.string.app_name))
                    .setContentText(localized.getString(R.string.warranty_reminder))
                    .setContentIntent(open).setAutoCancel(true)
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setCategory(Notification.CATEGORY_REMINDER).build()
                manager.notify(102, notification)
            }
            prefs.edit().putStringSet("delivered", (delivered.intersect(active) + pending).toSet()).apply()
        }
    }
    private fun localizedContext(context: Context): Context {
        val locales = if (Build.VERSION.SDK_INT >= 33) {
            context.getSystemService(android.app.LocaleManager::class.java).applicationLocales.toLanguageTags()
        } else androidx.core.app.LocaleManagerCompat.getApplicationLocales(context).toLanguageTags()
        if (locales.isBlank()) return context
        val cfg = android.content.res.Configuration(context.resources.configuration)
        cfg.setLocales(android.os.LocaleList.forLanguageTags(locales))
        return context.createConfigurationContext(cfg)
    }
}
class WarrantyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        runCatching { WarrantyNotifications.schedule(app) }
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { withTimeout(7000) { WarrantyNotifications.check(app) } }
            catch (_: Exception) { /* retry on next scheduled check or app launch */ }
            finally { pending.finish() }
        }
    }
}
