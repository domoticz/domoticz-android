package nl.hnogames.domoticz.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HeldResultTest {

    private val runs = ArrayList<Pair<Int, String>>()
    private fun release(result: HeldResult, locked: Boolean) =
        result.release(locked) { code, uri -> runs.add(code to uri) }

    @Test
    fun runsOnlyWhenUnlockedAndOnlyOnce() {
        val result = HeldResult()
        result.hold(3, "content://a")
        release(result, locked = true)
        assertEquals(emptyList<Pair<Int, String>>(), runs)
        release(result, locked = false)
        release(result, locked = false)
        assertEquals(listOf(3 to "content://a"), runs)
        assertNull(result.uri)
    }

    @Test
    fun nothingHeldRunsNothing() {
        release(HeldResult(), locked = false)
        assertEquals(emptyList<Pair<Int, String>>(), runs)
    }

    @Test
    fun whatWasSavedIsRunAfterwards() {
        val before = HeldResult()
        before.hold(4, "content://b")
        release(HeldResult(before.code, before.uri), locked = false)
        assertEquals(listOf(4 to "content://b"), runs)
    }

    @Test
    fun itIsGoneBeforeItRuns() {
        val result = HeldResult(1, "content://c")
        var count = 0
        result.release(false) { _, _ ->
            count++
            result.release(false) { _, _ -> count++ }
        }
        assertEquals(1, count)
    }
}
