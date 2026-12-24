package nl.hnogames.domoticz.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpeechReadoutTest {
    private var said: String? = null
    private val spoken = ArrayList<String>()

    private fun readout() = SpeechReadout({ said }, { said = it })

    @Test
    fun aMessageForASpeakerThatNeverGotReadyIsReadByTheNextOne() {
        readout().offer("done")
        assertNull(said)
        val next = readout()
        next.offer("done")
        next.ready { spoken.add(it) }
        assertEquals(listOf("done"), spoken)
        assertEquals("done", said)
    }

    @Test
    fun eachMessageIsReadOnceAndOnlyTheLatestWaits() {
        val r = readout()
        r.offer("started")
        r.offer("done")
        r.ready { spoken.add(it) }
        r.offer("done")
        readout().apply { ready { spoken.add(it) } }.offer("done")
        assertEquals(listOf("done"), spoken)
    }

    @Test fun anOldAnswerIsHeardWithItsAge() {
        assertEquals("Kitchen: 21 °C. 3 days ago", answerSpoken("Kitchen: 21 °C", "3 days ago"))
        assertEquals("Kitchen: 21 °C", answerSpoken("Kitchen: 21 °C", null))
    }
}
