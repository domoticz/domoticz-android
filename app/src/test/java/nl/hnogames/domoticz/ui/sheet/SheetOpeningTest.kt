package nl.hnogames.domoticz.ui.sheet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SheetOpeningTest {
    @Test
    fun aSheetOpensFully() {
        assertTrue(SheetOpening.expanded(halfInPortrait = false, widthDp = 400, heightDp = 800))
        assertTrue(SheetOpening.expanded(halfInPortrait = false, widthDp = 1280, heightDp = 800))
    }

    @Test
    fun aHalfSheetStaysHalfOnlyInATallWindow() {
        assertFalse(SheetOpening.expanded(halfInPortrait = true, widthDp = 400, heightDp = 800))
        assertFalse(SheetOpening.expanded(halfInPortrait = true, widthDp = 600, heightDp = 600))
        assertTrue(SheetOpening.expanded(halfInPortrait = true, widthDp = 800, heightDp = 400))
        assertTrue(SheetOpening.expanded(halfInPortrait = true, widthDp = 580, heightDp = 560))
        assertTrue(SheetOpening.expanded(halfInPortrait = true, widthDp = 360, heightDp = 400))
    }

    @Test
    fun everyBottomSheetIsAnAppBottomSheet() {
        val sources = File("src/main/java").walk().filter { it.extension == "kt" || it.extension == "java" }
            .associate { it.name to it.readText() }
        assertTrue(sources.size > 100)
        assertEquals(
            listOf("AppBottomSheet.kt"),
            sources.filterValues { "BottomSheetDialogFragment" in it }.keys.toList(),
        )
        // also a sheet which makes its own dialog
        val own = sources.filterValues { Regex("\\bBottomSheetDialog\\(") in it }
        assertTrue(own.isNotEmpty())
        for ((name, text) in own) assertTrue(name, "AppBottomSheet()" in text || "openSheet(dialog" in text)
    }
}
