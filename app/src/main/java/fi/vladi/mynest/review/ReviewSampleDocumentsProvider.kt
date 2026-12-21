package fi.vladi.mynest.review

import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Binder
import android.os.Process
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document as Doc
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import java.io.FileNotFoundException
import java.util.UUID

/** An expiring picker destination for synthetic reviewer fixtures, not a regular file browser. */
class ReviewSampleDocumentsProvider : DocumentsProvider() {
    private val app get() = checkNotNull(context)
    override fun onCreate() = true

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val cursor = MatrixCursor(projection ?: ROOT_COLUMNS)
        val token = ReviewPickerRegistry(app).pending() ?: return cursor
        cursor.addRow(cursor.columnNames.map {
            when (it) {
                Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID -> token
                Root.COLUMN_TITLE -> app.getString(fi.vladi.mynest.R.string.review_picker_folder)
                Root.COLUMN_FLAGS -> Root.FLAG_SUPPORTS_CREATE or Root.FLAG_SUPPORTS_IS_CHILD or Root.FLAG_LOCAL_ONLY
                else -> null
            }
        })
        return cursor
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val token = documentId.removeSuffix("/sample")
        val sample = documentId == leaf(token) && ownerTarget(token)
        if (!sample) checkPending(documentId)
        val cursor = MatrixCursor(projection ?: DOC_COLUMNS)
        cursor.addRow(cursor.columnNames.map {
            when (it) {
                Doc.COLUMN_DOCUMENT_ID -> documentId
                Doc.COLUMN_DISPLAY_NAME -> if (sample) "sample.mynest" else app.getString(fi.vladi.mynest.R.string.review_picker_folder)
                Doc.COLUMN_MIME_TYPE -> if (sample) "application/octet-stream" else Doc.MIME_TYPE_DIR
                Doc.COLUMN_FLAGS -> if (sample) Doc.FLAG_SUPPORTS_WRITE or Doc.FLAG_SUPPORTS_DELETE else Doc.FLAG_DIR_SUPPORTS_CREATE
                else -> null
            }
        })
        return cursor
    }

    override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?): Cursor {
        checkPending(parentDocumentId)
        return MatrixCursor(projection ?: DOC_COLUMNS)
    }

    override fun isChildDocument(parentDocumentId: String, documentId: String) =
        ownerTarget(parentDocumentId) && documentId == leaf(parentDocumentId)

    override fun createDocument(parentDocumentId: String, mimeType: String, displayName: String): String {
        if (!ownerTarget(parentDocumentId) || mimeType != "application/octet-stream" || displayName != "sample.mynest")
            throw FileNotFoundException("Review destination unavailable")
        return leaf(parentDocumentId)
    }

    override fun deleteDocument(documentId: String) {
        val token = documentId.removeSuffix("/sample")
        if (documentId != leaf(token) || !ownerTarget(token)) throw FileNotFoundException("Review destination unavailable")
        DurableReviewBackup(app).fixtureFile(token).delete()
    }

    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        val token = documentId.removeSuffix("/sample")
        if (documentId != leaf(token) || !ownerTarget(token) || mode !in setOf("r", "wt", "w"))
            throw FileNotFoundException("Review sample unavailable")
        return ParcelFileDescriptor.open(DurableReviewBackup(app).fixtureFile(token), ParcelFileDescriptor.parseMode(mode))
    }

    private fun ownerTarget(token: String) = Binder.getCallingUid() == Process.myUid() &&
        DurableReviewBackup(app).ownsDestination(token)

    private fun leaf(token: String) = "$token/sample"

    private fun checkPending(documentId: String) {
        if (ReviewPickerRegistry(app).pending() != documentId && !ownerTarget(documentId)) throw FileNotFoundException("Review picker expired")
    }

    companion object {
        private val ROOT_COLUMNS = arrayOf(Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE, Root.COLUMN_FLAGS)
        private val DOC_COLUMNS = arrayOf(Doc.COLUMN_DOCUMENT_ID, Doc.COLUMN_DISPLAY_NAME, Doc.COLUMN_MIME_TYPE, Doc.COLUMN_FLAGS)
    }
}

internal class ReviewPickerRegistry(private val context: Context) {
    private val prefs = context.getSharedPreferences("mynest-review-picker-v1", Context.MODE_PRIVATE)
    private val authority get() = context.packageName + ".review-samples"
    fun pending() = if (ReviewCode.configured && prefs.getLong("expires", 0) > System.currentTimeMillis())
        prefs.getString("token", null) else null
    fun begin(): Uri {
        check(ReviewCode.configured)
        val token = UUID.randomUUID().toString()
        check(prefs.edit().putString("token", token).putLong("expires", System.currentTimeMillis() + 120_000L).commit())
        invalidate()
        return DocumentsContract.buildDocumentUri(authority, token)
    }
    fun consume(choice: Uri?): String? {
        val token = pending()
        check(prefs.edit().clear().commit())
        invalidate()
        if (token == null || choice == null) return null
        return token.takeIf { choice == DocumentsContract.buildTreeDocumentUri(authority, token) }
    }
    private fun invalidate() = context.contentResolver.notifyChange(DocumentsContract.buildRootsUri(authority), null)
}
