package nl.hnogames.domoticz.ui.device.card

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The horizontal drag on a card body that sets the level, as pure maths so it runs on the JVM. Feed it the touch
 * events; the view applies what comes back.
 *
 * Nothing is decided until the finger moved more than [touchSlop] in either direction; then the drag is claimed when
 * it moved at least as far sideways as vertically, and otherwise the gesture is rejected for good (it is a scroll).
 * The fraction follows the finger from the fraction at the touch down, mirrored in right-to-left layouts,
 * and is clamped to 0..1.
 */
class FillDragTracker(private val touchSlop: Float) {
    enum class Phase { IDLE, UNDECIDED, CLAIMED, REJECTED }

    /**
     * What a move did. [claimed] is true on the one move that turned the gesture into a drag; [tick] is true when
     * [fraction] crossed a 10% boundary since the last move.
     */
    data class Move(val phase: Phase, val claimed: Boolean, val fraction: Float, val tick: Boolean)

    var phase = Phase.IDLE
        private set

    private var downX = 0f
    private var downY = 0f
    private var startFraction = 0f
    private var width = 1f
    private var rtl = false
    private var lastBucket = 0

    /** The current fraction of the drag; the start fraction before it is claimed. */
    var fraction = 0f
        private set

    /** A new gesture: [startFraction] is what the card shows now, [width] the width of the card in pixels. */
    fun down(x: Float, y: Float, startFraction: Float, width: Float, rtl: Boolean) {
        downX = x
        downY = y
        this.startFraction = LevelFillMath.clamp(startFraction)
        this.width = if (width > 0f) width else 1f
        this.rtl = rtl
        fraction = this.startFraction
        lastBucket = bucket(fraction)
        phase = Phase.UNDECIDED
    }

    fun move(x: Float, y: Float): Move {
        when (phase) {
            Phase.IDLE, Phase.REJECTED -> return Move(phase, false, fraction, false)
            Phase.UNDECIDED -> {
                when (decide(abs(x - downX), abs(y - downY), touchSlop)) {
                    Decision.CLAIM -> {
                        phase = Phase.CLAIMED
                        return Move(phase, true, update(x), tickAfterUpdate())
                    }
                    Decision.RELEASE -> phase = Phase.REJECTED
                    Decision.UNDECIDED -> Unit
                }
                return Move(phase, false, fraction, false)
            }
            Phase.CLAIMED -> return Move(phase, false, update(x), tickAfterUpdate())
        }
    }

    /** The level to send when the finger lifts, on the device scale; null when the gesture was not a drag. */
    fun up(max: Int): Int? {
        val result = if (phase == Phase.CLAIMED) levelAt(fraction, max) else null
        phase = Phase.IDLE
        return result
    }

    /** The gesture was cancelled: nothing is sent, and [fraction] goes back to where it started. */
    fun cancel() {
        fraction = startFraction
        phase = Phase.IDLE
    }

    private fun update(x: Float): Float {
        val dx = if (rtl) downX - x else x - downX
        fraction = LevelFillMath.clamp(startFraction + dx / width)
        return fraction
    }

    private fun tickAfterUpdate(): Boolean {
        val b = bucket(fraction)
        val crossed = b != lastBucket
        lastBucket = b
        return crossed
    }

    /** What to do with a gesture that has moved [dx] and [dy] (absolute) from the touch down. */
    enum class Decision { UNDECIDED, CLAIM, RELEASE }

    companion object {
        /**
         * No decision while the gesture is within [slop] of the touch down (the first moves of a finger are noise and
         * the list must not get the gesture from a jitter); after that a sideways drag ([dx] at least [dy], a finger
         * friendly ratio) is claimed and anything else released to the scrolling parent.
         */
        @JvmStatic
        fun decide(dx: Float, dy: Float, slop: Float): Decision = when {
            maxOf(dx, dy) <= slop -> Decision.UNDECIDED
            dx >= dy -> Decision.CLAIM
            else -> Decision.RELEASE
        }

        /** Step of the keys and the accessibility actions, and the width of a tick, as a fraction. */
        const val STEP_FRACTION = 0.1f

        /** Dimmers send at most this level, whatever MaxDimLevel is. Deliberate, as in the old adapter. */
        const val MAX_SENT_LEVEL = 100

        /** 10% bucket of a fraction; a small epsilon keeps 0.3f in bucket 3. */
        private fun bucket(f: Float): Int = floor(f * 10f + 1e-4f).toInt()

        /** [max] is MaxDimLevel, where 0 (or less) means 100. */
        @JvmStatic
        fun effectiveMax(max: Int): Int = if (max <= 0) 100 else max

        /** round(fraction x max), capped at 100 like SwitchesAdapter.handleDimmerChange. */
        @JvmStatic
        fun levelAt(fraction: Float, max: Int): Int =
            min(MAX_SENT_LEVEL, (LevelFillMath.clamp(fraction) * effectiveMax(max)).roundToInt())

        /** +1 for a key or action that increases the level; the right arrow key increases in LTR and decreases in RTL. */
        @JvmStatic
        fun stepDirection(rightKey: Boolean, rtl: Boolean): Int = if (rightKey != rtl) 1 else -1

        /**
         * [raw] moved by one step in [direction] (+1 or -1), kept within 0..min([max], [MAX_SENT_LEVEL]): what is sent
         * is capped at [MAX_SENT_LEVEL] (the wire format of the old slider, which sent the raw level), so a step never
         * goes beyond what can be sent and the card never shows a level that was not set.
         */
        @JvmStatic
        fun stepped(raw: Int, direction: Int, max: Int): Int =
            (raw + direction * stepRaw(max)).coerceIn(0, min(MAX_SENT_LEVEL, effectiveMax(max)))

        /** One 10% step on the device scale, at least 1. */
        @JvmStatic
        fun stepRaw(max: Int): Int = maxOf(1, (effectiveMax(max) * STEP_FRACTION).roundToInt())
    }
}
