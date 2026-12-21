package fi.vladi.mynest.review

import org.junit.Assert.*
import org.junit.Test

class ReviewExternalFolderTest {
    private val token = "0123456789abcdef0123456789abcdef"
    private val official = ReviewExternalFolder.PROVIDER
    private val selected = "primary:Download/MyNest-Review-$token"

    @Test fun onlyAuthoritativeUniqueDirectChildCanBeAccepted() {
        assertTrue(ReviewExternalFolder.accepts(official, selected, token))
        assertTrue(ReviewExternalFolder.isReserved(official, selected))
        assertFalse(ReviewExternalFolder.accepts("com.google.android.apps.docs.storage", selected, token))
        assertFalse(ReviewExternalFolder.accepts(official, "primary:Download", token))
        assertFalse(ReviewExternalFolder.accepts(official, "primary:Download/../MyNest-Review-$token", token))
        assertFalse(ReviewExternalFolder.accepts(official, "$selected/child", token))
        assertFalse(ReviewExternalFolder.accepts(official, "1234-5678:Download/MyNest-Review-$token", token))
        assertFalse(ReviewExternalFolder.accepts(official, selected, "0123456789abcdef0123456789abcdee"))
        assertFalse(ReviewExternalFolder.accepts(official, selected, "../"))
        assertFalse(ReviewExternalFolder.accepts(official, selected.replace("Download", "download"), token))
        assertFalse(ReviewExternalFolder.isReserved(official, "primary:Download/MyNest-Review-not-a-lease"))
        assertFalse(ReviewExternalFolder.isReserved(official, "primary:Download/client-backups"))
    }
}
