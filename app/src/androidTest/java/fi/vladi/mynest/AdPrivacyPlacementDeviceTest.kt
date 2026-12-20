package fi.vladi.mynest

import androidx.compose.runtime.MutableState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fi.vladi.mynest.data.SettingsRepository
import fi.vladi.mynest.monetization.hasInternet
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalTestApi::class)
class AdPrivacyPlacementDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun freeOnlineSettingsShowsOptionsOnlyAtBottomAndKeepsPrivacyRoute() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue("Free settings need an online emulator", hasInternet(context))
        runBlocking { SettingsRepository(context).finishOnboarding() }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val nav = hasTestTag("mynest-nav-settings")
            compose.waitUntil(30_000L) { compose.onAllNodes(nav).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(nav).performClick()
            val list = hasTestTag("mynest-settings-list")
            compose.waitUntil(10_000L) { compose.onAllNodes(list).fetchSemanticsNodes().isNotEmpty() }

            // Isolate layout from country, ad account and remote UMP configuration. No real ad click.
            lateinit var shownByUmp: MutableState<Boolean>
            scenario.onActivity { activity ->
                val ads = MainActivity::class.java.getDeclaredField("ads").let {
                    it.isAccessible = true
                    it.get(activity)!!
                }
                @Suppress("UNCHECKED_CAST")
                shownByUmp = ads.javaClass.getDeclaredField("privacyRequired\$delegate").let {
                    it.isAccessible = true
                    it.get(ads) as MutableState<Boolean>
                }
                shownByUmp.value = true
            }
            val options = hasTestTag("mynest-ad-privacy-options")
            val title = context.getString(R.string.privacy_title)
            compose.onNode(options).assertIsNotDisplayed()
            compose.onNode(list).performScrollToNode(options)
            compose.onNode(options).assertIsDisplayed()

            val privacy = hasText(title) and hasClickAction()
            compose.onNode(list).performScrollToNode(privacy)
            val button = compose.onNode(privacy).assertIsDisplayed()
            val remaining = compose.onNode(options).fetchSemanticsNode().boundsInRoot.top
            assertTrue("Ad privacy belongs below the privacy navigation", button.fetchSemanticsNode().boundsInRoot.bottom <= remaining)
            button.performClick()
            compose.onNodeWithTag("mynest-ad-privacy-options").assertIsDisplayed()
        }
    }
}
