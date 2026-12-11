package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.ui.device.DeviceKey
import nl.hnogames.domoticz.ui.device.DeviceUiModel

/**
 * Tells the open detail sheet when the model of its device changes. A page owns one instance for its lifetime and
 * attaches it to each adapter it creates; the adapter reports every change of a model. Main thread only. Pure, so it
 * is tested on the JVM.
 */
class DetailObservers {
    /** Cancels an observer; calling it again does nothing. */
    class Subscription internal constructor(private val onCancel: () -> Unit) {
        private var active = true

        fun cancel() {
            if (!active) return
            active = false
            onCancel()
        }
    }

    private class Entry(val key: DeviceKey, val observer: (DetailLookup) -> Unit)

    private val entries = ArrayList<Entry>()

    /** False until the first data arrives (and again after [reset]): lookups answer [DetailLookup.Loading]. */
    var hasData: Boolean = false
        private set

    /** The lookup for [model] (null when the device is not in the data): loading until the first data. */
    fun lookup(model: DeviceUiModel?): DetailLookup = when {
        !hasData -> DetailLookup.Loading
        model == null -> DetailLookup.Missing
        else -> DetailLookup.Found(model)
    }

    /** Observes [key] only; [observer] is not called now, the caller asks the host for the current state first. */
    fun observe(key: DeviceKey, observer: (DetailLookup) -> Unit): Subscription {
        val entry = Entry(key, observer)
        entries.add(entry)
        return Subscription { entries.remove(entry) }
    }

    /** The model of [key] changed (null: it is gone). Only the observers of [key] hear it. */
    fun notifyChanged(key: DeviceKey, model: DeviceUiModel?) {
        val lookup = lookup(model)
        // a copy: an observer may cancel itself or another while it is called
        for (e in entries.toList()) if (e.key == key && e in entries) e.observer(lookup)
    }

    /** The whole list was replaced: every observer hears its key, [DetailLookup.Missing] when the key is not in [models]. */
    fun setData(models: Map<DeviceKey, DeviceUiModel>) {
        hasData = true
        for (e in entries.toList()) if (e in entries) e.observer(lookup(models[e.key]))
    }

    /** The page has no data any more (its view was destroyed): every observer hears [DetailLookup.Loading]. */
    fun reset() {
        hasData = false
        for (e in entries.toList()) if (e in entries) e.observer(DetailLookup.Loading)
    }
}
