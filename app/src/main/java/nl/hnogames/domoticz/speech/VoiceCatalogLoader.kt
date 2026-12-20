package nl.hnogames.domoticz.speech

import android.content.Context
import nl.hnogames.domoticz.ui.device.DeviceUiMapper
import nl.hnogames.domoticz.ui.device.MapperConfig
import nl.hnogames.domoticz.utils.SerializableManager
import nl.hnogames.domoticz.widgets.WidgetDomoticz
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.SceneInfo
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver
import nl.hnogames.domoticzapi.Interfaces.ScenesReceiver
import nl.hnogames.domoticzapi.Utils.ServerUtil

/**
 * The catalog of the active server for voice: in memory, then from disk, refreshed from the server with read-only
 * requests. All state is touched on the main thread only. A caller holds a [Wait] and nothing else, so the loader never
 * keeps a view model or a screen alive: [Wait.cancel] drops the callback.
 */
object VoiceCatalogLoader {
    internal class Waiter(val serverId: String, val onReady: (VoiceCatalog?) -> Unit) {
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

    private var memory: VoiceCatalog? = null
    private var generation = 0
    private var inFlight: String? = null
    private val waiters = mutableListOf<Waiter>()

    /**
     * Calls [onReady] once, on the main thread: with a fresh catalog at once, else with the fresh one when it arrives, else
     * after [maxWaitMs] with the stale one of this server or null.
     */
    fun get(context: Context, maxWaitMs: Long = 3_000, onReady: (VoiceCatalog?) -> Unit): Wait {
        val wait = Wait()
        val app = context.applicationContext
        val active = ServerUtil(app).activeServer
        val id = active?.serverUniqueId
        if (active == null || id == null) {
            onReady(null)
            return wait
        }
        val now = System.currentTimeMillis()
        if (VoiceCatalogDisk.freshness(memory, id, now) == VoiceFreshness.FRESH) {
            onReady(memory)
            return wait
        }
        val waiter = Waiter(id, onReady)
        val timeout = Runnable { deliver(waiter, staleFor(id)) }
        waiter.timeout = timeout
        wait.waiter = waiter
        waiters.add(waiter)
        VoiceWork.main.postDelayed(timeout, maxWaitMs)

        val f = VoiceCatalogDisk.freshness(memory, id, now)
        if (f == VoiceFreshness.NONE || f == VoiceFreshness.WRONG_SERVER) readDisk(app, id)
        if (inFlight != id) fetch(app, id)
        return wait
    }

    fun prefetch(context: Context) {
        get(context) { }
    }

    fun invalidate() {
        generation++
        inFlight = null
        memory = null
    }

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
    private fun readDisk(app: Context, id: String) {
        val gen = generation
        try {
            SerializableManager.readSerializedObject(
                app, VoiceCatalogDisk.key(id), VoiceCatalogDisk.Disk::class.java,
                SerializableManager.JsonCacheCallback<VoiceCatalogDisk.Disk> { disk ->
                    if (gen != generation) return@JsonCacheCallback
                    val c = try {
                        VoiceCatalogDisk.fromDisk(disk, id)
                    } catch (e: Exception) {
                        null
                    } ?: return@JsonCacheCallback
                    val m = memory
                    if (m == null || m.serverId != id || c.loadedAt > m.loadedAt) memory = c
                    if (VoiceCatalogDisk.freshness(memory, id, System.currentTimeMillis()) == VoiceFreshness.FRESH) deliverAll(id, memory)
                },
            )
        } catch (e: Exception) {
            // best effort
        }
    }

    private fun fetch(app: Context, id: String) {
        val server = ServerUtil(app).activeServer ?: return
        val gen = ++generation
        inFlight = id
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

        fun joined() {
            if (failed || !devicesDone || !scenesDone) return
            val devs = devices ?: return
            val scs = scenes
            val name = server.serverName
            VoiceWork.executor.execute {
                val built = try {
                    val mapper = DeviceUiMapper(MapperConfig())
                    VoiceCatalogBuilder.build(id, name, devs, scs, { mapper.fromDevice(it).family }, System.currentTimeMillis())
                } catch (e: Exception) {
                    null
                }
                VoiceWork.main.post {
                    if (built == null) {
                        failed(gen, id)
                    } else {
                        finished(app, gen, id, built, scs != null)
                    }
                }
            }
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
        } catch (e: Exception) {
            failed = true
            failed(gen, id)
        }
    }

    private fun failed(gen: Int, id: String) {
        if (gen != generation || inFlight != id) return
        inFlight = null
        deliverAll(id, staleFor(id))
    }

    private fun finished(app: Context, gen: Int, id: String, catalog: VoiceCatalog, scenesOk: Boolean) {
        if (gen != generation) return
        inFlight = null
        if (activeId(app) != id) return
        memory = catalog
        if (scenesOk) SerializableManager.saveSerializable(app, VoiceCatalogDisk.toDisk(catalog), VoiceCatalogDisk.key(id))
        deliverAll(id, catalog)
    }
}
