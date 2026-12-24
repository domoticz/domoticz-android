package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.containers.SpeechInfo
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.math.BigDecimal

/**
 * Pure: the part of the sheet's state that survives a killed process (a SavedStateHandle string). Only what the user can
 * still act on is kept; a state that is in progress (listening, sending) comes back as Idle, so that nothing is sent twice.
 * Nothing secret is stored: no passcode, and no saved command, only names and the phrase that was heard.
 */
object SpeechSaved {
    const val KEY = "speech_state"
    const val VERSION = 1
    const val MAX_HEARD = 200
    const val MAX_CHOICES = 3
    const val MAX_NAME = 200
    const val MAX_REASON = 500

    /** The most characters of a saved value ("-123.456"); a longer one (a huge exponent) is not kept. */
    const val MAX_VALUE = 40

    @JvmStatic
    fun encode(state: SpeechUiState): String? = try {
        when (state) {
            is SpeechUiState.Asking -> base("asking").apply {
                put("heard", state.heard.take(MAX_HEARD))
                put("intent", state.intent.name)
                put("sid", state.serverId ?: JSONObject.NULL)
                put("sname", state.serverName ?: JSONObject.NULL)
                val arr = JSONArray()
                for (c in state.choices.take(MAX_CHOICES))
                    arr.put(
                        JSONObject().put("k", c.key.kind.name).put("i", c.key.idx).put("n", c.name.take(MAX_NAME)).apply {
                            c.scope?.let {
                                put("scope", it.name).put("count", c.count).put("skipped", c.skipped)
                                put("members", JSONArray(c.members.take(VoiceRooms.MAX_STEPS)))
                            }
                        }
                    )
                put("choices", arr)
                state.value?.let { put("val", plain(it.number)).put("unit", it.unit.name) }
            }
            is SpeechUiState.Rejected -> base("rejected").put("name", state.name.take(MAX_NAME)).put("val", plain(state.value.number))
                .put("unit", state.value.unit.name).put("problem", state.problem.name)
            is SpeechUiState.Refused -> base("refused").put("name", state.name.take(MAX_NAME)).put("reason", state.reason.name)
            is SpeechUiState.Captured -> base("captured").put("text", state.text).put("exists", state.exists)
            is SpeechUiState.Failed -> base("failed").put("name", state.name.take(MAX_NAME)).put("action", state.action.name)
                .put("reason", state.reason.take(MAX_REASON)).apply { state.value?.let { put("value", it.take(MAX_NAME)) } }
            is SpeechUiState.NotUnderstood -> base("notunderstood").put("heard", state.heard.take(MAX_HEARD))
            else -> null
        }?.toString()
    } catch (e: JSONException) {
        null
    }

    /** Idle for null, garbage, another version or an unknown value. */
    @JvmStatic
    fun decode(saved: String?): SpeechUiState {
        if (saved.isNullOrEmpty()) return SpeechUiState.Idle
        return try {
            val o = JSONObject(saved)
            if (o.optInt("v", -1) != VERSION) return SpeechUiState.Idle
            when (o.optString("t")) {
                "asking" -> asking(o)
                "refused" -> SpeechUiState.Refused(o.getString("name").take(MAX_NAME), enumOf<VoiceRefusal>(o.getString("reason")))
                "captured" -> SpeechUiState.Captured(o.getString("text"), o.getBoolean("exists"))
                "failed" -> SpeechUiState.Failed(
                    o.getString("name").take(MAX_NAME), enumOf<SpeechAction>(o.getString("action")), o.getString("reason").take(MAX_REASON),
                    if (o.has("value")) o.getString("value").take(MAX_NAME) else null,
                )
                "rejected" -> SpeechUiState.Rejected(
                    o.getString("name").take(MAX_NAME), value(o) ?: return SpeechUiState.Idle, enumOf<VoiceValueProblem>(o.getString("problem")),
                )
                "notunderstood" -> SpeechUiState.NotUnderstood(o.getString("heard").take(MAX_HEARD), emptyList<SpeechInfo>())
                else -> SpeechUiState.Idle
            }
        } catch (e: Exception) {
            SpeechUiState.Idle
        }
    }

    private fun asking(o: JSONObject): SpeechUiState {
        val arr = o.getJSONArray("choices")
        val choices = ArrayList<VoiceChoice>()
        for (n in 0 until minOf(arr.length(), MAX_CHOICES)) {
            val c = arr.getJSONObject(n)
            val kind = enumOf<VoiceTargetKind>(c.getString("k"))
            val scope = if (kind != VoiceTargetKind.ROOM) null
            // a room without its scope could be switched wider than it was offered: dropped
            else enumValues<VoiceRoomScope>().firstOrNull { it.name == c.optString("scope") } ?: continue
            val members = c.optJSONArray("members")
            choices.add(
                VoiceChoice(
                    VoiceKey(kind, c.getInt("i")), c.getString("n").take(MAX_NAME), scope, c.optInt("count"), c.optInt("skipped"),
                    List(minOf(members?.length() ?: 0, VoiceRooms.MAX_STEPS)) { members!!.getInt(it) },
                )
            )
        }
        if (choices.isEmpty()) return SpeechUiState.Idle
        val intent = enumOf<VoiceIntent>(o.getString("intent"))
        val value = value(o)
        // a value command that lost its value cannot be sent
        if (value == null && intent != VoiceIntent.ON && intent != VoiceIntent.OFF) return SpeechUiState.Idle
        return SpeechUiState.Asking(
            o.getString("heard").take(MAX_HEARD), intent, choices,
            if (o.isNull("sid")) null else o.getString("sid"), if (o.isNull("sname")) null else o.getString("sname"), value,
        )
    }

    /** The plain text of [n]; a number that does not fit in [MAX_VALUE] characters (huge exponent) is not saved. */
    private fun plain(n: BigDecimal): String {
        if (n.scale() > MAX_VALUE || n.scale() < -MAX_VALUE || n.precision() > MAX_VALUE) throw JSONException("value too large")
        return n.toPlainString().also { if (it.length > MAX_VALUE) throw JSONException("value too large") }
    }

    /** Throws (and so decodes to Idle) for a value that is too long or has a huge exponent. */
    private fun value(o: JSONObject): VoiceValue? {
        if (!o.has("val")) return null
        val text = o.getString("val")
        require(text.length <= MAX_VALUE)
        val n = BigDecimal(text)
        require(n.scale() in -MAX_VALUE..MAX_VALUE && n.precision() <= MAX_VALUE)
        return VoiceValue(n, enumOf<VoiceUnit>(o.getString("unit")))
    }

    private fun base(type: String) = JSONObject().put("v", VERSION).put("t", type)

    private inline fun <reified E : Enum<E>> enumOf(name: String): E =
        enumValues<E>().first { it.name == name }
}
