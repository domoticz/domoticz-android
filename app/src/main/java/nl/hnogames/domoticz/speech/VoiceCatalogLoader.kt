package nl.hnogames.domoticz.speech

import android.content.Context
import android.os.SystemClock
import nl.hnogames.domoticz.ui.device.DeviceCategory
import nl.hnogames.domoticz.ui.device.DeviceJson
import nl.hnogames.domoticz.ui.device.DeviceUiMapper
import nl.hnogames.domoticz.ui.device.MapperConfig
import nl.hnogames.domoticz.utils.ListCache
import nl.hnogames.domoticz.utils.SerializableManager
import nl.hnogames.domoticz.widgets.WidgetDomoticz
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.PlanInfo
import nl.hnogames.domoticzapi.Containers.SceneInfo
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver
import nl.hnogames.domoticzapi.Interfaces.PlansReceiver
import nl.hnogames.domoticzapi.Interfaces.ScenesReceiver
import nl.hnogames.domoticzapi.Utils.ServerUtil

/**
 * The catalog of the active server for voice: in memory, then from disk, refreshed from the server with read-only
 * requests. All state is touched on the main thread only. A caller holds a [Wait] and nothing else, so the loader never
 * keeps a view model or a screen alive: [Wait.cancel] drops the callback.
 */
object VoiceCatalogLoader {
    /** [deadline] (elapsed realtime) is when [onReady] is called at the latest; null when nobody uses what it gets. */
    internal class Waiter(val serverId: String, val deadline: Long?, val onReady: (VoiceCatalog?) -> Unit) {
        var timeout: Runnable? = null
    }

    /** A pending [get]; [cancel] drops its callback. */
    class Wait internal constructor() {
        internal var waiter: Waiter? = null

        fun cancel() {
            val w = waiter ?: return
            waiter = null
            remove(w)
        }
    }

    /** How long a [get] waits for a fresh catalog. */
    const val MAX_WAIT_MS = 3_000L

    private var memory: VoiceCatalog? = null
    private val state = VoiceLoadState()
    private val waiters = mutableListOf<Waiter>()

    /**
     * Calls [onReady] once, on the main thread: with a fresh catalog at once, else with the fresh one when it arrives, else
     * after [maxWaitMs] with the stale one of this server or null.
     */
    fun get(context: Context, maxWaitMs: Long = MAX_WAIT_MS, onReady: (VoiceCatalog?) -> Unit): Wait =
        get(context, maxWaitMs, true, onReady)

    private fun get(context: Context, maxWaitMs: Long, used: Boolean, onReady: (VoiceCatalog?) -> Unit): Wait {
        val wait = Wait()
        val app = context.applicationContext
        val active = ServerUtil(app).activeServer
        val id = active?.serverUniqueId
        if (active == null || id == null) {
            onReady(null)
            return wait
        }
        // another user of the same server, after a switch or on the other address
        val owner = ownerKey(app)
        if (state.own(owner)) memory = null
        val now = System.currentTimeMillis()
        if (VoiceCatalogDisk.freshness(memory, id, now) == VoiceFreshness.FRESH) {
            onReady(memory)
            return wait
        }
        val waiter = Waiter(id, (SystemClock.elapsedRealtime() + maxWaitMs).takeIf { used }, onReady)
        val timeout = Runnable { deliver(waiter, staleFor(id)) }
        waiter.timeout = timeout
        wait.waiter = waiter
        waiters.add(waiter)
        VoiceWork.main.postDelayed(timeout, maxWaitMs)

        val f = VoiceCatalogDisk.freshness(memory, id, now)
        if (f == VoiceFreshness.NONE || f == VoiceFreshness.WRONG_SERVER) readDisk(app, id, owner)
        if (state.needsFetch(id, now)) fetch(app, id, owner, now)
        return wait
    }

    fun prefetch(context: Context) {
        get(context, MAX_WAIT_MS, false) { }
    }

    fun invalidate() {
        state.invalidate()
        memory = null
    }

    /** After a switch of user or a new login: a running read or fetch can no longer be shown or saved. */
    @JvmStatic
    fun forget() {
        state.forget()
        memory = null
    }

    private fun ownerKey(app: Context): String = ListCache.key(app, VoiceCatalogDisk.CACHE)

    private fun staleFor(id: String): VoiceCatalog? = memory?.takeIf { it.serverId == id }

    private fun remove(w: Waiter) {
        waiters.remove(w)
        w.timeout?.let { VoiceWork.main.removeCallbacks(it) }
    }

    private fun deliver(w: Waiter, catalog: VoiceCatalog?) {
        if (!waiters.contains(w)) return
        remove(w)
        w.onReady(catalog)
    }

    private fun deliverAll(id: String, catalog: VoiceCatalog?) {
        for (w in waiters.toList()) if (w.serverId == id) deliver(w, catalog)
    }

    private fun activeId(app: Context): String? = ServerUtil(app).activeServer?.serverUniqueId

    /** Best effort: the read may never call back, and the stored form may not parse. */
    private fun readDisk(app: Context, id: String, owner: String) {
        val ticket = state.diskTicket()
        try {
            SerializableManager.readSerializedObject(
                app, owner, VoiceCatalogDisk.Disk::class.java,
                SerializableManager.JsonCacheCallback<VoiceCatalogDisk.Disk> { disk ->
                    if (!state.diskValid(ticket)) return@JsonCacheCallback
                    val c = try {
                        VoiceCatalogDisk.fromDisk(disk, id)
                    } catch (e: Exception) {
                        null
                    } ?: return@JsonCacheCallback
                    state.keep(c)
                    memory = VoiceLoadState.mergeDisk(memory, c, id)
                    if (VoiceCatalogDisk.freshness(memory, id, System.currentTimeMillis()) == VoiceFreshness.FRESH) deliverAll(id, memory)
                },
            )
        } catch (e: Exception) {
            // best effort
        }
    }

    private fun fetch(app: Context, id: String, owner: String, now: Long) {
        val server = ServerUtil(app).activeServer ?: return
        val gen = state.beginFetch(id, now)
        val domoticz = try {
            WidgetDomoticz.forServer(app, server)
        } catch (e: Exception) {
            failed(gen, id)
            return
        }
        var devices: List<DevicesInfo>? = null
        var scenes: List<SceneInfo>? = null
        var devicesDone = false
        var scenesDone = false
        var failed = false

        fun build(plans: List<PlanInfo>?) {
            if (failed) return
            val devs = devices ?: return
            val scs = scenes
            val name = server.serverName
            // on the main thread, as [state] is; plans that could not be read do not fail the catalog
            val previous = state.kept(id)
            val rooms = VoiceCatalogBuilder.rooms(plans, previous, id)
            val roomsKnown = plans != null || previous != null
            VoiceWork.executor.execute {
                val built = try {
                    val mapper = DeviceUiMapper(MapperConfig())
                    VoiceCatalogBuilder.build(id, name, devs, scs, rooms, {
                        val model = mapper.fromDevice(it)
                        VoiceCatalogFacts(
                            model.family, model.category == DeviceCategory.LIGHT,
                            VoiceAnswer.quantities(DeviceJson.parse(it.jsonObject)),
                        )
                    }, VoiceCatalogDisk.loadedAt(System.currentTimeMillis(), plans != null))
                } catch (e: Exception) {
                    null
                }
                VoiceWork.main.post {
                    if (built == null) {
                        failed(gen, id)
                    } else {
                        finished(app, gen, id, owner, built, scs != null, roomsKnown)
                    }
                }
            }
        }

        val roomsWait = VoiceRoomsWait<List<PlanInfo>>(
            { delay, task -> VoiceWork.main.postDelayed(task, delay) },
            {
                val earliest = waiters.filter { it.serverId == id }.mapNotNull { it.deadline }.minOrNull()
                VoiceRoomsWait.grace(earliest, SystemClock.elapsedRealtime())
            },
            ::build,
        )

        fun joined() {
            if (!failed && devicesDone && scenesDone) roomsWait.othersReady()
        }

        try {
            domoticz.getDevices(object : DevicesReceiver {
                override fun onReceiveDevices(mDevicesInfo: ArrayList<DevicesInfo>?) {
                    if (devicesDone) return
                    devicesDone = true
                    if (mDevicesInfo == null) {
                        failed = true
                        failed(gen, id)
                    } else {
                        devices = mDevicesInfo
                        joined()
                    }
                }

                override fun onReceiveDevice(mDevicesInfo: DevicesInfo?) {}

                override fun onError(error: Exception?) {
                    if (devicesDone) return
                    devicesDone = true
                    failed = true
                    failed(gen, id)
                }
            }, 0, null)
            domoticz.getScenes(object : ScenesReceiver {
                override fun onReceiveScenes(scenes2: ArrayList<SceneInfo>?) {
                    if (scenesDone) return
                    scenesDone = true
                    scenes = scenes2
                    joined()
                }

                override fun onReceiveScene(scene: SceneInfo?) {}

                override fun onError(error: Exception?) {
                    if (scenesDone) return
                    scenesDone = true
                    scenes = null
                    joined()
                }
            })
            // the rooms alone never fail the catalog
            roomsWait.request {
                domoticz.getPlans(object : PlansReceiver {
                    override fun OnReceivePlans(received: ArrayList<PlanInfo>?) {
                        roomsWait.answer(received)
                    }

                    override fun onError(error: Exception?) {
                        roomsWait.answer(null)
                    }
                })
            }
        } catch (e: Exception) {
            failed = true
            failed(gen, id)
        }
    }

    private fun failed(gen: Int, id: String) {
        if (!state.failFetch(gen, id)) return
        deliverAll(id, staleFor(id))
    }

    private fun finished(app: Context, gen: Int, id: String, owner: String, catalog: VoiceCatalog, scenesOk: Boolean, roomsKnown: Boolean) {
        if (!state.finishFetch(gen)) return
        if (activeId(app) != id || ownerKey(app) != owner) return
        memory = catalog
        if (roomsKnown) state.keep(catalog)
        // a catalog with rooms nobody could tell does not replace the disk copy, which may have them
        if (scenesOk && roomsKnown) SerializableManager.saveSerializable(app, VoiceCatalogDisk.toDisk(catalog), owner)
        deliverAll(id, catalog)
    }
}
