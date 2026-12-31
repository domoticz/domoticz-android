package nl.hnogames.domoticz.ui.connection

/**
 * Whether Domoticz can be reached, from the outcomes of the requests the app makes anyway and from the network of the
 * phone. Nothing is asked of the server for this.
 */
data class ConnectionState(
    val phase: Phase = Phase.OK,
    /** Requests without an answer since the last answer. */
    val failures: Int = 0,
    /** Wall-clock time of the last answer in this process, null before the first. */
    val lastAnswer: Long? = null,
    val online: Boolean = true,
) {
    enum class Phase { OK, NO_NETWORK, UNREACHABLE, RECONNECTING }

    /** Any answer of the server, also an error or a refusal. */
    fun answered(time: Long) = copy(phase = Phase.OK, failures = 0, lastAnswer = time)

    fun noAnswer(): ConnectionState {
        val count = failures + 1
        val next = when (phase) {
            Phase.OK -> if (count >= FAILURES) Phase.UNREACHABLE else Phase.OK
            Phase.RECONNECTING -> gone()
            else -> phase
        }
        return copy(phase = next, failures = count)
    }

    /** A list stayed on screen as its request got no answer: the bar has to say so at once. */
    fun unreached(): ConnectionState =
        if (phase == Phase.NO_NETWORK) this else copy(phase = gone(), failures = maxOf(failures, FAILURES))

    /** A network without internet counts too: the server can be in it. */
    fun network(available: Boolean): ConnectionState = when {
        !available -> copy(phase = Phase.NO_NETWORK, online = false)
        phase == Phase.OK -> copy(online = true)
        else -> copy(phase = Phase.RECONNECTING, online = true)
    }

    fun retry(): ConnectionState = if (phase == Phase.OK) this else copy(phase = Phase.RECONNECTING)

    /** A new try which led to no request, or to one which never ended. */
    fun gaveUp(): ConnectionState = if (phase == Phase.RECONNECTING) copy(phase = gone()) else this

    /** Another server: nothing which is known is about it. */
    fun otherServer() = ConnectionState(phase = if (online) Phase.OK else Phase.NO_NETWORK, online = online)

    private fun gone() = if (online) Phase.UNREACHABLE else Phase.NO_NETWORK

    companion object {
        const val FAILURES = 2
    }
}
