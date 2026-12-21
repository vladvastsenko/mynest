package fi.vladi.mynest

import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.Process
import android.provider.DocumentsContract
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.work.WorkInfo
import androidx.work.WorkManager
import fi.vladi.mynest.monetization.PlayAccess
import fi.vladi.mynest.monetization.hasInternet
import fi.vladi.mynest.review.DurableReviewBackup
import fi.vladi.mynest.review.ReviewExternalSchedule
import java.security.KeyStore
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
            assertTrue(before.isEmpty())
            val name = configureRealExternalTree()
            assertTrue(marker.edit().putInt("pid", Process.myPid()).putString("download",name).commit())
        }
    }

    @Test fun reopenAfterForceStop() {
        val priorPid = marker.getInt("pid", 0)
        val name = checkNotNull(marker.getString("download", null))
        assertTrue("The first instrumentation phase must configure the fixture", priorPid > 0)
        assertNotEquals("Test must run in a different Android OS process", priorPid, Process.myPid())
        assertFalse(hasInternet(context))
        val before = persistedGrants()
        assertTrue("Real external grant did not survive process loss", before.single().first.toString().contains(name))
        assertTrue(keystore().containsAlias("mynest.review-external.wrap.v1"))
        assertPickerHidden()
        assertProductionRejectsSampleAuthority()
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
            exerciseExternalTreeAfterRestart(name)
        }
        assertTrue(marker.edit().clear().commit())
    }

    private fun configureRealExternalTree(): String {
        compose.onNodeWithTag("review_external_begin").performScrollTo().performClick()
        val name = compose.onNodeWithTag("review_external_name").fetchSemanticsNode()
            .config[SemanticsProperties.Text].single().text
        assertTrue(name.matches(Regex("MyNest-Review-[a-f0-9]{32}")))
        val target = "/sdcard/Download/$name"
        shell("mkdir $target")
        assertEquals(target, shell("ls -d $target"))
        val samplePassword = "sample-review-external-verification"
        compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("review_external_password")))
            .performScrollTo().performTextInput(samplePassword)
        compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("review_external_confirm")))
            .performScrollTo().performTextInput(samplePassword)
        compose.onNodeWithTag("review_external_picker").performScrollTo().performClick()
        selectExternalDownloadChild(name)
        waitFor("review_external_status")
        val grant = persistedGrants().single()
        assertTrue(grant.first.toString().contains(name) && grant.second && grant.third)
        assertTrue(keystore().containsAlias("mynest.review-external.wrap.v1"))
        assertFalse(keystore().containsAlias("mynest.scheduled-backup.wrap.v1"))
        verifyExternalQueued()
        return name
    }

    private fun exerciseExternalTreeAfterRestart(name: String) {
        waitFor("review_external_status")
        verifyExternalQueued()
        compose.onNodeWithTag("review_external_run").performScrollTo().performClick()
        waitFor("review_external_restore")
        val target = "/sdcard/Download/$name"
        val file = shell("ls -1 $target")
        assertTrue(file.matches(Regex("MyNest-review-sample-[a-f0-9-]{36}\\.mynest")))
        assertTrue(shell("stat -c %s $target/$file").toLong() > 0L)
        compose.onNodeWithTag("review_external_restore").performScrollTo().performClick()
        compose.waitUntil(30_000L) {
            compose.onAllNodesWithTag("review_external_result")
                .filter(hasText(context.getString(R.string.sec_restore_done))).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("review_external_stop").performScrollTo().performClick()
        waitFor("review_external_begin")
        assertTrue(persistedGrants().isEmpty())
        assertFalse(keystore().containsAlias("mynest.review-external.wrap.v1"))
        assertFalse(keystore().containsAlias("mynest.scheduled-backup.wrap.v1"))
        assertEquals("", shell("ls -A $target"))
        shell("rmdir $target")
    }

    private fun verifyExternalQueued() {
        val manager = WorkManager.getInstance(context)
        compose.waitUntil(15_000L) {
            manager.getWorkInfosForUniqueWork(ReviewExternalSchedule.PERIODIC).get(5, TimeUnit.SECONDS)
                .any { it.state == WorkInfo.State.ENQUEUED }
        }
    }

    private fun keystore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun shell(command: String): String {
        val fd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(fd).bufferedReader().use { it.readText().trim() }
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
        val external = DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents",
            "primary:Download/MyNest-Review-0123456789abcdef0123456789abcdef")
        val externalError = runCatching { store.configure(external, 1, "sample-verification".toCharArray()) }.exceptionOrNull()
        assertTrue(externalError is IllegalArgumentException)
        assertEquals("Reviewer sample folder is not a production backup destination", externalError?.message)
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
