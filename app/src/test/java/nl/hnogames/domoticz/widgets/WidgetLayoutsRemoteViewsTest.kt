package nl.hnogames.domoticz.widgets

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import org.w3c.dom.Node

/** The widget layouts are inflated as RemoteViews, which only allows a fixed set of views and no theme attributes. */
class WidgetLayoutsRemoteViewsTest {
    private val allowed = setOf(
        "FrameLayout", "LinearLayout", "RelativeLayout", "GridLayout", "ImageView", "ImageButton", "TextView",
        "Button", "ProgressBar", "ViewFlipper", "AnalogClock", "TextClock", "Chronometer", "ListView", "GridView",
        "StackView", "AdapterViewFlipper", "ViewStub", "merge", "include"
    )

    private fun layoutDir(): File {
        // Gradle unit tests run in the module directory (app/); fall back to the repository root.
        val candidates = listOf(File("src/main/res/layout"), File("app/src/main/res/layout"))
        return candidates.firstOrNull { it.isDirectory } ?: error("res/layout not found from ${File(".").absolutePath}")
    }

    private fun remoteLayouts(): List<File> =
        layoutDir().listFiles { f -> f.name.startsWith("widget_") && f.name.endsWith(".xml") }!!
            .filter { !it.name.startsWith("widget_config") && it.name != "widget_device_list_item.xml" }
            .sortedBy { it.name }

    private fun walk(e: Element, file: String, problems: MutableList<String>) {
        if (e.tagName !in allowed) problems += "$file: tag <${e.tagName}> is not allowed in RemoteViews"
        val attrs = e.attributes
        for (i in 0 until attrs.length) {
            val a = attrs.item(i)
            if (a.nodeValue.startsWith("?")) {
                problems += "$file: ${a.nodeName}=${a.nodeValue} uses a theme attribute"
            }
            if (a.nodeName == "android:tint" || a.nodeName == "app:tint") {
                problems += "$file: ${a.nodeName} is not allowed"
            }
        }
        var c = e.firstChild
        while (c != null) {
            if (c.nodeType == Node.ELEMENT_NODE) walk(c as Element, file, problems)
            c = c.nextSibling
        }
    }

    private val layouts = listOf("tiny", "compact", "medium", "standard", "detailed")

    private fun layoutText(name: String) = File(layoutDir(), "widget_$name.xml").readText()

    private fun hasId(name: String, id: String) = layoutText(name).contains("android:id=\"@+id/$id\"")

    @Test
    fun theFiveLayoutsAndThePreviewAreFound() {
        val names = remoteLayouts().map { it.name }
        assertTrue(names.toString(), names.containsAll(layouts.map { "widget_$it.xml" } + "widget_preview.xml"))
    }

    @Test
    fun remoteViewsLayoutsOnlyUseAllowedViewsAndNoThemeAttributes() {
        val problems = mutableListOf<String>()
        for (f in remoteLayouts()) {
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f)
            walk(doc.documentElement, f.name, problems)
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun everyLayoutHasTheViewsTheRendererBinds() {
        for (name in layouts) {
            for (id in listOf("widget_container", "widget_icon", "widget_title", "widget_status", "widget_toggle_button")) {
                assertTrue("$name has no $id", hasId(name, id))
            }
        }
    }

    @Test
    fun theInitialLayoutSaysLoadingNotUnconfigured() {
        // shown for every widget after an app update, configured or not
        val text = layoutText("empty")
        assertTrue(text.contains("android:text=\"@string/widget_loading\""))
        assertTrue(!text.contains("@string/widget_empty_"))
    }

    @Test
    fun theLastUpdateIsOnlyInTheDetailedLayout() {
        for (name in layouts) {
            assertEquals("$name: widget_last_update", name == "detailed", hasId(name, "widget_last_update"))
        }
    }

    @Test
    fun theExtrasAreInMediumStandardAndDetailed() {
        for (name in layouts) {
            assertEquals("$name: widget_extra_info", name in listOf("medium", "standard", "detailed"), hasId(name, "widget_extra_info"))
        }
    }
}
