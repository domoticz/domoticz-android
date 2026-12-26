package nl.hnogames.domoticz.service

import java.util.concurrent.atomic.AtomicBoolean

/** One tap on a device control: the list first where there is none yet, and exactly one answer. No Android in here. */
object DeviceControlTap {
    fun interface Answer {
        fun done(ok: Boolean)
    }

    fun interface Loaded<L> {
        /** [list] null: it could not be read. */
        fun done(list: L?)
    }

    fun interface Load<L> {
        fun load(loaded: Loaded<L>)
    }

    fun interface Find<L, D> {
        fun find(list: L): D?
    }

    fun interface Send<D> {
        /** False when nothing is sent; else [answer] tells how it went. */
        fun send(device: D, answer: Answer): Boolean
    }

    @JvmStatic
    fun <L : Any, D : Any> run(known: L?, load: Load<L>, find: Find<L, D>, send: Send<D>, answer: Answer) {
        val answered = AtomicBoolean()
        val once = Answer { if (answered.compareAndSet(false, true)) answer.done(it) }
        fun tap(list: L?) {
            try {
                val device = list?.let { find.find(it) }
                if (device == null || !send.send(device, once)) once.done(false)
            } catch (e: RuntimeException) {
                once.done(false)
            }
        }
        if (known != null) return tap(known)
        try {
            load.load { tap(it) }
        } catch (e: RuntimeException) {
            once.done(false)
        }
    }
}
