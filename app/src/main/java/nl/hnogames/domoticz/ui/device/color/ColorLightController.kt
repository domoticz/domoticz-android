package nl.hnogames.domoticz.ui.device.color

import nl.hnogames.domoticz.ui.device.card.DebounceScheduler
import nl.hnogames.domoticz.ui.device.detail.LevelEditState

/** What the colour sheet shows: the result of a final command (also one that arrived while the sheet was rebuilt). */
sealed interface ColorEvent {
    /** The server took a colour; [argb] is the colour for the swatch (null: white, a temperature, or a light command). */
    data class Applied(val argb: Int?) : ColorEvent

    /** The server refused or failed a command; [brightness] is true when it was the brightness, not the colour. */
    data class Refused(val reason: String, val brightness: Boolean = false) : ColorEvent

    /** The server did not take the passcode of Set: the sheet stays open to try again. */
    data object WrongCode : ColorEvent

    /** Set was taken by the server: the sheet closes. */
    data object Committed : ColorEvent
}

/** Where the controller sends to: the sheet that is open now (it changes with a rotation). */
interface ColorSender {
    /** [brightness] is the percent chosen on the brightness slider, which a colour keeps. */
    fun send(value: ColorValue, final: Boolean, brightness: Int, outcome: ColorOutcome?)

    /** Sets the dim level [raw] (the device's own scale); the page asks for the password of a protected device. */
    fun level(raw: Int, outcome: ColorOutcome?)

    /** Asks the page for the real state of the device. */
    fun refresh()
}

/**
 * The state of one colour sheet without a view: the [ColorSession] and the outcome of each final value. It lives in the
 * ViewModel, so a rotation keeps it. Results go out as [ColorEvent]s; [isShown] says whether a sheet is there to show
 * them (a result nobody shows is reported to the page by [ColorCommands]). Pure, tested on the JVM.
 */
class ColorLightController(
    private val protectedDevice: Boolean,
    clock: () -> Long,
    scheduler: DebounceScheduler,
    initialBrightness: Int = 100,
    private val maxLevel: Int = 100,
    private val isShown: () -> Boolean = { true },
    private val onBrightness: (Int) -> Unit = {},
    deviceBrightness: Int = initialBrightness,
    initialValue: ColorValue? = null,
    private val onValue: (ColorValue?) -> Unit = {},
    private val events: (ColorEvent) -> Unit
) {
    /** The brightness chosen on the slider, percent 1..100; every colour sent carries it. */
    var brightness = initialBrightness.coerceIn(1, 100)
        private set

    /** The percent of the last level sent (or the one the device had when the sheet opened); Set sends the brightness if it differs. */
    private var levelSent = deviceBrightness.coerceIn(1, 100)

    private val level = LevelEditState(clock, scheduler) { pct -> sendLevel(pct) }.also { it.isProtected = protectedDevice }

    /** The open sheet's way to the page; null while there is no sheet (between a rotation's destroy and create). */
    var sender: ColorSender? = null

    /** The colour of the final value that waits for its answer (the swatch shows what was sent, not what came later). */
    private var pendingColor: Int? = null

    private val session = ColorSession(protectedDevice, clock, scheduler, { sender?.refresh() }, { sender != null }) { value, final ->
        val color = (value as? ColorValue.Rgb)?.argb?.takeIf { it != ColorCommands.WHITE }
        if (final) pendingColor = color
        sender?.send(value, final, brightness, if (final) colorOutcome(value) else null)
    }

    init {
        session.restore(initialValue)
    }

    fun onRgb(argb: Int) {
        session.onRgb(argb)
        if (protectedDevice) onValue(session.staged)
    }

    fun onKelvin(k: Int) {
        session.onKelvin(k)
        if (protectedDevice) onValue(session.staged)
    }

    fun release() = session.release()

    /** The value chosen last (staged on a protected device); null when nothing was chosen since the sheet opened. */
    val chosen: ColorValue? get() = session.staged

    /** A preset chip was tapped: sent as a final value at once, or only staged on a protected device. */
    fun applyPreset(value: ColorValue) {
        session.choose(value)
        if (protectedDevice) onValue(session.staged)
    }

    fun flush() {
        session.flush()
        level.dragAbandoned()
        level.teardown()
    }

    fun finish() {
        level.dragAbandoned()
        level.teardown()
        // a protected device sends nothing here, only Set does; the session drops what was staged
        session.finish()
    }

    /** What an explicit Set sends: the staged colour (null: none chosen) and the brightness, which [brightnessChanged] says to send. */
    data class Commit(val value: ColorValue?, val brightness: Int, val brightnessChanged: Boolean) {
        val isEmpty get() = value == null && !brightnessChanged
    }

    fun commit() = Commit(session.staged, brightness, brightness != levelSent)

    /**
     * True from the start of an authorised Set until its result (any result). It lives here, not in the view, so a
     * rotation while the send is in flight does not give the new Set button back.
     */
    var committing = false
        private set

    /** The Set could not even be started (the send threw): no result will come, so the mark is cleared. */
    fun abortCommit() {
        committing = false
    }

    /** Marks the Set of [commit] as in flight and returns the [setOutcome] that clears the mark on any result. */
    fun beginCommit(commit: Commit): ColorOutcome {
        committing = true
        return setOutcome(commit)
    }

    /**
     * The result of a Set: the server took everything (the sheet closes, and the page announces it), refused it (the
     * sheet shows why) or did not accept the passcode (the sheet stays open for another try).
     */
    fun setOutcome(commit: Commit): ColorOutcome = object : ColorOutcome {
        override fun onResult(ok: Boolean, reason: String): Boolean = result(ok, reason, false)

        override fun onLevelResult(ok: Boolean, reason: String): Boolean = result(ok, reason, true)

        override fun onWrongCode(): Boolean {
            committing = false
            if (!isShown()) return false
            events(ColorEvent.WrongCode)
            return true
        }

        private fun result(ok: Boolean, reason: String, level: Boolean): Boolean {
            committing = false
            if (!ok) return post(false, reason, level)
            if (commit.brightnessChanged) levelSent = commit.brightness
            if (isShown()) events(ColorEvent.Committed)
            // the page announces it: the sheet closes
            return false
        }
    }

    /** The finger is on the brightness slider. */
    fun brightnessStarted() = level.dragStarted()

    /** The brightness slider moved to [pct], by the finger or by keys or TalkBack. */
    fun brightnessMoved(pct: Int) {
        brightness = pct.coerceIn(1, 100)
        onBrightness(brightness)
        // a protected device sends nothing live, see ColorSession
        if (!protectedDevice) level.movedByUser(brightness)
    }

    /** The finger left the brightness slider: the level goes out once (a protected device sends it on dismiss). */
    fun brightnessReleased() {
        // a release that left the level where it was sent last has nothing to send
        if (protectedDevice || brightness == levelSent) level.dragAbandoned() else level.dragStopped(brightness)
    }

    private fun sendLevel(pct: Int) {
        // without a sheet the level goes nowhere: it stays pending
        val to = sender ?: return
        levelSent = pct
        to.level(ColorSendPlan.rawLevel(pct, maxLevel), levelOutcome(pct))
    }

    /** The result of the level [pct]: a failure makes the same level go out again on the next release or dismiss. */
    private fun levelOutcome(pct: Int): ColorOutcome = object : ColorOutcome {
        override fun onResult(ok: Boolean, reason: String): Boolean {
            if (!ok) {
                if (levelSent == pct) levelSent = -1
                return post(false, reason, true)
            }
            return isShown()
        }
    }

    /** Night or full light starts: what waits is dropped and no colour is pending. */
    fun startLight() {
        pendingColor = null
        session.cancelLive()
    }

    /** The result of the final colour [value]: a failure clears only that value from the session. */
    fun colorOutcome(value: ColorValue): ColorOutcome = object : ColorOutcome {
        override fun onResult(ok: Boolean, reason: String): Boolean {
            if (!ok) session.rejected(value)
            return post(ok, reason)
        }
    }

    /** The result of the night or full light: an accepted one drops the pending colour, a failed one never marks a colour refused. */
    val lightOutcome: ColorOutcome = object : ColorOutcome {
        override fun onResult(ok: Boolean, reason: String): Boolean = lightResult(ok, reason)
    }

    fun lightResult(ok: Boolean, reason: String): Boolean {
        if (ok) {
            session.reset()
            // the saved staged value goes too, or it would come back after the process was rebuilt
            if (protectedDevice) onValue(null)
        }
        return post(ok, reason)
    }

    private fun post(ok: Boolean, reason: String, brightness: Boolean = false): Boolean {
        if (!isShown()) return false
        events(if (ok) ColorEvent.Applied(pendingColor) else ColorEvent.Refused(reason, brightness))
        return true
    }
}
