package fi.vladi.mynest.review

import org.junit.Assert.*
import org.junit.Test

class ReviewExternalLeaseTest {
    private val token = "0123456789abcdef0123456789abcdef"
    private val other = "unrelated-folder"
    private val id = ReviewExternalFolder.documentId(token)
    private val rw = ReviewExternalLease.Grant(true, true)
    private var time = 0L
    private val journal = MemoryJournal()
    private val grants = FakeGrants()
    private fun newInstance() = ReviewExternalLease(journal, grants) { time }
    private fun acquire() = newInstance().acquire(token, ReviewExternalFolder.PROVIDER, id)

    @Test fun neverAdoptsOrUpdatesPriorGrant() {
        for (prior in listOf(other, id)) {
            grants.current[prior] = rw
            assertThrows(IllegalStateException::class.java) { acquire() }
            assertEquals(mapOf(prior to rw), grants.current)
            assertNull(journal.entry)
            grants.current.clear()
        }
        assertEquals(0, grants.takes)
        assertTrue(grants.releases.isEmpty())
    }

    @Test fun recoveredLeaseCanCloseWithoutTouchingLaterUnrelatedGrant() {
        val active = acquire()
        grants.current[other] = rw
        assertEquals(active, newInstance().active())
        newInstance().close("stale-token")
        assertTrue(grants.releases.isEmpty())
        newInstance().close(token)
        assertEquals(listOf(id), grants.releases)
        assertEquals(mapOf(other to rw), grants.current)
        assertNull(journal.entry)
    }

    @Test fun processDeathAfterTakeLeavesRecoverableReservation() {
        journal.entry = ReviewExternalLease.Entry(token, ReviewExternalLease.Phase.RESERVED, 1000L)
        grants.current[id] = rw
        grants.current[other] = rw
        assertNull(newInstance().active())
        assertEquals(listOf(id), grants.releases)
        assertEquals(mapOf(other to rw), grants.current)
        assertNull(journal.entry)
    }

    @Test fun releaseFailureRetainsJournalAndNextRecoveryRetries() {
        acquire()
        grants.failRelease = true
        assertThrows(IllegalStateException::class.java) { newInstance().close(token) }
        assertEquals(ReviewExternalLease.Phase.RELEASING, journal.entry?.phase)
        grants.failRelease = false
        assertNull(newInstance().active())
        assertNull(journal.entry)
    }

    @Test fun expiredLeaseDoesNotReleaseUnrelatedPermissions() {
        acquire()
        grants.current[other] = rw
        time = ReviewExternalLease.MAX_DURATION_MS
        assertNull(newInstance().active())
        newInstance().close(token)
        assertEquals(listOf(id), grants.releases)
        assertEquals(mapOf(other to rw), grants.current)
    }

    private class MemoryJournal : ReviewExternalLease.Journal {
        var entry: ReviewExternalLease.Entry? = null
        override fun read() = entry
        override fun write(entry: ReviewExternalLease.Entry?) { this.entry = entry }
    }

    private class FakeGrants : ReviewExternalLease.Grants {
        val current = mutableMapOf<String, ReviewExternalLease.Grant>()
        val releases = mutableListOf<String>()
        var takes = 0
        var failRelease = false
        override fun snapshot() = current.toMap()
        override fun take(canonicalId: String) {
            takes++
            current[canonicalId] = ReviewExternalLease.Grant(true, true)
        }
        override fun release(canonicalId: String, grant: ReviewExternalLease.Grant) {
            check(!failRelease)
            check(current[canonicalId] == grant)
            releases += canonicalId
            current.remove(canonicalId)
        }
    }
}
