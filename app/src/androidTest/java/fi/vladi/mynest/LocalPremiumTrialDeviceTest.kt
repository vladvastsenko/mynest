package fi.vladi.mynest

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fi.vladi.mynest.data.SettingsRepository
import fi.vladi.mynest.monetization.PlayAccess
import fi.vladi.mynest.monetization.hasInternet
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalPremiumTrialDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun startsWithoutNetworkOrPlayAndExpiryClosesOpenHousehold() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val trial=context.getSharedPreferences("mynest-local-trial-v1",Context.MODE_PRIVATE)
        val qa=context.getSharedPreferences("debug-qa-plan-v1",Context.MODE_PRIVATE)
        assertFalse("This scenario requires a disconnected test emulator",hasInternet(context))
        assertTrue(trial.edit().clear().commit())
        assertTrue(qa.edit().clear().commit())
        runBlocking { SettingsRepository(context).finishOnboarding() }
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("free_offline_gate")
            compose.onNodeWithTag("household_content").assertDoesNotExist()
            compose.onNodeWithTag("start_local_trial").performScrollTo().performClick()
            waitFor("household_content")
            assertFalse(hasInternet(context))
            assertTrue(PlayAccess.permitsScheduledBackup(context))
            // The test simulates an expired persisted clock; production has no test hook.
            assertTrue(trial.edit().putString("trial","ended").commit())
            waitFor("free_offline_gate")
            compose.onNodeWithTag("household_content").assertDoesNotExist()
            compose.onNodeWithTag("start_local_trial").assertDoesNotExist()
            assertFalse(PlayAccess.permitsScheduledBackup(context))
        }
    }

    private fun waitFor(tag: String) {
        compose.waitUntil(20_000L) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }
}
