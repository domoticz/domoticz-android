package nl.hnogames.domoticz.triggers.routine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SensorValuesTest {
    private val units = SensorValues.Units("F", "km/h")

    private fun read(json: String, field: String) = SensorValues.value(JSONObject(json), field, units)

    private fun value(number: Double, unit: String) = SensorValues.Value(number, unit)

    @Test fun numbersAndPlainStringsAreInTheServersUnit() {
        assertEquals(value(-4.5, "°F"), read("""{"Temp":-4.5}""", "Temp"))
        assertEquals(value(10.5, "°F"), read("""{"DewPoint":"10.50"}""", "DewPoint"))
        assertEquals(value(3.0, "km/h"), read("""{"Speed":"3.0"}""", "Speed"))
        assertEquals(value(50.0, "%"), read("""{"Humidity":50}""", "Humidity"))
    }

    @Test fun anythingButAPlainNumberIsNoValue() {
        for (text in listOf("", "15,5", " 15", "15 C", "1e3", "NaN", "Infinity", "1;2", ".5", "+3")) {
            assertNull(text, read("""{"SetPoint":"$text"}""", "SetPoint"))
        }
        assertNull(read("""{"Temp":true}""", "Temp"))
        assertNull(read("{}", "Temp"))
    }

    @Test fun countersNeedTheirUnit() {
        assertEquals(value(248.0, "Watt"), read("""{"Usage":"248 Watt"}""", "Usage"))
        assertEquals(value(-0.0, "kWh"), read("""{"CounterToday":"-0.000 kWh"}""", "CounterToday"))
        assertEquals(value(0.0, "Liter"), read("""{"CounterToday":"0 Liter"}""", "CounterToday"))
        assertNull(read("""{"Usage":"248"}""", "Usage"))
        assertNull(read("""{"Usage":"248 kWh"}""", "Usage"))
        assertNull(read("""{"CounterToday":"1;2 kWh"}""", "CounterToday"))
    }

    @Test fun freeTextCountsOnlyForKnownKindsWithTheirSuffix() {
        assertEquals(value(66.05, "%"), read("""{"SubType":"Percentage","Data":"66.05%"}""", "Data"))
        assertEquals(value(189.58, "MB"), read("""{"SubType":"Custom Sensor","SensorUnit":"MB","Data":"189.58 MB"}""", "Data"))
        assertEquals(value(1.7, "Bar"), read("""{"SubType":"Pressure","Data":"1.7 Bar"}""", "Data"))
        assertNull(read("""{"SubType":"Custom Sensor","SensorUnit":"GB","Data":"189.58 MB"}""", "Data"))
        assertNull(read("""{"SubType":"Custom Sensor","Data":"189.58"}""", "Data"))
        assertNull(read("""{"SubType":"Electric","Data":"1;2;3"}""", "Data"))
        assertNull(read("""{"SubType":"Text","Data":"12"}""", "Data"))
    }

    @Test fun fieldsAreTheOnesWithANumber() {
        val row = JSONObject("""{"Temp":20.5,"Humidity":40,"DewPoint":"6.40","Data":"20.5 C, 40 %","SubType":"THGN122"}""")
        assertEquals(listOf("Temp", "Humidity", "DewPoint"), SensorValues.fields(row, units))
    }
}
