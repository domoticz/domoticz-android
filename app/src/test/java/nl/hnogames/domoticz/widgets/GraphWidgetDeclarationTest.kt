package nl.hnogames.domoticz.widgets

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/** The graph provider as the system sees it: the receiver in the manifest and its provider XML. */
class GraphWidgetDeclarationTest {
    private val ns = "http://schemas.android.com/apk/res/android"

    private fun main(): File =
        listOf(File("src/main"), File("app/src/main")).firstOrNull { it.isDirectory } ?: error("src/main not found")

    private fun parse(f: File): Element = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        .newDocumentBuilder().parse(f).documentElement

    private fun children(e: Element, tag: String): List<Element> =
        (0 until e.childNodes.length).map { e.childNodes.item(it) }.filterIsInstance<Element>().filter { it.tagName == tag }

    private fun receiver(): Element {
        val app = children(parse(File(main(), "AndroidManifest.xml")), "application").single()
        return children(app, "receiver").single { it.getAttributeNS(ns, "name") == ".widgets.GraphWidget" }
    }

    @Test fun providerClassNameMatchesTheConstant() =
        assertEquals(WidgetIds.GRAPH_PROVIDER, GraphWidget::class.java.name)

    @Test fun receiverIsExportedWithOnlyTheUpdateAction() {
        val r = receiver()
        assertEquals("true", r.getAttributeNS(ns, "exported"))
        val filters = children(r, "intent-filter")
        assertEquals(1, filters.size)
        val actions = children(filters[0], "action").map { it.getAttributeNS(ns, "name") }
        assertEquals(listOf("android.appwidget.action.APPWIDGET_UPDATE"), actions)
        val provider = children(r, "meta-data").single { it.getAttributeNS(ns, "name") == "android.appwidget.provider" }
        assertEquals("@xml/widget_graph_info", provider.getAttributeNS(ns, "resource"))
    }

    @Test fun providerInfoIsFourByTwoResizableReconfigurableOnTheHomeScreen() {
        val info = parse(File(main(), "res/xml/widget_graph_info.xml"))
        fun a(n: String) = info.getAttributeNS(ns, n)
        assertEquals("4", a("targetCellWidth"))
        assertEquals("2", a("targetCellHeight"))
        assertEquals("home_screen", a("widgetCategory"))
        assertEquals("reconfigurable", a("widgetFeatures"))
        assertEquals("horizontal|vertical", a("resizeMode"))
        assertEquals("nl.hnogames.domoticz.widgets.WidgetConfigActivity", a("configure"))
        assertEquals("@layout/widget_graph_preview", a("previewLayout"))
        assertTrue(a("minResizeWidth").isNotEmpty())
    }
}
