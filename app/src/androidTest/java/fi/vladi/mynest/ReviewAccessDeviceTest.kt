package fi.vladi.mynest

import android.app.UiAutomation
import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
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
import java.util.UUID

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
            verifySystemTreeExport(context)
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
            compose.onNodeWithTag("review_tool_list").performScrollToNode(hasTestTag("review_backup"))
            compose.onNodeWithTag("review_backup").performClick()
            compose.onNodeWithTag("review_restart_schedule").performScrollTo().performClick()
            selectReviewSampleFolder()
            waitForTag("review_restart_status")
            // Recreate before running: the new screen restores the launch-independent config.
            scenario.recreate()
            waitForTag("free_offline_gate")
            compose.onNodeWithTag("review_workspace").assertDoesNotExist()
            compose.onNodeWithTag("mynest-about-offline").performScrollTo().performClick()
            compose.onNodeWithTag("review_open").performClick()
            compose.onNodeWithTag("review_code_input").performTextInput("MyNestReviewTestFixture2026X4")
            compose.onNodeWithTag("review_code_confirm").performClick()
            waitForTag("review_tool_list")
            compose.onNodeWithTag("review_tool_list").performScrollToNode(hasTestTag("review_backup"))
            compose.onNodeWithTag("review_backup").performClick()
            waitForTag("review_restart_status")
            compose.onNodeWithTag("review_restart_run").performScrollTo().performClick()
            waitForTag("review_restart_restore")
            compose.onNodeWithTag("review_restart_restore").performScrollTo().performClick()
            compose.waitUntil(30_000L) {
                compose.onAllNodesWithText(context.getString(R.string.sec_restore_done)).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("review_restart_stop").performScrollTo().performClick()
            waitForTag("review_restart_schedule")
            compose.onNodeWithTag("review_restart_restore").assertDoesNotExist()
            assertEquals(folderGrantsBefore, persistedGrants(context))
            assertFalse(PlayAccess.permitsScheduledBackup(context))
            compose.onNodeWithTag("review_exit").performClick()
            waitForTag("free_offline_gate")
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

    /** Opens the real API 36 DocumentsUI picker, not an injected activity result. */
    @OptIn(ExperimentalTestApi::class)
    private fun verifySystemTreeExport(context: Context) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val directory = "MyNestReview-${UUID.randomUUID()}"
        val path = "/sdcard/Download/$directory"
        val grants = persistedGrants(context)
        // UiAutomation executes a command, not shell control flow. Keep every argument
        // whitespace-free, and never rely on shell quoting, globbing, pipes, or &&.
        fun command(args: String): Pair<String, String> {
            val streams = automation.executeShellCommandRwe(args)
            streams[1].close()
            fun read(fd: ParcelFileDescriptor) =
                ParcelFileDescriptor.AutoCloseInputStream(fd).bufferedReader().use { it.readText().trim() }
            return read(streams[0]) to read(streams[2])
        }
        val exportPattern = Regex("MyNest-review-[0-9a-f-]{36}\\.mynest")
        try {
            val (_, createError) = command("mkdir $path")
            val (createdPath, listError) = command("ls -d $path")
            assertEquals("Failed to create Downloads fixture: $createError $listError", path, createdPath)
            compose.onNodeWithTag("review_schedule_folder").performScrollTo().performClick()
            // Android 16 can open to internal storage directly, where the actual
            // folder is named Download (rather than the drawer's Downloads root).
            awaitSystemPicker(automation, "internal Download or test folder") { root ->
                hasText(root, directory) || clickExact(root, "Download") || clickExact(root, "Downloads")
            }
            awaitSystemPicker(automation, "isolated Downloads subfolder") { clickExact(it, directory) }
            awaitSystemPicker(automation, "Use this folder") { clickExact(it, "Use this folder") || clickExact(it, "USE THIS FOLDER") }
            awaitSystemPicker(automation, "Allow access to selected test folder") { clickExact(it, "Allow") || clickExact(it, "ALLOW") }
            compose.waitUntil(20_000L) {
                compose.onAllNodesWithText(directory, substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(grants, persistedGrants(context))

            compose.onNode(hasSetTextAction()).performScrollTo().performTextInput("review-tree-fixture")
            compose.onNodeWithTag("review_schedule_save").performScrollTo().performClick()
            compose.onNodeWithTag("review_schedule_run").performScrollTo().performClick()
            waitForTag("review_schedule_complete")
            // Confirm the file is in the actual user-selected tree and nonempty. The worker
            // independently verifies the encrypted output through the provider before succeeding.
            val (listing, listFilesError) = command("ls -1 $path")
            val name = listing.lines().singleOrNull()
            assertTrue("Expected one sample file, got $listing $listFilesError", name != null && exportPattern.matches(name))
            val (bytes, statError) = command("stat -c %s $path/$name")
            assertTrue("Sample file is empty or inaccessible: $bytes $statError", (bytes.toLongOrNull() ?: 0L) > 0)
            assertEquals(grants, persistedGrants(context))

            compose.onNode(hasSetTextAction()).performScrollTo().performTextInput("review-tree-fixture")
            compose.onNodeWithTag("review_restore_backup").performScrollTo().performClick()
            compose.waitUntil(30_000L) {
                compose.onAllNodesWithText(context.getString(R.string.sec_restore_done)).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("review_schedule_stop").performScrollTo().performClick()
            assertEquals(grants, persistedGrants(context))
        } finally {
            // The UUID-named folder belongs only to this test. Never delete Downloads or
            // files outside this run's dedicated directory.
            command("ls -1 $path").first.lineSequence().filter(exportPattern::matches).forEach {
                command("rm -f $path/$it")
            }
            command("rmdir $path")
        }
    }

    private fun persistedGrants(context: Context) =
        context.contentResolver.persistedUriPermissions.map { Triple(it.uri, it.isReadPermission, it.isWritePermission) }.toSet()

    private fun pickerRoot(automation: UiAutomation): AccessibilityNodeInfo? =
        automation.rootInActiveWindow?.takeIf { it.packageName?.toString()?.endsWith(".documentsui") == true }

    private fun hasText(root: AccessibilityNodeInfo, label: String): Boolean =
        findExact(root, label) != null

    private fun findExact(root: AccessibilityNodeInfo, label: String): AccessibilityNodeInfo? {
        if (root.isVisibleToUser && (root.text?.toString() == label || root.contentDescription?.toString() == label)) return root
        for (i in 0 until root.childCount) {
            val child = root.getChild(i) ?: continue
            findExact(child, label)?.let { return it }
        }
        return null
    }

    private fun clickExact(root: AccessibilityNodeInfo, label: String): Boolean {
        var node = findExact(root, label)
        while (node != null) {
            if (node.isEnabled && node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            node = node.parent
        }
        return false
    }

    private fun awaitSystemPicker(automation: UiAutomation, step: String, action: (AccessibilityNodeInfo) -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 15_000
        while (SystemClock.uptimeMillis() < deadline) {
            if (pickerRoot(automation)?.let(action) == true) return
            SystemClock.sleep(120)
        }
        val root = automation.rootInActiveWindow
        val labels = root?.let(::visibleLabels).orEmpty().take(35)
        fail("DocumentsUI did not reach $step; package=${root?.packageName}; labels=$labels")
    }

    private fun visibleLabels(root: AccessibilityNodeInfo): List<String> = buildList {
        root.text?.toString()?.takeIf(String::isNotBlank)?.let(::add)
        root.contentDescription?.toString()?.takeIf(String::isNotBlank)?.let(::add)
        for (i in 0 until root.childCount) root.getChild(i)?.let { addAll(visibleLabels(it)) }
    }

    private fun waitForTag(tag: String) {
        compose.waitUntil(45_000L) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }
}
