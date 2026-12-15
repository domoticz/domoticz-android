package nl.hnogames.domoticz.ui.energy

import org.json.JSONObject

/** The getdevices fields the energy screen reads, detached from DevicesInfo. */
data class DeviceFields(
    val idx: Int,
    val type: String?,
    val subType: String?,
    val switchTypeVal: Int,
    val fields: Map<String, String?>,
)

object DeviceJson {
    fun parse(obj: JSONObject): DeviceFields {
        val fields = LinkedHashMap<String, String?>()
        for (key in obj.keys()) {
            val v = obj.opt(key)
            fields[key] = if (v == null || v == JSONObject.NULL) null else v.toString()
        }
        return DeviceFields(
            idx = fields["idx"]?.trim()?.toIntOrNull() ?: -1,
            type = fields["Type"],
            subType = fields["SubType"],
            switchTypeVal = fields["SwitchTypeVal"]?.trim()?.toIntOrNull() ?: 0,
            fields = fields,
        )
    }

    /** Parses a getdevices response ({"result":[...]}) into devices keyed by idx. */
    fun parseResult(root: JSONObject): Map<Int, DeviceFields> {
        val arr = root.optJSONArray("result") ?: return emptyMap()
        val out = LinkedHashMap<Int, DeviceFields>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val d = parse(o)
            if (d.idx > 0) out[d.idx] = d
        }
        return out
    }
}
