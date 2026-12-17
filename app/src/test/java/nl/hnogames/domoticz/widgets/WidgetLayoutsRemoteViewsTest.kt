package nl.hnogames.domoticz.widgets

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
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
            if (a.nodeValue.startsWith("?attr") || a.nodeValue.startsWith("?android:attr")) {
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

    @Test
    fun theRemoteViewsLayoutsAreFound() {
        val names = remoteLayouts().map { it.name }
        assertTrue(names.toString(), names.containsAll(listOf("widget_square.xml", "widget_tall.xml", "widget_preview.xml")))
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

    private fun layoutText(bucket: WidgetBucket) = File(layoutDir(), "widget_${bucket.name.lowercase()}.xml").readText()

    @Test
    fun everyBucketLayoutHasTheViewItsNoticeModeNeeds() {
        for (bucket in WidgetBucket.values()) {
            val text = layoutText(bucket)
            val needed = if (WidgetLayoutSpec.spec(bucket, WidgetButtonKind.ON_OFF, false).notice == WidgetNoticeMode.DOT) {
                "@+id/widget_notice_dot"
            } else "@+id/widget_notice"
            assertTrue("${bucket.name} has no $needed", text.contains("android:id=\"$needed\""))
        }
    }

    @Test
    fun theNoticeLineIsOneLineWhereHeightIsShort() {
        for (bucket in listOf(WidgetBucket.SQUARE, WidgetBucket.TALL, WidgetBucket.PANEL, WidgetBucket.LARGE)) {
            val text = layoutText(bucket)
            val notice = text.substring(text.indexOf("@+id/widget_notice\""))
            val tag = notice.substring(0, notice.indexOf("/>"))
            assertTrue("${bucket.name} notice: $tag", tag.contains("android:maxLines=\"1\""))
        }
    }

    @Test
    fun theWideExtrasHaveAMaxWidthSoTheTitleKeepsItsColumn() {
        val text = layoutText(WidgetBucket.WIDE)
        val extras = text.substring(text.indexOf("@+id/widget_extra_info\""))
        val tag = extras.substring(0, extras.indexOf("/>"))
        assertTrue(tag, tag.contains("android:maxWidth="))
        assertTrue(tag, tag.contains("android:maxLines=\"1\""))
    }
}
