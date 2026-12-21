package fi.vladi.mynest

import android.content.Context
import android.os.Process
import android.provider.DocumentsContract
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import fi.vladi.mynest.monetization.PlayAccess
import fi.vladi.mynest.monetization.hasInternet
import fi.vladi.mynest.review.DurableReviewBackup
import fi.vladi.mynest.security.ScheduledBackup
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/** Run each method in a separate adb am instrument invocation, with force-stop in between. */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalTestApi::class)
class ReviewRestartProcessTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val marker get() = context.getSharedPreferences("restart-instrumentation-fixture", Context.MODE_PRIVATE)

    @Test fun configureInFirstProcess() {
        assertFalse(hasInternet(context))
        val before = persistedGrants()
        assertPickerHidden()
        assertProductionRejectsSampleAuthority()
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("mynest-language-continue")
            compose.onNodeWithTag("mynest-language-continue").performClick()
            enterReviewBackup()
            compose.onNodeWithTag("review_restart_schedule").performScrollTo().performClick()
            selectReviewSampleFolder()
            waitFor("review_restart_status")
            verifyQueuedPeriodic()
            assertPickerHidden()
            assertEquals(before, persistedGrants())
            assertTrue(marker.edit().putInt("pid", Process.myPid()).commit())
        }
    }

    @Test fun reopenAfterForceStop() {
        val priorPid = marker.getInt("pid", 0)
        assertTrue("The first instrumentation phase must configure the fixture", priorPid > 0)
        assertNotEquals("Test must run in a different Android OS process", priorPid, Process.myPid())
        assertFalse(hasInternet(context))
        val before = persistedGrants()
        assertPickerHidden()
        ActivityScenario.launch(MainActivity::class.java).use {
            enterReviewBackup()
            waitFor("review_restart_status")
            verifyQueuedPeriodic()
            compose.onNodeWithTag("review_restart_run").performScrollTo().performClick()
            waitFor("review_restart_restore")
            assertTrue(context.noBackupFilesDir.listFiles().orEmpty().any { it.name.startsWith("review-restart-") && it.length() > 0 })
            compose.onNodeWithTag("review_restart_restore").performScrollTo().performClick()
            compose.waitUntil(30_000L) {
                compose.onAllNodesWithText(context.getString(R.string.sec_restore_done)).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("review_restart_stop").performScrollTo().performClick()
            waitFor("review_restart_schedule")
            assertFalse("Private fixture remained after Stop", context.noBackupFilesDir.listFiles().orEmpty().any { it.name.matches(Regex("review-restart-[0-9a-f-]{36}\\.mynest")) })
            assertFalse(PlayAccess.permitsScheduledBackup(context))
            assertEquals(before, persistedGrants())
            assertPickerHidden()
            waitForPeriodicCancellation()
        }
        assertTrue(marker.edit().clear().commit())
    }

    private fun persistedGrants() =
        context.contentResolver.persistedUriPermissions.map { Triple(it.uri, it.isReadPermission, it.isWritePermission) }.toSet()

    private fun assertProductionRejectsSampleAuthority() = runBlocking {
        val token = java.util.UUID.randomUUID().toString()
        val uri = DocumentsContract.buildTreeDocumentUri(context.packageName + ".review-samples", token)
        val store = ScheduledBackup(context)
        val before = store.config()
        val grants = persistedGrants()
        val testPassword = "synthetic-only-test".toCharArray()
        val error = try { runCatching { store.configure(uri, 1, testPassword) }.exceptionOrNull() }
        finally { testPassword.fill('\u0000') }
        assertTrue(error is IllegalArgumentException)
        assertEquals("Reviewer sample folder is not a production backup destination", error?.message)
        assertEquals(before, store.config())
        assertEquals(grants, persistedGrants())
    }

    private fun assertPickerHidden() {
        val uri = DocumentsContract.buildRootsUri(context.packageName + ".review-samples")
        val rows = context.contentResolver.query(uri, null, null, null, null)?.use { it.count }
        assertEquals("Reviewer root must not be visible outside selection", 0, rows)
    }

    private fun enterReviewBackup() {
        waitFor("free_offline_gate")
        compose.onNodeWithTag("mynest-about-offline").performScrollTo().performClick()
        compose.onNodeWithTag("review_open").performClick()
        compose.onNodeWithTag("review_code_input").performTextInput("MyNestReviewTestFixture2026X4")
        compose.onNodeWithTag("review_code_confirm").performClick()
        waitFor("review_tool_list")
        compose.onNodeWithTag("review_tool_list").performScrollToNode(hasTestTag("review_backup"))
        compose.onNodeWithTag("review_backup").performClick()
    }

    private fun verifyQueuedPeriodic() {
        val manager = WorkManager.getInstance(context)
        compose.waitUntil(15_000L) {
            manager.getWorkInfosForUniqueWork(DurableReviewBackup.PERIODIC).get(5, TimeUnit.SECONDS)
                .any { it.state == WorkInfo.State.ENQUEUED }
        }
    }

    private fun waitForPeriodicCancellation() {
        val manager = WorkManager.getInstance(context)
        compose.waitUntil(15_000L) {
            manager.getWorkInfosForUniqueWork(DurableReviewBackup.PERIODIC).get(5, TimeUnit.SECONDS)
                .all { it.state.isFinished }
        }
    }

    private fun waitFor(tag: String) {
        compose.waitUntil(45_000L) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }
}
