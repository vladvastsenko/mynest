package fi.vladi.mynest.review

import org.junit.Assert.*
import org.junit.Test

class ReviewCodeTest {
    private val digest = "338536da6454aa97e410d67f4da466f10b3d73eaadc87c13603bf6c3ecdcb9cb"

    @Test fun acceptsOnlyTheConfiguredReusableCredential() {
        assertTrue(ReviewCode.accepts("MyNestReviewTestFixture2026X4", digest))
        assertTrue(ReviewCode.accepts("MyNestReviewTestFixture2026X4", digest))
        assertFalse(ReviewCode.accepts("MyNestReviewTestFixture2026X5", digest))
        assertFalse(ReviewCode.accepts("MyNestReviewTestFixture2026X4", ""))
        assertFalse(ReviewCode.accepts("MyNestReviewTestFixture2026X4", "g".repeat(64)))
        assertFalse(ReviewCode.accepts("tooShort", digest))
        assertFalse(ReviewCode.accepts("a".repeat(100), digest))
    }
}
