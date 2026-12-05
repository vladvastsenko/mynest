package fi.vladi.mynest.core
import org.junit.Assert.*
import org.junit.Test
class FoundationTest {
    @Test fun allLanguages() { assertEquals(25, languages.size); assertEquals(25, languages.map { it.tag }.distinct().size) }
    @Test fun localeFallback() { assertEquals("en", suggestedLanguage("ja")); assertEquals("nb", suggestedLanguage("no")); assertEquals("pt", suggestedLanguage("pt-PT")); assertEquals("uk", suggestedLanguage("uk")) }
    @Test fun greetingBoundaries() { assertEquals(Greeting.EVENING, greeting(4)); assertEquals(Greeting.MORNING, greeting(5)); assertEquals(Greeting.MORNING, greeting(11)); assertEquals(Greeting.AFTERNOON, greeting(12)); assertEquals(Greeting.AFTERNOON, greeting(17)); assertEquals(Greeting.EVENING, greeting(18)) }
    @Test(expected = IllegalArgumentException::class) fun invalidHour() { greeting(24) }
}
