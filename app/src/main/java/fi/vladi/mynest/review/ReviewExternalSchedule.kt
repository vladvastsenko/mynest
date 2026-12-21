package fi.vladi.mynest.review

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.annotation.Keep
import androidx.work.*
import fi.vladi.mynest.data.NestDatabase
import fi.vladi.mynest.data.Settings
import fi.vladi.mynest.security.BackupSchedule
import fi.vladi.mynest.security.BackupSettings
import fi.vladi.mynest.security.BackupStore
import fi.vladi.mynest.security.ScheduledBackupSecret
import fi.vladi.mynest.security.backupPasswordValid
import fi.vladi.mynest.security.writeScheduledBackupDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Demo scope, never a Premium entitlement or a source of real household records. */
internal class ReviewExternalSchedule(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("mynest-review-external-schedule-v1", Context.MODE_PRIVATE)
    private val lease = AndroidReviewExternalLease(app)
    private val secret = ScheduledBackupSecret("mynest.review-external.wrap.v1")
    private val manager get() = WorkManager.getInstance(app)

    internal data class Status(val days: Int = 0, val ready: Boolean = false, val failed: Boolean = false)

    fun status() = Status(prefs.getInt("days", 0), prefs.getBoolean("ready", false), prefs.getBoolean("failed", false))

    suspend fun configure(token: String, result: Intent, days: Int, password: CharArray) = withContext(Dispatchers.IO) {
        lock.withLock {
            check(ReviewCode.configured && prefs.all.isEmpty())
            require(days in setOf(1, 7) && backupPasswordValid(password))
            // A cleanup request is durable before grant acquisition. A crash before configuration completes
            // leaves either no grant or a recoverable, expiring journal entry.
            enqueueCleanup(token)
            try {
                lease.acquireFromPicker(token, result)
                val configuration = BackupSchedule(AndroidReviewExternalLease.canonicalUri(token).toString(), days, UUID.randomUUID().toString())
                val wrapped = secret.wrap(configuration, password)
                check(prefs.edit().putString("token", token).putString("generation", configuration.generation)
                    .putInt("days", days).putString("password", wrapped).commit())
                enqueuePeriodic(token, days)
            } catch (e: Exception) {
                withContext(NonCancellable) {
                    runCatching { cleanupLocked(token) }.exceptionOrNull()?.let(e::addSuppressed)
                }
                throw e
            }
        }
    }

    /** Called only after entering the authenticated reviewer workspace, not while rendering normal screens. */
    suspend fun recover() = withContext(Dispatchers.IO) {
        lock.withLock {
            val token = prefs.getString("token", null)
            if (token == null) {
                lease.current()?.let { cleanupLocked(it.token) }
                return@withLock
            }
            val granted = lease.active()
            if (granted?.token != token || !ReviewCode.configured) {
                cleanupLocked(token)
                return@withLock
            }
            checkNotNull(configuration(token))
            enqueuePeriodic(token, status().days)
        }
    }

    suspend fun runNow() = withContext(Dispatchers.IO) {
        lock.withLock {
            val token = checkNotNull(prefs.getString("token", null))
            check(configuration(token) != null && lease.active()?.token == token && ReviewCode.configured)
            manager.enqueueUniqueWork(NOW, ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<ReviewExternalScheduleWorker>()
                    .setInputData(workDataOf(TOKEN to token)).build())
        }
    }

    suspend fun stop() = withContext(Dispatchers.IO) {
        lock.withLock { prefs.getString("token", null)?.let { cleanupLocked(it) } }
    }

    internal suspend fun work(token: String, cleanup: Boolean): Boolean = lock.withLock {
        if (cleanup) { cleanupLocked(token); return@withLock true }
        val config = configuration(token) ?: return@withLock true
        if (!ReviewCode.configured || lease.active()?.token != token) {
            cleanupLocked(token)
            return@withLock true
        }
        try {
            removeOwnedOutput(token)
            val db = newReviewDatabase(app)
            var chars:CharArray? = null
            try {
                val password = secret.unwrap(config, checkNotNull(prefs.getString("password", null)))
                chars = password
                seedReviewDatabase(app, db)
                val tree = AndroidReviewExternalLease.canonicalUri(token)
                val parent = DocumentsContract.buildDocumentUriUsingTree(tree, ReviewExternalFolder.documentId(token))
                writeScheduledBackupDocument(app, parent, filename(config), db, password, BackupSettings(Settings(onboarded = true), "en"),
                    onCreated = { uri ->
                        check(uri == expectedOutput(token, config))
                        check(prefs.edit().putString("output", uri.toString()).putBoolean("ready", false).commit())
                    }
                ) { configuration(token) == config && ReviewCode.configured && lease.active()?.token == token }
                check(prefs.edit().putBoolean("ready", true).putBoolean("failed", false).commit())
            } finally { chars?.fill('\u0000'); db.close() }
            true
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { prefs.edit().putBoolean("failed", true).apply(); false }
    }

    suspend fun restoreInto(reviewDb: NestDatabase) = withContext(Dispatchers.IO) {
        lock.withLock {
            val token = checkNotNull(prefs.getString("token", null))
            val config = checkNotNull(configuration(token))
            val output = expectedOutput(token, config)
            check(status().ready && lease.active()?.token == token && prefs.getString("output", null) == output.toString())
            val chars = secret.unwrap(config, checkNotNull(prefs.getString("password", null)))
            try {
                BackupStore(app, reviewDb).restore(output, chars)
                reviewDb.restoreJournal().clear()
            } finally { chars.fill('\u0000') }
        }
    }

    private fun configuration(token: String): BackupSchedule? {
        if (prefs.getString("token", null) != token) return null
        val days = prefs.getInt("days", 0)
        val generation = prefs.getString("generation", null) ?: return null
        if (days !in setOf(1, 7) || runCatching { UUID.fromString(generation).toString() != generation }.getOrDefault(true)) return null
        return BackupSchedule(AndroidReviewExternalLease.canonicalUri(token).toString(), days, generation)
    }

    private fun filename(c: BackupSchedule) = "MyNest-review-sample-" + c.generation + ".mynest"

    private fun expectedOutput(token: String, c: BackupSchedule): Uri =
        DocumentsContract.buildDocumentUriUsingTree(AndroidReviewExternalLease.canonicalUri(token),
            ReviewExternalFolder.documentId(token) + "/" + filename(c))

    private fun removeOwnedOutput(token: String) {
        val c = configuration(token) ?: return
        val output = expectedOutput(token, c)
        if (prefs.getString("output", null) != output.toString()) return
        runCatching { DocumentsContract.deleteDocument(app.contentResolver, output) }
        check(prefs.edit().remove("output").putBoolean("ready", false).commit())
    }

    private fun cleanupLocked(token: String) {
        val saved = prefs.getString("token", null)
        if (saved != null && saved != token) return // an old worker must never touch a new scope
        if (saved == token) removeOwnedOutput(token)
        lease.close(token)
        secret.delete()
        check(prefs.edit().clear().commit())
        manager.cancelUniqueWork(PERIODIC)
        manager.cancelUniqueWork(NOW)
    }

    private fun enqueueCleanup(token: String) {
        manager.enqueueUniqueWork(CLEANUP, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ReviewExternalScheduleWorker>()
                .setInputData(workDataOf(TOKEN to token, EXPIRE to true))
                .setInitialDelay(8L, TimeUnit.DAYS).build()).result.get()
    }

    private fun enqueuePeriodic(token: String, days: Int) {
        manager.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ReviewExternalScheduleWorker>(days.toLong(), TimeUnit.DAYS)
                .setInputData(workDataOf(TOKEN to token)).setInitialDelay(days.toLong(), TimeUnit.DAYS).build())
    }

    companion object {
        internal const val PERIODIC = "mynest-review-external-periodic"
        internal const val NOW = "mynest-review-external-now"
        private const val CLEANUP = "mynest-review-external-cleanup"
        internal const val TOKEN = "mynest-review-external-token"
        internal const val EXPIRE = "mynest-review-external-expire"
        private val lock = Mutex()
    }
}

@Keep
class ReviewExternalScheduleWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val token = inputData.getString(ReviewExternalSchedule.TOKEN) ?: return@withContext Result.failure()
        val cleanup = inputData.getBoolean(ReviewExternalSchedule.EXPIRE, false)
        try {
            if (ReviewExternalSchedule(applicationContext).work(token, cleanup)) Result.success() else Result.failure()
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { if (cleanup) Result.retry() else Result.failure() }
    }
}
