package fi.vladi.mynest.review

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import java.security.SecureRandom

/** Android adapter for the strict external reviewer lease. No inbox/user URI may be supplied. */
internal class AndroidReviewExternalLease(context: Context) {
    private val app = context.applicationContext
    private val resolver: ContentResolver = app.contentResolver
    private val prefs = app.getSharedPreferences("mynest-review-external-grant-journal-v1", Context.MODE_PRIVATE)

    private val lease = ReviewExternalLease(object : ReviewExternalLease.Journal {
        override fun read(): ReviewExternalLease.Entry? {
            if (prefs.all.isEmpty()) return null
            val token = checkNotNull(prefs.getString("token", null))
            ReviewExternalFolder.folderName(token) // Reject corrupt or noncanonical tokens before releasing anything.
            val phase = ReviewExternalLease.Phase.valueOf(checkNotNull(prefs.getString("phase", null)))
            val expires = prefs.getLong("expires", 0)
            check(expires > 0)
            return ReviewExternalLease.Entry(token, phase, expires)
        }

        override fun write(entry: ReviewExternalLease.Entry?) {
            val edit = prefs.edit().clear()
            if (entry != null) edit.putString("token", entry.token).putString("phase", entry.phase.name)
                .putLong("expires", entry.expiresAt)
            check(edit.commit())
        }
    }, object : ReviewExternalLease.Grants {
        override fun snapshot() = resolver.persistedUriPermissions.associate {
            val id = canonicalReservedId(it.uri)
            val index = id ?: "untouched:" + it.uri
            index to ReviewExternalLease.Grant(it.isReadPermission, it.isWritePermission)
        }

        override fun take(canonicalId: String) {
            check(ReviewExternalFolder.isReserved(ReviewExternalFolder.PROVIDER, canonicalId))
            resolver.takePersistableUriPermission(tree(canonicalId), READ_WRITE)
        }

        override fun release(canonicalId: String, grant: ReviewExternalLease.Grant) {
            check(ReviewExternalFolder.isReserved(ReviewExternalFolder.PROVIDER, canonicalId))
            val flags = (if (grant.read) Intent.FLAG_GRANT_READ_URI_PERMISSION else 0) or
                (if (grant.write) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
            check(flags != 0)
            resolver.releasePersistableUriPermission(tree(canonicalId), flags)
        }
    })

    fun acquireFromPicker(token: String, result: Intent) {
        val uri = requireNotNull(result.data)
        val id = ReviewExternalFolder.documentId(token)
        require(uri == tree(id))
        val needed = READ_WRITE or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        require((result.flags and needed) == needed)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(uri, id)
        check(resolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)
            ?.use { it.count == 0 } == true) { "Select a newly created, empty reviewer folder" }
        lease.acquire(token, uri.authority, id)
    }

    /** Active selection must be checked before WorkManager reads/writes; rolls back interrupted reservations. */
    fun current(): ReviewExternalLease.Entry? = lease.current()

    fun active(): ReviewExternalLease.Entry? = lease.active()

    fun close(expectedToken: String) = lease.close(expectedToken)

    companion object {
        private val READ_WRITE = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

        fun canonicalUri(token: String): Uri = tree(ReviewExternalFolder.documentId(token))

        fun newToken(): String {
            val bytes = ByteArray(16)
            SecureRandom().nextBytes(bytes)
            return bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        }

        private fun tree(documentId: String) = DocumentsContract.buildTreeDocumentUri(ReviewExternalFolder.PROVIDER, documentId)

        private fun canonicalReservedId(uri: Uri): String? {
            if (uri.authority != ReviewExternalFolder.PROVIDER || !DocumentsContract.isTreeUri(uri)) return null
            val id = DocumentsContract.getTreeDocumentId(uri)
            return id.takeIf { uri == tree(id) && ReviewExternalFolder.isReserved(uri.authority, id) }
        }
    }
}
