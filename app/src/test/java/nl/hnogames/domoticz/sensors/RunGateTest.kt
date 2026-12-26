package nl.hnogames.domoticz.sensors

import org.junit.Assert.assertEquals
import org.junit.Test

class RunGateTest {
    private val gate = RunGate()
    private var runs = 0
    private val again = ArrayList<Boolean>()

    private fun run(force: Boolean, during: () -> Unit = {}) =
        gate.run(force, { runs++; during() }, { again += it })

    @Test
    fun aRunAskedForDuringAnotherIsAskedForAgainAfterIt() {
        run(false) {
            run(true)
            run(false)
            assertEquals(emptyList<Boolean>(), again)
        }
        assertEquals(1, runs)
        assertEquals(listOf(true), again)
        run(false)
        assertEquals(2, runs)
        assertEquals(listOf(true), again)
    }

    @Test
    fun aRunWhichFailsStillLetsTheNextOneIn() {
        try {
            run(false) { run(false); error("broken") }
        } catch (e: IllegalStateException) {
            // as meant
        }
        run(false)
        assertEquals(2, runs)
        assertEquals(listOf(false), again)
    }
}
