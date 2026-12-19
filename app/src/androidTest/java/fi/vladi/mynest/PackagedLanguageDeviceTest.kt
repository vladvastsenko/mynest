package fi.vladi.mynest

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fi.vladi.mynest.data.SettingsRepository
import fi.vladi.mynest.monetization.hasInternet
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PackagedLanguageDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun switchesAndRetainsDanishAndGermanOffline() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertFalse("Expected an offline emulator", hasInternet(context))
        runBlocking { SettingsRepository(context).finishOnboarding() }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitFor(hasTestTag("start_local_trial"))
            compose.onNodeWithTag("start_local_trial").performScrollTo().performClick()
            waitFor(hasTestTag("household_content"))
            fun switch(previousSettings: String, previousLanguage: String, pickerTitle: String,
                       continueText: String, choice: String, newLanguage: String) {
                val settings = hasText(previousSettings) and hasClickAction()
                waitFor(settings)
                compose.onNode(settings).performClick()
                val language = hasText(previousLanguage) and hasClickAction()
                waitFor(language)
                compose.onNode(language).performScrollTo().performClick()
                waitFor(hasText(pickerTitle))
                // The picker exposes its closed selector as the only clickable node other than Continue.
                compose.onNode(hasClickAction() and !hasText(continueText)).performClick()
                compose.onNodeWithText(choice, substring = true).performScrollTo().performClick()
                compose.onNodeWithText(continueText).performClick()
                waitFor(hasText(newLanguage) and hasClickAction())
            }
            switch("Settings", "Language", "Choose your language", "Continue", "Dansk", "Sprog")
            switch("Indstillinger", "Sprog", "Vælg sprog", "Fortsæt", "Deutsch", "Sprache")
            scenario.recreate()
            waitFor(hasText("Sprache") and hasClickAction())
            compose.onNodeWithText("Einstellungen").assertExists()
            assertFalse(hasInternet(context))
        }
    }

    private fun waitFor(matcher: SemanticsMatcher) {
        compose.waitUntil(20_000L) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }
}
