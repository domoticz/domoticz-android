package nl.hnogames.domoticz.ui.device.range

import androidx.lifecycle.ViewModel
import nl.hnogames.domoticz.ui.device.history.WriteOutcome
import nl.hnogames.domoticz.ui.message.UndoSlot

/** Why a save did not go through. */
sealed interface SaveError {
    /** The ranges cannot be merged into the device's `Color` (a lamp colour, unparseable or of another format); nothing was written. */
    data object CantEdit : SaveError

    /** HTTP 403 or a status ERR reply: the user is no admin. */
    data object NotAdmin : SaveError

    /** Anything else: no usable answer, another server, or the device is gone. [error] is null when there is none. */
    data class Other(val error: Exception?) : SaveError
}

/**
 * Keeps the rows of one range editor over a rotation, and runs the save: fetch the device fresh, merge the ranges into its
 * own `Color` (so other keys survive), then write. [format] says which key (or the flat array) the editor edits.
 * The sheet draws from the fields and is told by [onChange]. Main thread only; the tests use fakes for [fetch] and [writer].
 */
class RangeEditorViewModel(private val fetch: RangeFetch, private val writer: RangeWriter) : ViewModel() {
    private var editor: RangeEditorState? = null

    var idx: Int = 0
        private set
    var format: RangeFormat = RangeFormat.Flat
        private set

    /** The name of the device, for the title; kept for the case the page cannot give the device again. */
    var title: String = ""
        private set

    /** The value of the device on the bar of the preview; null when unknown. */
    var value: Double? = null
        private set

    var busy: Boolean = false
        private set

    /** The reason the last save failed, until the next change or save. */
    var error: SaveError? = null
        private set

    /** True once the server took the ranges. */
    var saved: Boolean = false
        private set

    /** Called after every change of the fields above or of the rows. Set by the sheet in onViewCreated, cleared in onDestroyView. */
    var onChange: (() -> Unit)? = null

    val started: Boolean get() = editor != null

    val rows: List<RangeRow> get() = editor?.rows.orEmpty()

    val dirty: Boolean get() = editor?.dirty == true

    /** The validation of the rows; Valid with no stops when there are none. */
    fun validation(): RangeValidation = editor?.payload() ?: RangeValidation.Valid(emptyList())

    /** Whether Save is on: valid, changed and not busy. */
    val canSave: Boolean get() = !busy && !saved && dirty && validation() is RangeValidation.Valid

    /** Starts with [initial] once; later calls (after a rotation) keep the rows. */
    fun start(idx: Int, title: String, format: RangeFormat, initial: List<RangeStop>, value: Double?) {
        if (editor != null) return
        this.idx = idx
        this.title = title
        this.format = format
        this.value = value
        editor = RangeEditorState(initial)
        changed()
    }

    fun add() = edit { it.add() }

    /** A removed row, to be put back in the draft. */
    class Removed(val index: Int, val row: RangeRow)

    val undo = UndoSlot()

    fun remove(index: Int) = edit { e ->
        e.rows.getOrNull(index)?.let { row ->
            e.remove(index)
            undo.put(Removed(index, row))
        }
    }

    /** During a save the offer is held: it is there again when the save fails. */
    fun restore(removed: Removed) {
        if (busy) undo.put(removed) else edit { it.insert(removed.index, removed.row) }
    }

    fun update(index: Int, row: RangeRow) = edit { it.update(index, row) }

    /** Removes every row. */
    fun clear() = edit { e ->
        undo.drop()
        repeat(e.rows.size) { e.remove(0) }
    }

    private fun edit(block: (RangeEditorState) -> Unit) {
        val e = editor ?: return
        if (busy || saved) return
        block(e)
        error = null
        changed()
    }

    private fun changed() {
        onChange?.invoke()
    }

    private fun finish(failure: SaveError?) {
        busy = false
        if (failure == null) {
            saved = true
            undo.drop()
        } else {
            error = failure
        }
        changed()
    }

    /** Saves the rows when [canSave]. */
    fun save() {
        if (!canSave) return
        val stops = (validation() as RangeValidation.Valid).stops
        val key = (format as? RangeFormat.Keyed)?.key
        busy = true
        error = null
        changed()
        fetch.fetch(idx) { fetched ->
            when (fetched) {
                is FetchOutcome.Failed -> finish(SaveError.Other(fetched.error))
                FetchOutcome.Missing -> finish(SaveError.Other(null))
                is FetchOutcome.Found -> {
                    val device = fetched.device
                    val merged = RangeBars.serialize(device.color, key, stops)
                    // a blank name would make setused blank the device name on the server
                    if (merged == null || device.name.isBlank()) finish(SaveError.CantEdit)
                    else writer.setRanges(idx, device.name, device.description, merged) { outcome -> finish(failureOf(outcome)) }
                }
            }
        }
    }

    /** The error for [outcome]; null for success. */
    private fun failureOf(outcome: WriteOutcome): SaveError? = when (outcome) {
        WriteOutcome.Ok -> null
        // a non-admin gets status ERR (or HTTP 403)
        is WriteOutcome.Refused -> SaveError.NotAdmin
        is WriteOutcome.Failed -> if (outcome.forbidden) SaveError.NotAdmin else SaveError.Other(outcome.error)
    }

    override fun onCleared() {
        onChange = null
    }
}
