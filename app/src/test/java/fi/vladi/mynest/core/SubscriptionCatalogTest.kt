package fi.vladi.mynest.core

import org.junit.Assert.*
import org.junit.Test

class SubscriptionCatalogTest{
    @Test fun catalogIsUniqueAndIncludesCommonServices(){
        assertTrue(subscriptionCatalog.size>=50)
        assertEquals(subscriptionCatalog.size,subscriptionCatalog.distinctBy{it.lowercase(java.util.Locale.ROOT)}.size)
        assertTrue(subscriptionCatalog.containsAll(listOf("Spotify","Netflix","Apple TV","Disney+","YouTube Premium")))
        assertEquals(subscriptionCatalog,subscriptionSuggestions(" "))
    }
    @Test fun searchIgnoresCaseAndSupportsAlternativeSpelling(){
        assertEquals(listOf("Spotify"),subscriptionSuggestions(" SPOTIFY "))
        assertEquals(listOf("Apple TV"),subscriptionSuggestions("apple tv+"))
        assertTrue(subscriptionSuggestions("YouTube premium").contains("YouTube Premium"))
        assertTrue(subscriptionSuggestions("unknown service 123").isEmpty())
    }
}
