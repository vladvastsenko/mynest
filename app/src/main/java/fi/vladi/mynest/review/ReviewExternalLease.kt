package fi.vladi.mynest.review

/** Durable entitlement to one freshly selected *synthetic* tree, not access to arbitrary folders. */
internal class ReviewExternalLease(
    private val journal: Journal,
    private val grants: Grants,
    private val now: () -> Long = System::currentTimeMillis,
) {
    internal enum class Phase { RESERVED, ACTIVE, RELEASING }
    internal data class Entry(val token: String, val phase: Phase, val expiresAt: Long)
    internal data class Grant(val read: Boolean, val write: Boolean)

    internal interface Journal {
        /** A corrupt non-empty journal must throw, not be interpreted as Empty. */
        fun read(): Entry?
        fun write(entry: Entry?)
    }
    internal interface Grants {
        /** Includes all persisted app-UID grants; not merely our known reviewer destination. */
        fun snapshot(): Map<String, Grant>
        fun take(canonicalId: String)
        fun release(canonicalId: String, grant: Grant)
    }

    /** Caller must verify real native picker grant flags and canonicalized Android tree URI. */
    fun acquire(token: String, authority: String?, documentId: String?): Entry = synchronized(lock) {
        require(ReviewExternalFolder.accepts(authority, documentId, token))
        check(journal.read() == null)
        // Do not change flags/recency of any existing UID grant, and leave Android's pruning cap untouched.
        check(grants.snapshot().isEmpty()) { "Existing app folder permissions: use the app-private reviewer exercise" }
        val id = ReviewExternalFolder.documentId(token)
        val entry = Entry(token, Phase.RESERVED, now() + MAX_DURATION_MS)
        journal.write(entry)
        try {
            grants.take(id)
            check(grants.snapshot()[id] == Grant(read = true, write = true))
            entry.copy(phase = Phase.ACTIVE).also(journal::write)
        } catch (e: Exception) {
            // Keep the durable obligation if cleanup itself fails. Never silently abandon a grant.
            runCatching { releaseKnown(entry) }.exceptionOrNull()?.let(e::addSuppressed)
            throw e
        }
    }

    fun current(): Entry? = synchronized(lock) { journal.read() }

    fun active(): Entry? = synchronized(lock) {
        val entry = journal.read() ?: return@synchronized null
        if (entry.phase == Phase.ACTIVE && entry.expiresAt <= now()) return@synchronized null
        if (entry.phase != Phase.ACTIVE) {
            releaseKnown(entry)
            return@synchronized null
        }
        val id = ReviewExternalFolder.documentId(entry.token)
        if (grants.snapshot()[id] != Grant(read = true, write = true)) {
            releaseKnown(entry)
            return@synchronized null
        }
        entry
    }

    fun close(expectedToken: String) = synchronized(lock) {
        val entry = journal.read()
        if (entry?.token == expectedToken) releaseKnown(entry)
    }

    private fun releaseKnown(entry: Entry) {
        val id = ReviewExternalFolder.documentId(entry.token)
        journal.write(entry.copy(phase = Phase.RELEASING))
        grants.snapshot()[id]?.let { grants.release(id, it) }
        check(id !in grants.snapshot()) { "Reviewer grant release must be confirmed before clearing journal" }
        journal.write(null)
    }

    companion object {
        private val lock = Any()
        internal const val MAX_DURATION_MS = 8L * 24L * 60L * 60L * 1000L
    }
}
