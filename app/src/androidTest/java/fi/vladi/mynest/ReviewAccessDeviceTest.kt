package fi.vladi.mynest

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fi.vladi.mynest.data.Asset
import fi.vladi.mynest.data.NestDatabase
import fi.vladi.mynest.monetization.PlayAccess
import fi.vladi.mynest.monetization.hasInternet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReviewAccessDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()

    @OptIn(ExperimentalTestApi::class)
    @Test fun reusableCodeEntersIsolatedWorkspaceOfflineWithoutStartingTrial() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val trial = context.getSharedPreferences("mynest-local-trial-v1", Context.MODE_PRIVATE)
        val qa = context.getSharedPreferences("debug-qa-plan-v1", Context.MODE_PRIVATE)
        assertFalse(hasInternet(context))
        assertTrue(trial.edit().clear().commit())
        assertTrue(qa.edit().clear().commit())
        val folderGrantsBefore = context.contentResolver.persistedUriPermissions.map { Triple(it.uri, it.isReadPermission, it.isWritePermission) }.toSet()
        val sentinel = "Private household sentinel"
        runBlocking {
            withContext(Dispatchers.IO) {
                NestDatabase.get(context).inventory().saveAsset(Asset(id = "review-test-private", title = sentinel))
            }
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitForTag("mynest-language-continue")
            compose.onNodeWithTag("mynest-language-continue").performClick()
            waitForTag("free_offline_gate")
            val before = trial.all.toMap()
            compose.onNodeWithTag("start_local_trial").assertExists()
            val stock = context.getString(R.string.review_sample_home) + " · 01"
            val asset = context.getString(R.string.review_sample_home) + " · 02"
            val forecast = context.getString(R.string.premium_stock_forecast)

            compose.onNodeWithTag("review_open").assertDoesNotExist()
            compose.onNodeWithTag("mynest-about-offline").performScrollTo().performClick()
            compose.onNodeWithTag("review_open").performClick()
            compose.onNodeWithTag("review_code_input").performTextInput("WrongReviewFixture2026X0000")
            compose.onNodeWithTag("review_code_confirm").performClick()
            compose.onNodeWithTag("review_code_invalid").assertIsDisplayed()
            // Fixture is Android-test-only and its digest is explicitly rejected by release builds.
            compose.onNodeWithTag("review_code_input").performTextInput("MyNestReviewTestFixture2026X4")
            compose.onNodeWithTag("review_code_confirm").performClick()
            waitForTag("review_tool_list")
            compose.onNodeWithTag("household_content").assertDoesNotExist()
            compose.onNodeWithTag("review_stock").performClick()
            compose.waitUntil(20_000L) { compose.onAllNodesWithText(stock, substring = true).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(stock, substring = true).performClick()
            compose.waitUntil(20_000L) { compose.onAllNodesWithText(forecast, substring = true).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(forecast, substring = true).assertIsDisplayed()
            compose.onNodeWithTag("review_back").performClick()

            compose.onNodeWithTag("review_tool_list").performScrollToNode(hasTestTag("review_assets"))
            compose.onNodeWithTag("review_assets").performClick()
            compose.waitUntil(20_000L) { compose.onAllNodesWithText(asset, substring = true).fetchSemanticsNodes().isNotEmpty() }
            compose.onAllNodesWithText(sentinel, substring = true).assertCountEquals(0)
            compose.onNodeWithTag("review_back").performClick()

            compose.onNodeWithTag("review_tool_list").performScrollToNode(hasTestTag("review_backup"))
            compose.onNodeWithTag("review_backup").performClick()
            compose.onNode(hasSetTextAction()).performTextInput("demonstration")
            compose.onNodeWithTag("review_create_backup").performScrollTo().performClick()
            waitForTag("review_backup_result")
            compose.onNodeWithTag("review_backup_result").assertTextEquals(context.getString(R.string.sec_backup_done))
            compose.onNode(hasSetTextAction()).performTextInput("demonstration")
            compose.onNodeWithTag("review_restore_backup").performScrollTo().performClick()
            compose.waitUntil(30_000L) {
                compose.onAllNodesWithText(context.getString(R.string.sec_restore_done)).fetchSemanticsNodes().isNotEmpty()
            }

            // Exercise the real isolated WorkManager path, not just interval selection.
            compose.onNode(hasSetTextAction()).performTextInput("scheduled-sample")
            compose.onNodeWithTag("review_schedule_save").performScrollTo().performClick()
            compose.onNodeWithTag("review_schedule_run").performScrollTo().performClick()
            waitForTag("review_schedule_complete")
            compose.onNode(hasSetTextAction()).performTextInput("scheduled-sample")
            compose.onNodeWithTag("review_restore_backup").performScrollTo().performClick()
            compose.waitUntil(30_000L) {
                compose.onAllNodesWithText(context.getString(R.string.sec_restore_done)).fetchSemanticsNodes().isNotEmpty()
            }
            assertFalse(PlayAccess.permitsScheduledBackup(context))
            compose.onNodeWithTag("review_schedule_stop").performScrollTo().performClick()
            compose.onNodeWithTag("review_schedule_run").assertDoesNotExist()
            compose.onNodeWithTag("review_exit").performClick()
            waitForTag("free_offline_gate")
            assertEquals(before, trial.all.toMap())
            assertEquals(folderGrantsBefore, context.contentResolver.persistedUriPermissions.map { Triple(it.uri, it.isReadPermission, it.isWritePermission) }.toSet())
            assertFalse(PlayAccess.permitsScheduledBackup(context))
            compose.onNodeWithTag("review_open").assertDoesNotExist()
            compose.onNodeWithTag("mynest-about-offline").performScrollTo().performClick()
            compose.onNodeWithTag("review_open").performClick()
            compose.onNodeWithTag("review_code_input").performTextInput("MyNestReviewTestFixture2026X4")
            compose.onNodeWithTag("review_code_confirm").performClick()
            waitForTag("review_tool_list")
            scenario.recreate()
            waitForTag("free_offline_gate")
            compose.onNodeWithTag("review_workspace").assertDoesNotExist()
        }
        // A debug-only plan allows the ordinary Settings path on the offline test device.
        assertTrue(qa.edit().putString("mode", "PREMIUM").commit())
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                waitForTag("mynest-nav-settings")
                compose.onNodeWithTag("mynest-nav-settings").performClick()
                compose.onNodeWithTag("review_open").assertDoesNotExist()
                compose.onNodeWithTag("mynest-settings-list").performScrollToNode(hasTestTag("mynest-about-settings"))
                compose.onNodeWithTag("mynest-about-settings").performClick()
                compose.onNodeWithTag("review_open").performClick()
                waitForTag("review_code_input")
            }
        } finally {
            assertTrue(qa.edit().clear().commit())
        }
        runBlocking {
            withContext(Dispatchers.IO) {
                val inventory = NestDatabase.get(context).inventory()
                assertEquals(sentinel, inventory.assets().first().single { it.id == "review-test-private" }.title)
                assertFalse(inventory.assets().first().any { it.id == "review-asset" })
            }
        }
    }

    private fun waitForTag(tag: String) {
        compose.waitUntil(45_000L) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }
}
