package fi.vladi.mynest.review

import android.content.Context
import android.util.AtomicFile
import androidx.annotation.Keep
import androidx.work.*
import fi.vladi.mynest.data.Settings
import fi.vladi.mynest.security.BackupSettings
import fi.vladi.mynest.security.BackupStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FilterOutputStream
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Restart exercise owns one private artifact; it has no URI, user password, or live database. */
internal class DurableReviewBackup(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("mynest-review-restart-fixture", Context.MODE_PRIVATE)
    private val output = AtomicFile(File(app.noBackupFilesDir, "review-restart-fixture.mynest"))
    private val manager get() = WorkManager.getInstance(app)

    internal data class Status(val days: Int = 0, val ready: Boolean = false, val failed: Boolean = false)

    fun status(): Status {
        if (prefs.getLong("expires", 0) <= System.currentTimeMillis()) return Status()
        val days = prefs.getInt("days", 0)
        return Status(days, output.baseFile.isFile, prefs.getBoolean("failed", false))
    }

    suspend fun configure(days: Int) = withContext(Dispatchers.IO) {
        lock.withLock {
            require(days in setOf(1, 7))
            check(ReviewCode.configured)
            stopLocked()
            val id = UUID.randomUUID().toString()
            check(prefs.edit().putString("id", id).putInt("days", days)
                .putLong("expires", System.currentTimeMillis() + TimeUnit.DAYS.toMillis(8)).commit())
            val data = workDataOf(TOKEN to id)
            manager.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<DurableReviewBackupWorker>(days.toLong(), TimeUnit.DAYS)
                    .setInitialDelay(days.toLong(), TimeUnit.DAYS).setInputData(data).build())
            manager.enqueueUniqueWork(CLEANUP, ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<DurableReviewBackupWorker>()
                    .setInitialDelay(8L, TimeUnit.DAYS)
                    .setInputData(workDataOf(TOKEN to id, EXPIRE to true)).build())
        }
    }

    suspend fun runNow() = withContext(Dispatchers.IO) {
        lock.withLock {
            check(status().days in setOf(1, 7))
            val id = checkNotNull(prefs.getString("id", null))
            manager.enqueueUniqueWork(NOW, ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<DurableReviewBackupWorker>()
                    .setInputData(workDataOf(TOKEN to id)).build())
        }
    }

    suspend fun stop() = withContext(Dispatchers.IO) { lock.withLock { stopLocked() } }

    private fun stopLocked() {
        check(prefs.edit().clear().commit())
        output.delete()
        manager.cancelUniqueWork(PERIODIC)
        manager.cancelUniqueWork(NOW)
        manager.cancelUniqueWork(CLEANUP)
    }

    internal suspend fun write(id: String, cleanup: Boolean): Boolean = lock.withLock {
        if (prefs.getString("id", null) != id) return@withLock true
        if (cleanup || status().days == 0 || !ReviewCode.configured) {
            stopLocked()
            return@withLock true
        }
        try {
            // Always regenerate built-in samples. Nothing the reviewer typed can be persisted.
            val db = newReviewDatabase(app)
            try {
                seedReviewDatabase(app, db)
                val fixturePassword = password()
                val raw = output.startWrite()
                try {
                    BackupStore(app, db).exportTo(object : FilterOutputStream(raw) {
                        override fun write(bytes: ByteArray, offset: Int, length: Int) = raw.write(bytes, offset, length)
                        override fun close() { flush() } // AtomicFile owns the stream.
                    }, fixturePassword, BackupSettings(Settings(onboarded = true), "en"))
                    output.finishWrite(raw)
                } catch (e: Exception) {
                    output.failWrite(raw)
                    throw e
                } finally { fixturePassword.fill('\u0000') }
            } finally { db.close() }
            prefs.edit().putBoolean("failed", false).apply()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            prefs.edit().putBoolean("failed", true).apply()
            false
        }
    }

    suspend fun restoreInto(reviewDb: fi.vladi.mynest.data.NestDatabase) = withContext(Dispatchers.IO) {
        lock.withLock {
            check(status().ready)
            val fixturePassword = password()
            try {
                output.openRead().use { BackupStore(app, reviewDb).restoreFrom(it, fixturePassword) }
                reviewDb.restoreJournal().clear()
            } finally { fixturePassword.fill('\u0000') }
        }
    }

    companion object {
        internal const val TOKEN = "mynest-review-restart-id"
        internal const val EXPIRE = "mynest-review-restart-expire"
        internal const val PERIODIC = "mynest-review-restart-periodic"
        internal const val NOW = "mynest-review-restart-now"
        private const val CLEANUP = "mynest-review-restart-cleanup"
        private val lock = Mutex()
        // Public fixture phrase, never for a user backup or authorization.
        private fun password() = "MyNest synthetic review fixture".toCharArray()
    }
}

@Keep
class DurableReviewBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val id = inputData.getString(DurableReviewBackup.TOKEN) ?: return@withContext Result.failure()
        if (DurableReviewBackup(applicationContext).write(id, inputData.getBoolean(DurableReviewBackup.EXPIRE, false))) {
            Result.success()
        } else {
            Result.failure()
        }
    }
}
