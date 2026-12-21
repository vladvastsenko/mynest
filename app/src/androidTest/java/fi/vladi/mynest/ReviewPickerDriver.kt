package fi.vladi.mynest

import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.fail

internal fun selectReviewSampleFolder() {
    val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
    val target = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.review_picker_folder)
    fun find(node: AccessibilityNodeInfo, text: String): AccessibilityNodeInfo? {
        if (node.isVisibleToUser && (node.text?.toString()?.equals(text, ignoreCase = true) == true ||
                node.contentDescription?.toString()?.equals(text, ignoreCase = true) == true)) return node
        for (i in 0 until node.childCount) node.getChild(i)?.let { find(it, text)?.let { match -> return match } }
        return null
    }
    fun click(root: AccessibilityNodeInfo, text: String): Boolean {
        var node = find(root, text)
        while (node != null) {
            if (node.isEnabled && node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            node = node.parent
        }
        return false
    }
    fun await(action: (AccessibilityNodeInfo) -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 20_000L
        while (SystemClock.uptimeMillis() < deadline) {
            val root = automation.rootInActiveWindow
            if (root?.packageName?.toString()?.endsWith(".documentsui") == true && action(root)) return
            SystemClock.sleep(120L)
        }
        fail("Could not select and confirm MyNest review sample destination in DocumentsUI")
    }
    var openedDrawer = false
    await { root ->
        if (find(root, target) != null && click(root, "Use this folder")) return@await true
        if (!click(root, target) && !openedDrawer) openedDrawer = click(root, "Show roots") || click(root, "Open from")
        false
    }
    await { click(it, "Allow") }
}


internal fun selectExternalDownloadChild(name: String) {
    val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
    fun find(node: AccessibilityNodeInfo, text: String): AccessibilityNodeInfo? {
        if (node.isVisibleToUser && (node.text?.toString()?.equals(text, ignoreCase = true) == true ||
                node.contentDescription?.toString()?.equals(text, ignoreCase = true) == true)) return node
        for (i in 0 until node.childCount) node.getChild(i)?.let { find(it, text)?.let { match -> return match } }
        return null
    }
    fun click(root: AccessibilityNodeInfo, text: String): Boolean {
        var node = find(root, text)
        while (node != null) {
            if (node.isEnabled && node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            node = node.parent
        }
        return false
    }
    fun await(step: String, action: (AccessibilityNodeInfo) -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 20_000L
        while (SystemClock.uptimeMillis() < deadline) {
            val root = automation.rootInActiveWindow
            if (root?.packageName?.toString()?.endsWith(".documentsui") == true && action(root)) return
            SystemClock.sleep(120L)
        }
        fail("Could not reach $step of the real external destination chooser")
    }
    await("Downloads") { find(it, name) != null || click(it, "Download") || click(it, "Downloads") }
    await("unique empty child") { click(it, name) }
    await("Use this folder") { click(it, "Use this folder") }
    await("Allow") { click(it, "Allow") }
}
