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
import fi.vladi.mynest.MainActivity
import fi.vladi.mynest.R
import fi.vladi.mynest.core.*
import fi.vladi.mynest.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.*

/** One local scheduler for all calendar sources, retaining the old receiver and alarm identity. */
object WarrantyNotifications {
    private const val ACTION = "fi.vladi.mynest.CHECK_WARRANTIES"
    private const val CHANNEL = "calendar-reminders"
    private const val STOCK_CHANNEL = "stock-reminders"
    private val lock = Mutex()
    private fun scheduleAt(context: Context, instant:Instant) {
        val manager = context.getSystemService(AlarmManager::class.java)
        val intent = Intent(context, WarrantyReceiver::class.java).setAction(ACTION)
        val pending = PendingIntent.getBroadcast(context, 100, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, instant.toEpochMilli(), pending)
    }
    fun schedule(context: Context) { scheduleAt(context,Instant.now().plusSeconds(60)) }
    fun allowed(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        return manager.areNotificationsEnabled() && (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)
    }
    suspend fun check(context: Context) = withContext(Dispatchers.IO) {
        lock.withLock {
            val now=Instant.now()
            val zone=ZoneId.systemDefault()
            val profiles=HomeProfiles.read(context).homes
            val entries=mutableListOf<CalendarEntry>()
            val mileage=mutableListOf<CalendarAlert>()
            val low=mutableSetOf<String>()
            val failedHomes=mutableSetOf<String>()
            for(profile in profiles){
                try{
                    val db=NestDatabase.get(context,profile.id)
                    val localEntries=db.calendarEntriesFlow().first()
                    entries+=localEntries.map{e->e.copy(id=homeNotificationKey(profile.id,e.id),legacyKey=if(profile.id==PRIMARY_HOME)e.legacyKey else null)}
                    mileage+=pendingMileageAlerts(localEntries,now,zone).map{a->a.copy(key=homeNotificationKey(profile.id,a.key),legacyKey=if(profile.id==PRIMARY_HOME)a.legacyKey else null)}
                    low+=lowStockIds(db.stock().products().first(),db.stock().batches().first()).map{homeNotificationKey(profile.id,it)}
                }catch(e:CancellationException){throw e}catch(_:Exception){failedHomes+=profile.id}
            }
            val alerts=(entries.flatMap{alertsBetween(it,now.minusSeconds(86400),now.plusSeconds(86400),zone)}+mileage).distinctBy{it.key}
            val next=alerts.filter{it.at>now}.minOfOrNull{it.at}?:now.plusSeconds(86400)
            scheduleAt(context,if(failedHomes.isEmpty())next else minOf(next,now.plusSeconds(900)))
            if (!allowed(context)) return@withLock
            val manager = context.getSystemService(NotificationManager::class.java)
            val localized=localizedContext(context)
            manager.createNotificationChannel(NotificationChannel(CHANNEL, localized.getString(R.string.calendar),NotificationManager.IMPORTANCE_DEFAULT))
            manager.createNotificationChannel(NotificationChannel(STOCK_CHANNEL,localized.getString(R.string.s_low),NotificationManager.IMPORTANCE_DEFAULT))
            val stockPrefs=context.getSharedPreferences("stock-delivery",Context.MODE_PRIVATE)
            val previous=stockPrefs.getStringSet("delivered",emptySet()).orEmpty()
            val newlyLow=low-previous
            val stockEnabled=manager.getNotificationChannel(STOCK_CHANNEL)?.importance!=NotificationManager.IMPORTANCE_NONE
            val newGroups=newlyLow.groupBy(::homeFromNotificationKey)
            profiles.forEachIndexed{index,profile->
                val notificationId=homeNotificationNumber(index,true)
                if(stockEnabled&&profile.id in newGroups){
                    val open=PendingIntent.getActivity(context,notificationId-1,Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra("open_stock",true).putExtra("open_home",profile.id),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                    manager.notify(notificationId,NotificationCompat.Builder(localized,STOCK_CHANNEL).setSmallIcon(R.drawable.ic_reminder).setContentTitle(localized.getString(R.string.app_name)).setContentText(localized.getString(R.string.s_low_alert)).setContentIntent(open).setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setCategory(Notification.CATEGORY_REMINDER).build())
                }
                if(profile.id !in failedHomes&&low.none{homeFromNotificationKey(it)==profile.id})manager.cancel(notificationId)
            }
            val retained=previous.filter{homeFromNotificationKey(it) in failedHomes}
            stockPrefs.edit().putStringSet("delivered",(if(stockEnabled)low else previous.intersect(low))+retained).apply()
            if(manager.getNotificationChannel(CHANNEL)?.importance==NotificationManager.IMPORTANCE_NONE)return@withLock
            val prefs=context.getSharedPreferences("calendar-delivery",Context.MODE_PRIVATE)
            val activeMileage=mileage.map{it.key}.toSet()
            val delivered=prefs.all.filter{(key,value)->value is Long && (value>=now.minusSeconds(7*86400L).epochSecond || key in activeMileage)}.keys
            val legacy=context.getSharedPreferences("warranty-delivery",Context.MODE_PRIVATE).getStringSet("delivered",emptySet()).orEmpty()
            val due=alerts.filter{it.at<=now && it.key !in delivered && (it.legacyKey==null||it.legacyKey !in legacy)}
            val edit=prefs.edit()
            prefs.all.keys.filterNot{it in delivered}.forEach{edit.remove(it)}
            val dueGroups=due.groupBy{homeFromNotificationKey(it.key)}
            profiles.forEachIndexed{index,profile->
                val group=dueGroups[profile.id].orEmpty()
                if(group.isNotEmpty()){
                    val id=homeNotificationNumber(index,false)
                    val open=PendingIntent.getActivity(context,id-1,Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra("open_calendar",true).putExtra("open_home",profile.id),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                    val notification=NotificationCompat.Builder(localized,CHANNEL)
                        .setSmallIcon(R.drawable.ic_reminder).setContentTitle(localized.getString(R.string.app_name))
                        .setContentText(localized.getString(R.string.calendar_reminder)).setContentIntent(open).setAutoCancel(true)
                        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setCategory(Notification.CATEGORY_REMINDER).build()
                    manager.notify(id,notification)
                    group.forEach{edit.putLong(it.key,now.epochSecond)}
                }
            }
            edit.apply()
        }
    }
    private fun localizedContext(context: Context): Context {
        val locales = if (Build.VERSION.SDK_INT >= 33) context.getSystemService(android.app.LocaleManager::class.java).applicationLocales.toLanguageTags()
        else androidx.core.app.LocaleManagerCompat.getApplicationLocales(context).toLanguageTags()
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
