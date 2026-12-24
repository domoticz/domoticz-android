package nl.hnogames.domoticz.service

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** One alarm at a time, stopped after its duration. The caller synchronizes. */
class AlarmTimer(
    private val post: (Runnable, Long) -> Unit,
    private val remove: (Runnable) -> Unit,
) {
    private var pending: Runnable? = null

    /**
     * Does nothing while an alarm is sounding, so it neither overlaps nor gets longer. Otherwise [play]s, and
     * [stop]s after [seconds]; 0 or less sounds until the ringtone ends or the user stops it.
     */
    fun start(seconds: Int, sounding: Boolean, play: Runnable, stop: Runnable) {
        if (sounding) return
        cancel()
        play.run()
        if (seconds <= 0) return
        val task = Runnable {
            pending = null
            stop.run()
        }
        pending = task
        post(task, seconds * 1000L)
    }

    fun cancel() {
        pending?.let(remove)
        pending = null
    }
}

/**
 * Lets a background callback, and so the process, wait for an alarm that only a timer stops: a cached or frozen
 * process would run the timer late.
 */
class AlarmHold {
    private var latch: CountDownLatch? = null

    /** Call before the alarm can start, so that [settled] is never missed. */
    @Synchronized
    fun expect(): CountDownLatch = CountDownLatch(1).also { latch = it }

    /** The alarm has stopped, or does not need this process to be stopped. */
    @Synchronized
    fun settled() {
        latch?.countDown()
        latch = null
    }

    /** Waits at most [millis] for [settled]; [stop]s the alarm when that did not come. */
    fun await(alarm: CountDownLatch, millis: Long, stop: Runnable) {
        val settled = try {
            alarm.await(millis, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
        if (!settled) stop.run()
    }
}
