package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.triggers.routine.SensorValues
import nl.hnogames.domoticz.ui.device.DeviceFamily
import org.json.JSONObject
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

/** What a device can be asked for, beyond its state. */
enum class VoiceQuantity { TEMPERATURE, HUMIDITY, SETPOINT, POWER, ENERGY }

/** Which device a question means. Nothing here can be sent. */
sealed class VoiceTarget {
    data class Read(val candidate: VoiceCandidate, val subject: VoiceSubject) : VoiceTarget()
    /** [more]: further devices fit than the [candidates] offered. */
    data class Choose(val candidates: List<VoiceCandidate>, val subject: VoiceSubject, val more: Boolean = false) : VoiceTarget()
    data class Refused(val name: String, val reason: VoiceRefusal) : VoiceTarget()
    object None : VoiceTarget()
}

enum class VoiceStatus { ON, OFF, OPEN, CLOSED }

/** One piece of an answer; [Text] is the server's own text. */
sealed class VoicePart {
    data class Number(val value: Double, val unit: String, val quantity: VoiceQuantity? = null) : VoicePart()
    data class State(val state: VoiceStatus) : VoicePart()
    data class Text(val text: String) : VoicePart()
}

sealed class VoiceReading {
    object Unreachable : VoiceReading()
    object Unknown : VoiceReading()

    /** [ageMinutes] is set only for a value that is old, measured in the server's own time. */
    data class Value(val parts: List<VoicePart>, val ageMinutes: Long?) : VoiceReading()
}

/** Pure: from a question and the catalog to a device, and from that device as read to what is said. */
object VoiceAnswer {
    const val MAX_CHOICES = 8
    const val OLD_MINUTES = 30L
    private const val MAX_TEXT = 100
    private val SERVER_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withResolverStyle(ResolverStyle.STRICT)

    private val STATE_FAMILIES = setOf(
        DeviceFamily.TOGGLE, DeviceFamily.PUSH, DeviceFamily.DIMMER, DeviceFamily.COLOR_LIGHT, DeviceFamily.BLINDS,
        DeviceFamily.BLINDS_PERCENT, DeviceFamily.SELECTOR, DeviceFamily.BINARY_SENSOR,
    )
    private val LEVEL_FAMILIES =
        setOf(DeviceFamily.DIMMER, DeviceFamily.COLOR_LIGHT, DeviceFamily.BLINDS_PERCENT, DeviceFamily.SELECTOR)

    /** What the [row] of a device has a field for, whether or not its value can be parsed. */
    fun quantities(row: JSONObject): List<VoiceQuantity> {
        val today = row.optString("CounterToday")
        return listOfNotNull(
            VoiceQuantity.TEMPERATURE.takeIf { row.has("Temp") },
            VoiceQuantity.HUMIDITY.takeIf { row.has("Humidity") },
            VoiceQuantity.SETPOINT.takeIf { row.has("SetPoint") },
            VoiceQuantity.POWER.takeIf { row.has("Usage") || row.optString("SubType") == "Electric" },
            VoiceQuantity.ENERGY.takeIf { today.endsWith("kWh") },
        )
    }

    private fun can(c: VoiceCandidate, subject: VoiceSubject): Boolean = when (subject) {
        VoiceSubject.TEMPERATURE -> VoiceQuantity.TEMPERATURE in c.quantities
        VoiceSubject.HUMIDITY -> VoiceQuantity.HUMIDITY in c.quantities
        VoiceSubject.SETPOINT -> VoiceQuantity.SETPOINT in c.quantities
        VoiceSubject.POWER -> VoiceQuantity.POWER in c.quantities
        VoiceSubject.ENERGY -> VoiceQuantity.ENERGY in c.quantities
        VoiceSubject.STATE -> c.family in STATE_FAMILIES
        VoiceSubject.LEVEL -> c.family in LEVEL_FAMILIES
        VoiceSubject.VALUE -> true
    }

    /** The first parse that names something wins; a scene or group has no state to read. */
    fun find(parses: List<VoiceQuestion>, catalog: VoiceCatalog, fillers: Set<String>, locale: Locale): VoiceTarget {
        val devices = catalog.candidates.filter { it.key.kind == VoiceTargetKind.DEVICE } + catalog.sensors
        val index = VoiceIndex(catalog.copy(candidates = devices), locale)
        for (q in parses) {
            val found = find(q, index, fillers)
            if (found != VoiceTarget.None) return found
        }
        return VoiceTarget.None
    }

    private fun find(q: VoiceQuestion, index: VoiceIndex, fillers: Set<String>): VoiceTarget {
        fun of(list: List<VoiceCandidate>): VoiceTarget {
            val open = list.filter { it.refused == null }
            return when (open.size) {
                0 -> list.firstOrNull()?.let { VoiceTarget.Refused(it.name, it.refused!!) } ?: VoiceTarget.None
                1 -> VoiceTarget.Read(open.first(), q.subject)
                else -> VoiceTarget.Choose(open.take(MAX_CHOICES), q.subject, open.size > MAX_CHOICES)
            }
        }
        if (q.names.all { it.isEmpty() }) return of(index.catalog.candidates.filter { it.refused == null && can(it, q.subject) })

        // a lock or protected device stays in, so that it is refused and not passed over
        val entries = index.entries.filter { it.candidate.refused != null || can(it.candidate, q.subject) }
        val ranked = q.names.flatMap { VoiceScore.rank(it, entries, fillers) }
            .sortedWith(compareByDescending<VoiceRanked> { it.score }.thenBy { if (it.candidate.refused != null) 0 else 1 })
            .distinctBy { it.candidate.key }
        // the devices that can be asked about this, of the rooms called this; only a quantity is asked of a room
        fun inRooms(): List<VoiceCandidate> {
            if (q.subject == VoiceSubject.STATE || q.subject == VoiceSubject.LEVEL || q.subject == VoiceSubject.VALUE) return emptyList()
            val rooms = index.catalog.rooms.filter { room ->
                VoiceText.aliases(room.name, index.locale).any { VoiceScore.score(q.names.first(), VoiceText.tokens(it), fillers) >= 1.0 }
            }.map { it.idx }.toSet()
            return index.catalog.candidates.filter { c -> c.rooms.any { it in rooms } && can(c, q.subject) }
        }
        val exact = ranked.filter { it.score >= 1.0 }.map { it.candidate }
        if (exact.isNotEmpty()) {
            val refused = exact.firstOrNull { it.refused != null } ?: return of(exact)
            // a lock named as its room: the room's other devices answer, the lock is never read
            val others = inRooms().filter { it.refused == null }
            return if (others.isNotEmpty()) of(others) else VoiceTarget.Refused(refused.name, refused.refused!!)
        }
        val members = inRooms()
        if (members.isNotEmpty()) return of(members)
        return when (val d = VoiceScore.decide(ranked)) {
            is VoiceDecision.Run -> VoiceTarget.Read(d.c.candidate, q.subject)
            is VoiceDecision.Ask -> of(d.choices.map { it.candidate }.filter { it.refused == null })
            is VoiceDecision.Refused -> VoiceTarget.Refused(d.c.candidate.name, d.reason)
            // "outside" for "Outside temperature": a device whose name holds every word asked for
            VoiceDecision.None -> of(
                entries.map { it.candidate }.distinctBy { it.key }.filter { c ->
                    val words = VoiceText.tokens(VoiceText.fold(c.name, index.locale))
                    q.names.first().isNotEmpty() && words.containsAll(q.names.first())
                }
            )
        }
    }

    /**
     * What the device [row] says about [subject]. A number is only one that [SensorValues] reads; anything else is shown
     * as the server wrote it. [serverTime] is the server's clock now, null when unknown.
     */
    fun read(
        row: JSONObject, units: SensorValues.Units, subject: VoiceSubject, family: DeviceFamily, levelNames: List<String>?,
        serverTime: String?,
    ): VoiceReading {
        if (row.optBoolean("HaveTimeout")) return VoiceReading.Unreachable
        val parts = parts(row, units, subject, family, levelNames)
        if (parts.isEmpty()) return VoiceReading.Unknown
        val now = time(serverTime)
        val at = time(row.optString("LastUpdate"))
        val age = if (now == null || at == null) null else Duration.between(at, now).toMinutes().takeIf { it >= OLD_MINUTES }
        return VoiceReading.Value(parts, age)
    }

    private fun time(text: String?): LocalDateTime? =
        text?.let { runCatching { LocalDateTime.parse(it, SERVER_TIME) }.getOrNull() }

    private fun text(row: JSONObject, field: String): List<VoicePart> =
        listOf(field, "Data").map { row.optString(it).trim() }.firstOrNull { it.isNotEmpty() }
            ?.let { listOf(VoicePart.Text(it.take(MAX_TEXT))) }.orEmpty()

    private fun number(row: JSONObject, units: SensorValues.Units, field: String, quantity: VoiceQuantity): VoicePart.Number? =
        SensorValues.value(row, field, units)?.let { VoicePart.Number(it.value, it.unit, quantity) }

    private fun parts(
        row: JSONObject, units: SensorValues.Units, subject: VoiceSubject, family: DeviceFamily, levelNames: List<String>?,
    ): List<VoicePart> {
        fun one(field: String, quantity: VoiceQuantity) = number(row, units, field, quantity)?.let { listOf(it) } ?: text(row, field)
        return when (subject) {
            VoiceSubject.TEMPERATURE ->
                one("Temp", VoiceQuantity.TEMPERATURE) + listOfNotNull(number(row, units, "Humidity", VoiceQuantity.HUMIDITY))
            VoiceSubject.HUMIDITY -> one("Humidity", VoiceQuantity.HUMIDITY)
            VoiceSubject.SETPOINT -> one("SetPoint", VoiceQuantity.SETPOINT)
            VoiceSubject.POWER -> number(row, units, "Usage", VoiceQuantity.POWER)?.let { listOf(it) }
                ?: number(row, units, "Data", VoiceQuantity.POWER)?.takeIf { it.unit == "Watt" }?.let { listOf(it) }
                ?: text(row, "Usage")
            VoiceSubject.ENERGY -> one("CounterToday", VoiceQuantity.ENERGY)
            VoiceSubject.STATE -> state(row, family, levelNames)
            VoiceSubject.LEVEL -> level(row, family, levelNames)
            VoiceSubject.VALUE -> {
                val quantities = quantities(row)
                when {
                    VoiceQuantity.TEMPERATURE in quantities -> parts(row, units, VoiceSubject.TEMPERATURE, family, levelNames)
                    VoiceQuantity.SETPOINT in quantities -> parts(row, units, VoiceSubject.SETPOINT, family, levelNames)
                    VoiceQuantity.POWER in quantities -> parts(row, units, VoiceSubject.POWER, family, levelNames)
                    family in STATE_FAMILIES -> state(row, family, levelNames)
                    else -> text(row, "Data")
                }
            }
        }
    }

    private fun state(row: JSONObject, family: DeviceFamily, levelNames: List<String>?): List<VoicePart> {
        val status = row.optString("Status")
        val known = VoiceStatus.values().firstOrNull { it.name.equals(status, ignoreCase = true) }
        if (known == VoiceStatus.OFF) return listOf(VoicePart.State(known))
        if (family == DeviceFamily.SELECTOR) return level(row, family, levelNames)
        return known?.let { listOf(VoicePart.State(it)) } ?: text(row, "Status")
    }

    private fun level(row: JSONObject, family: DeviceFamily, levelNames: List<String>?): List<VoicePart> {
        if (row.optString("Status").equals("Off", ignoreCase = true)) return listOf(VoicePart.State(VoiceStatus.OFF))
        // the server's own scale for this device, as the card reads it
        val level = (row.opt("LevelInt") ?: row.opt("Level")) as? Int ?: return text(row, "Status")
        if (family == DeviceFamily.SELECTOR) {
            val name = if (level % 10 == 0) levelNames?.getOrNull(level / 10) else null
            return name?.let { listOf(VoicePart.Text(it.take(MAX_TEXT))) } ?: text(row, "Status")
        }
        val max = row.optInt("MaxDimLevel").takeIf { it > 0 } ?: 100
        if (level !in 0..max) return text(row, "Status")
        return listOf(VoicePart.Number(Math.round(level * 100.0 / max).toDouble(), "%"))
    }
}
