package fi.vladi.mynest.core
import org.junit.Assert.*
import org.junit.Test
class LaunchRulesTest {
 @Test fun allLanguagesHaveDistinctTwoCodepointFlags(){
  val flags=languages.map{languageFlag(it.tag)}
  assertEquals(25,flags.size);assertEquals(25,flags.distinct().size)
  assertTrue(flags.all{it.codePointCount(0,it.length)==2})
  assertEquals("🇬🇧",languageFlag("en"));assertEquals("🇬🇷",languageFlag("el"));assertEquals("🇳🇴",languageFlag("nb"))
 }
 @Test fun welcomeUsesTwoSecondsAndRetainsDeadline(){
  assertEquals(2000L,WELCOME_MS)
  assertEquals(2000L,welcomeRemaining(3000,1000))
  assertEquals(500L,welcomeRemaining(3000,2500))
  assertEquals(0L,welcomeRemaining(3000,3500))
  assertEquals(2000L,welcomeRemaining(99999,0))
 }
}
