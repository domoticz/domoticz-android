package nl.hnogames.domoticz.speech

/**
 * The bookkeeping of [VoiceCatalogLoader], free of Android so it can be tested. Disk reads and server fetches have
 * separate counters: starting a fetch must not void a disk read that began at the same time; only [invalidate] voids both.
 */
internal class VoiceLoadState {
    private var epoch = 0
    private var fetchGeneration = 0
    private var inFlight: String? = null
    private var deadline = 0L

    /** Ticket for a disk read that starts now. */
    fun diskTicket(): Int = epoch

    fun diskValid(ticket: Int): Boolean = ticket == epoch

    /** True when no fetch of [id] is running, or the running one is past its deadline and presumed lost. */
    fun needsFetch(id: String, now: Long): Boolean = inFlight != id || now >= deadline

    /** Starts a fetch of [id]; the result of any earlier fetch is void from now on. */
    fun beginFetch(id: String, now: Long): Int {
        inFlight = id
        deadline = now + FETCH_TIMEOUT_MS
        return ++fetchGeneration
    }

    /** True when the fetch of [gen] is still the current one. */
    fun fetchValid(gen: Int): Boolean = gen == fetchGeneration

    /** True (and the fetch is over) when [gen] is current and running for [id]. */
    fun failFetch(gen: Int, id: String): Boolean {
        if (!fetchValid(gen) || inFlight != id) return false
        inFlight = null
        return true
    }

    /** True (and the fetch is over) when [gen] is current. */
    fun finishFetch(gen: Int): Boolean {
        if (!fetchValid(gen)) return false
        inFlight = null
        return true
    }

    private val kept = HashMap<String, VoiceCatalog>()

    /** Keeps [catalog], whose rooms were read from its server or its disk copy, for when the rooms cannot be read; [invalidate] does not drop it. */
    fun keep(catalog: VoiceCatalog) {
        val id = catalog.serverId ?: return
        val old = kept[id]
        if (old == null || catalog.loadedAt >= old.loadedAt) kept[id] = catalog
    }

    /** The last kept catalog of [id]; null when its rooms were never read. */
    fun kept(id: String): VoiceCatalog? = kept[id]

    fun invalidate() {
        epoch++
        fetchGeneration++
        inFlight = null
    }

    private var owner: String? = null

    /** Nothing of before may be used, saved or shown: another user's names are in it. */
    fun forget() {
        invalidate()
        kept.clear()
        owner = null
    }

    /** True when everything was dropped because [key], the catalog's key per user and server, is not that of before. */
    fun own(key: String): Boolean {
        if (key == owner) return false
        forget()
        owner = key
        return true
    }

    companion object {
        const val FETCH_TIMEOUT_MS = 30_000L

        /** The catalog memory holds after a disk result [disk]: never replaces a newer one of the same server. */
        fun mergeDisk(memory: VoiceCatalog?, disk: VoiceCatalog, id: String): VoiceCatalog =
            if (memory == null || memory.serverId != id || disk.loadedAt > memory.loadedAt) disk else memory
    }
}
