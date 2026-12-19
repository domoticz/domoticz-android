package nl.hnogames.domoticz.utils

import android.content.Context

/**
 * Decides whether a geofence transition is a real change of the inside/outside state of a place. Registering geofences makes
 * Play Services report the current state again, so a report that equals the remembered state must not fire a trigger. Pure.
 */
object GeofenceTransitionRule {
    enum class State { INSIDE, OUTSIDE }
    enum class Transition(val state: State) { ENTER(State.INSIDE), EXIT(State.OUTSIDE) }

    /** [fire]: run the trigger. [state]: what to remember afterwards. */
    data class Decision(val fire: Boolean, val state: State)

    /** [remembered] is null when the state of the place is unknown. */
    @JvmStatic
    fun decide(remembered: State?, reported: Transition): Decision =
        Decision(fire = remembered != null && remembered != reported.state, state = reported.state)
}

/** The last known state per geofence id. */
interface GeofenceStateStore {
    fun get(id: Int): GeofenceTransitionRule.State?
    fun put(id: Int, state: GeofenceTransitionRule.State)
    fun forget(ids: Collection<Int>)

    /** Keeps only the id and the state, in a private preferences file. */
    class Prefs(context: Context) : GeofenceStateStore {
        private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

        override fun get(id: Int): GeofenceTransitionRule.State? =
            prefs.getString(id.toString(), null)?.let { s -> GeofenceTransitionRule.State.values().firstOrNull { it.name == s } }

        override fun put(id: Int, state: GeofenceTransitionRule.State) {
            prefs.edit().putString(id.toString(), state.name).apply()
        }

        override fun forget(ids: Collection<Int>) {
            if (ids.isEmpty()) return
            val e = prefs.edit()
            ids.forEach { e.remove(it.toString()) }
            e.apply()
        }
    }

    companion object {
        const val FILE = "geofence_state"
    }
}

/** What the transitions service asks for each triggering geofence: true when the trigger must run. Remembers the new state. */
class GeofenceTransitionGate(private val store: GeofenceStateStore) {
    fun shouldFire(id: Int, reported: GeofenceTransitionRule.Transition): Boolean {
        val decision = GeofenceTransitionRule.decide(store.get(id), reported)
        store.put(id, decision.state)
        return decision.fire
    }
}
