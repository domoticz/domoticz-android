package nl.hnogames.domoticz.triggers

import com.google.gson.Gson
import com.google.gson.JsonParser
import nl.hnogames.domoticz.containers.NFCInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class TriggerJsonTest {
    @Test
    fun entriesWithTheSameId_keepTheirOwnUnknownFields() {
        val raw = """[{"id":"04A1","name":"a"},{"id":"04A1","name":"b","later":1}]"""
        val items = (TriggerJson.parse(Gson(), raw, NFCInfo::class.java) as TriggerJson.Parsed.Ok).items
        val saved = JsonParser.parseString(TriggerJson.serialize(Gson(), items, raw, TriggerKind.NFC)).asJsonArray
        assertEquals(listOf(false, true), saved.map { it.asJsonObject.has("later") })
    }

    @Test
    fun deletingOneOfTwoWithTheSameId_leavesTheOtherItsUnknownFields() {
        val raw = """[{"id":"04A1","name":"a"},{"id":"04A1","name":"b","later":1}]"""
        val items = (TriggerJson.parse(Gson(), raw, NFCInfo::class.java) as TriggerJson.Parsed.Ok).items
        val saved = JsonParser.parseString(TriggerJson.serialize(Gson(), items.drop(1), raw, TriggerKind.NFC)).asJsonArray
        assertEquals(1, saved.single().asJsonObject.get("later").asInt)
    }
}
