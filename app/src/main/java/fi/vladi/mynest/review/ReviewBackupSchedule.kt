package fi.vladi.mynest.review

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.annotation.Keep
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import fi.vladi.mynest.data.NestDatabase
import fi.vladi.mynest.data.Settings
import fi.vladi.mynest.security.BackupSettings
import fi.vladi.mynest.security.BackupStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** Scheduled samples cannot address a real household, preferences, or a persisted file grant. */
internal class ReviewBackupSchedule(
    context: Context,
    private val sample: NestDatabase,
) {
    internal data class Status(val days: Int = 0, val ready: Boolean = false, val failed: Boolean = false)
    private data class Configuration(val id: String, val password: CharArray, val language: String, val folder: Uri?)

    private val context = context.applicationContext
    private val manager = WorkManager.getInstance(this.context)
    private val guard = Any()
    private var configuration: Configuration? = null
    private var encrypted: ByteArray? = null
    private var closed = false
    val status = MutableStateFlow(Status())

    fun configure(days: Int, password: CharArray, language: String, folder: Uri? = null) {
        require(days in setOf(1, 7) && password.size in 4..256)
        require(folder == null || (folder.scheme == "content" && DocumentsContract.isTreeUri(folder)))
        synchronized(guard) {
            check(!closed)
            resetLocked()
            val id = UUID.randomUUID().toString()
            configuration = Configuration(id, password.copyOf(), language, folder)
            status.value = Status(days)
            sessions[id] = this
            val data = workDataOf(TOKEN to id)
            manager.enqueueUniquePeriodicWork(
                periodic(id), ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<ReviewBackupWorker>(days.toLong(), TimeUnit.DAYS)
                    .setInitialDelay(days.toLong(), TimeUnit.DAYS)
                    .setInputData(data).addTag(tag(id)).build(),
            )
        }
    }

    fun runNow() {
        synchronized(guard) {
            val active = checkNotNull(configuration)
            status.value = status.value.copy(failed = false)
            manager.enqueueUniqueWork(
                now(active.id), ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<ReviewBackupWorker>()
                    .setInputData(workDataOf(TOKEN to active.id)).addTag(tag(active.id)).build(),
            )
        }
    }

    fun copySample(): ByteArray? = synchronized(guard) { encrypted?.copyOf() }

    fun stop() = synchronized(guard) { resetLocked() }

    fun close() = synchronized(guard) {
        closed = true
        resetLocked()
    }

    private fun resetLocked() {
        configuration?.let { active ->
            sessions.remove(active.id, this)
            active.password.fill('\u0000')
            manager.cancelAllWorkByTag(tag(active.id))
        }
        configuration = null
        encrypted?.fill(0)
        encrypted = null
        status.value = Status()
    }

    private suspend fun writeSample(id: String): Boolean {
        val activeCopy = synchronized(guard) {
            val active = configuration ?: return true
            if (active.id != id || closed) return true
            active.copy(password = active.password.copyOf())
        }
        val password = activeCopy.password
        val destination = BoundedReviewBackup()
        var unfinishedFile: Uri? = null
        try {
            val store = BackupStore(context, sample)
            val snapshot = BackupSettings(Settings(onboarded = true), activeCopy.language)
            val tree = activeCopy.folder
            if (tree == null) {
                store.exportTo(destination, password, snapshot)
            } else {
                // Use only the temporary tree grant returned by the picker. Never claim or
                // release a persisted grant shared with the production schedule.
                val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
                val resolver = context.contentResolver
                val output = DocumentsContract.createDocument(
                    resolver, parent, "application/octet-stream", "MyNest-review-${UUID.randomUUID()}.mynest"
                ) ?: error("No sample destination")
                unfinishedFile = output
                store.export(output, password, snapshot)
                // Bound the bytes read back from the provider. Restore still authenticates them.
                resolver.openInputStream(output)?.use { it.copyTo(destination) } ?: error("No exported sample")
            }
            currentCoroutineContext().ensureActive()
            synchronized(guard) {
                if (configuration?.id != id || closed) return true
                encrypted?.fill(0)
                encrypted = destination.toByteArray()
                status.value = status.value.copy(ready = true, failed = false)
                unfinishedFile = null
            }
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            synchronized(guard) {
                if (configuration?.id == id && !closed) status.value = status.value.copy(failed = true)
            }
            return false
        } finally {
            password.fill('\u0000')
            destination.clear()
            unfinishedFile?.let { output ->
                withContext(NonCancellable) {
                    runCatching { DocumentsContract.deleteDocument(context.contentResolver, output) }
                }
            }
        }
    }

    companion object {
        internal const val TOKEN = "mynest-review-backup-id"
        private val sessions = ConcurrentHashMap<String, ReviewBackupSchedule>()
        internal fun tag(id: String) = "mynest-review-backup:$id"
        private fun periodic(id: String) = "mynest-review-periodic:$id"
        private fun now(id: String) = "mynest-review-now:$id"
        internal suspend fun writeActive(id: String) = sessions[id]?.writeSample(id)
    }
}

@Keep
class ReviewBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val id = inputData.getString(ReviewBackupSchedule.TOKEN) ?: return@withContext Result.failure()
        when (ReviewBackupSchedule.writeActive(id)) {
            true -> Result.success()
            false -> Result.failure()
            null -> {
                // In-memory review data deliberately does not survive process loss.
                WorkManager.getInstance(applicationContext).cancelAllWorkByTag(ReviewBackupSchedule.tag(id))
                Result.success()
            }
        }
    }
}
