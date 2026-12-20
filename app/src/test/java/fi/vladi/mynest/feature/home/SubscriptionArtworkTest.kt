package fi.vladi.mynest.feature.home

import fi.vladi.mynest.core.subscriptionCatalog
import fi.vladi.mynest.core.subscriptionSuggestions
import org.junit.Assert.*
import org.junit.Test

class SubscriptionArtworkTest {
    @Test fun everySuggestionHasLocalArtwork() {
        assertTrue(subscriptionCatalog.isNotEmpty())
        assertTrue(subscriptionSuggestions("").all { subscriptionArtworkCategory(it) != null })
    }

    @Test fun thePopularServicesUseTheirCategories() {
        assertEquals(SubscriptionArtworkCategory.Music, subscriptionArtworkCategory("  SPOTIFY "))
        for (service in listOf("Netflix", "Apple TV", "Disney+", "YouTube Premium", "Prime Video", "HBO Max")) {
            assertEquals(service, SubscriptionArtworkCategory.Video, subscriptionArtworkCategory(service))
        }
        assertEquals(SubscriptionArtworkCategory.Video, subscriptionArtworkCategory("Apple TV+"))
    }

    @Test fun aCustomNameRetainsItsInitialsFallback() {
        assertNull(subscriptionArtworkCategory("My neighbourhood gym"))
    }
}
