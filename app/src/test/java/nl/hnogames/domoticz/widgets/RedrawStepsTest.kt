package nl.hnogames.domoticz.widgets

import org.junit.Assert.assertEquals
import org.junit.Test

class RedrawStepsTest {
    /** The single store thread: runs what was queued, in order, when asked. */
    private val queue = ArrayList<Runnable>()
    private val drawn = ArrayList<String>()
    private val errors = ArrayList<Exception>()
    private var finished = 0
    private var broken: Int? = null
    private var passFails = false

    private val steps = RedrawSteps(
        execute = { queue.add(it) },
        pass = {
            if (passFails) throw IllegalStateException("servers")
            val draw = { id: Int, action: WidgetGateAction ->
                if (id == broken) throw IllegalStateException("row")
                drawn.add("$id $action")
                Unit
            }
            draw
        },
        onError = { errors.add(it) }
    )

    private fun runQueued() {
        while (queue.isNotEmpty()) queue.removeAt(0).run()
    }

    private fun start(drawFirst: Boolean, vararg ids: Int = intArrayOf(1)): () -> WidgetPremiumCallback {
        var callback: WidgetPremiumCallback? = null
        steps.run(ids, drawFirst, null, { callback = it }) { finished++ }
        return { callback!! }
    }

    @Test
    fun theCacheIsDrawnBeforeTheLookupAnswers() {
        val lookup = start(true)
        runQueued()
        assertEquals(listOf("1 CACHE_ONLY"), drawn)
        assertEquals(0, finished)

        lookup().onResolved(WidgetPremium.FREE)
        runQueued()
        assertEquals(listOf("1 CACHE_ONLY", "1 UPSELL"), drawn)
        assertEquals(1, finished)
    }

    @Test
    fun withoutDrawFirstOnlyTheResolvedDraw() {
        val lookup = start(false)
        runQueued()
        assertEquals(emptyList<String>(), drawn)

        lookup().onResolved(WidgetPremium.PREMIUM)
        runQueued()
        assertEquals(listOf("1 NORMAL"), drawn)
    }

    @Test
    fun theResolvedDrawIsLastWhenTwoRedrawsOverlap() {
        val first = start(false)
        val second = start(true)
        first().onResolved(WidgetPremium.FREE)
        second().onResolved(WidgetPremium.FREE)
        runQueued()
        assertEquals("1 UPSELL", drawn.last())
        assertEquals(2, finished)
    }

    @Test
    fun aSecondAnswerIsIgnored() {
        val lookup = start(false)
        lookup().onResolved(WidgetPremium.FREE)
        lookup().onResolved(WidgetPremium.UNKNOWN)
        runQueued()
        assertEquals(listOf("1 UPSELL"), drawn)
        assertEquals(1, finished)
    }

    @Test
    fun oneBrokenWidgetDoesNotStopTheOthers() {
        broken = 2
        val lookup = start(true, 1, 2, 3)
        lookup().onResolved(WidgetPremium.PREMIUM)
        runQueued()
        assertEquals(listOf("1 CACHE_ONLY", "3 CACHE_ONLY", "1 NORMAL", "3 NORMAL"), drawn)
        assertEquals(2, errors.size)
        assertEquals(1, finished)
    }

    @Test
    fun aFailingPassStillFinishesOnce() {
        passFails = true
        val lookup = start(true)
        lookup().onResolved(WidgetPremium.PREMIUM)
        runQueued()
        assertEquals(1, finished)
    }

    @Test
    fun aLookupThatThrowsDrawsTheCacheAndFinishes() {
        steps.run(intArrayOf(1), false, null, { throw IllegalStateException("store") }) { finished++ }
        runQueued()
        assertEquals(listOf("1 CACHE_ONLY"), drawn)
        assertEquals(1, finished)
    }
}
