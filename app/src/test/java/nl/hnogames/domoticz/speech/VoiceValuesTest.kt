package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.ui.device.detail.SetpointMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class VoiceValuesTest {
    private val w = VoiceTestWords.words
    private val u = VoiceTestWords.units

    private fun v(vararg t: String) = VoiceValues.value(t.toList(), w, u)
    private fun n(s: String) = BigDecimal(s)

    @Test fun unitsAreTheLastWord() {
        assertEquals(VoiceValue(n("40"), VoiceUnit.PERCENT), v("40", "%"))
        assertEquals(VoiceValue(n("40"), VoiceUnit.PERCENT), v("forty", "percent"))
        assertEquals(VoiceValue(n("21.5"), VoiceUnit.DEGREES), v("21.5", "°"))
        assertEquals(VoiceValue(n("21.5"), VoiceUnit.DEGREES), v("twenty", "one", "point", "five", "degrees"))
        assertEquals(VoiceValue(n("40"), VoiceUnit.NONE), v("40"))
    }

    @Test fun notAValue() {
        assertNull(v("%"))
        assertNull(v("percent", "40"))
        assertNull(v("lamp", "%"))
        assertNull(v())
    }

    @Test fun display() {
        assertEquals("40 %", VoiceValue(n("40"), VoiceUnit.PERCENT).display())
        assertEquals("21.5°", VoiceValue(n("21.5"), VoiceUnit.DEGREES).display())
        assertEquals("21°", VoiceValue(n("21.0"), VoiceUnit.DEGREES).display())
        assertEquals("-18", VoiceValue(n("-18"), VoiceUnit.NONE).display())
        assertEquals("100 %", VoiceValue(n("1E+2"), VoiceUnit.PERCENT).display())
    }

    @Test fun levelRaw() {
        assertEquals(40, VoiceValues.levelRaw(40, 100))
        assertEquals(100, VoiceValues.levelRaw(100, 100))
        assertEquals(0, VoiceValues.levelRaw(0, 100))
        assertEquals(6, VoiceValues.levelRaw(40, 15))
        assertEquals(8, VoiceValues.levelRaw(50, 15))
        assertEquals(15, VoiceValues.levelRaw(100, 15))
        // the slider is capped at 100, so 255 is the same scale as 100
        assertEquals(40, VoiceValues.levelRaw(40, 255))
        assertEquals(100, VoiceValues.levelRaw(100, 255))
        // no max known: 100
        assertEquals(40, VoiceValues.levelRaw(40, 0))
    }

    @Test fun level() {
        assertNull(VoiceValues.level(n("0")))
        assertNull(VoiceValues.level(n("100")))
        assertNull(VoiceValues.level(n("40.0")))
        assertEquals(VoiceValueProblem.LEVEL_RANGE, VoiceValues.level(n("101")))
        assertEquals(VoiceValueProblem.LEVEL_RANGE, VoiceValues.level(n("-1")))
        assertEquals(VoiceValueProblem.LEVEL_RANGE, VoiceValues.level(n("150.5")))
        assertEquals(VoiceValueProblem.LEVEL_WHOLE, VoiceValues.level(n("40.5")))
    }

    @Test fun setpointWithNegativeBounds() {
        val freezer = SetpointMath.spec(-30.0, 0.0, 1.0)
        assertNull(VoiceValues.setpoint(n("-18"), freezer))
        assertNull(VoiceValues.setpoint(n("-30"), freezer))
        assertNull(VoiceValues.setpoint(n("0"), freezer))
        assertEquals(VoiceValueProblem.SETPOINT_RANGE, VoiceValues.setpoint(n("-31"), freezer))
        assertEquals(VoiceValueProblem.SETPOINT_RANGE, VoiceValues.setpoint(n("18"), freezer))
        assertEquals(VoiceValueProblem.SETPOINT_STEP, VoiceValues.setpoint(n("-18.5"), freezer))
    }

    @Test fun setpointRangeAndStep() {
        val half = SetpointMath.spec(5.0, 30.0, 0.5)
        assertNull(VoiceValues.setpoint(n("21.5"), half))
        assertNull(VoiceValues.setpoint(n("5"), half))
        assertNull(VoiceValues.setpoint(n("30"), half))
        assertEquals(VoiceValueProblem.SETPOINT_RANGE, VoiceValues.setpoint(n("4.5"), half))
        assertEquals(VoiceValueProblem.SETPOINT_RANGE, VoiceValues.setpoint(n("30.5"), half))
        assertEquals(VoiceValueProblem.SETPOINT_STEP, VoiceValues.setpoint(n("21.3"), half))
        assertEquals(VoiceValueProblem.SETPOINT_STEP, VoiceValues.setpoint(n("21.25"), half))
        val tenth = SetpointMath.spec(15.0, 25.0, 0.1)
        assertNull(VoiceValues.setpoint(n("21.3"), tenth))
        assertEquals(VoiceValueProblem.SETPOINT_STEP, VoiceValues.setpoint(n("21.35"), tenth))
        // the last stop can be below the reported max
        val odd = SetpointMath.spec(5.0, 30.2, 0.5)
        assertEquals(VoiceValueProblem.SETPOINT_RANGE, VoiceValues.setpoint(n("30.2"), odd))
        val whole = SetpointMath.spec(5.0, 30.0, 1.0)
        assertEquals(VoiceValueProblem.SETPOINT_STEP, VoiceValues.setpoint(n("21.5"), whole))
    }

    @Test fun displayOfAHugeScaleStaysShort() {
        assertEquals(true, VoiceValue(n("1E+999999999"), VoiceUnit.NONE).display().length < 40)
        assertEquals(true, VoiceValue(n("1E-999999999"), VoiceUnit.PERCENT).display().length < 40)
    }
}
