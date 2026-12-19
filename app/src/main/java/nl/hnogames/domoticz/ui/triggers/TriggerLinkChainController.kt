package nl.hnogames.domoticz.ui.triggers

import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.dialog.ChoiceDialogFragment
import nl.hnogames.domoticz.ui.dialog.DevicePickerSingleFragment
import nl.hnogames.domoticz.ui.dialog.TextInputDialogFragment

/**
 * Runs the device link chain of [TriggerLinkChain] with the dialogs: device picker, then a level choice for a selector, then a
 * password input for a protected device. Nothing is written here: [onLinked] gets the finished [LinkResult]. The chain state
 * is kept by [save] and [restore] (call them from the fragment's `onSaveInstanceState` and `onCreate`), so a rotation or process
 * death in the middle of a chain continues where it was. The dialogs are shown in the child fragment manager of [fragment].
 * [prefix] keeps the dialog tags and result keys of two controllers on one fragment apart. Create it in `onCreate`.
 */
class TriggerLinkChainController(
    private val fragment: Fragment,
    private val prefix: String,
    private val onLinked: (LinkResult) -> Unit,
) {
    private var state = LinkChainState()
    private val pickKey = "$prefix:pick"
    private val passwordKey = "$prefix:password"
    private val levelTag = "$prefix:level"

    init {
        val fm = fragment.childFragmentManager
        DevicePickerSingleFragment.listen(fm, fragment, pickKey) { picked -> handle(TriggerLinkChain.picked(state, picked)) }
        ChoiceDialogFragment.listen(fm, fragment) { tag, indices ->
            if (tag == levelTag && indices.isNotEmpty()) handle(TriggerLinkChain.levelChosen(state, indices[0]))
        }
        TextInputDialogFragment.listen(fm, fragment, passwordKey) { text -> handle(TriggerLinkChain.passwordEntered(state, text)) }
    }

    /** True while a chain waits for the user. */
    val active: Boolean get() = state.step != LinkStep.IDLE

    /**
     * Starts a chain for [target] with the devices of the server [serverId] / [serverName] (both null: the active server).
     * [voice]: the target is a voice trigger, so the picker leaves out locks, security and protected devices.
     */
    fun start(target: String?, serverId: String?, serverName: String?, voice: Boolean = false) {
        state = TriggerLinkChain.start(target)
        DevicePickerSingleFragment.show(fragment.childFragmentManager, pickKey, pickKey, serverId, serverName, voice)
    }

    fun save(out: Bundle) {
        out.putBundle(KEY_STATE, bundleOf(*state.toMap().map { it.key to it.value }.toTypedArray()))
    }

    fun restore(saved: Bundle?) {
        val b = saved?.getBundle(KEY_STATE) ?: return
        state = LinkChainState.fromMap(b.keySet().associateWith { read(b, it) })
    }

    @Suppress("DEPRECATION")
    private fun read(b: Bundle, key: String): Any? = b.get(key)

    private fun handle(step: TriggerLinkChain.Step) {
        when (step) {
            is TriggerLinkChain.Step.Ignored -> Unit
            is TriggerLinkChain.Step.Continue -> {
                state = step.state
                showCurrent()
            }
            is TriggerLinkChain.Step.Done -> {
                state = TriggerLinkChain.cancel()
                onLinked(step.result)
            }
        }
    }

    private fun showCurrent() {
        val fm = fragment.childFragmentManager
        val ctx = fragment.requireContext()
        when (state.step) {
            LinkStep.PICK_LEVEL ->
                ChoiceDialogFragment.show(fm, levelTag, ctx.getString(R.string.selector_value), state.levelNames, IntArray(0), false)
            LinkStep.PICK_PASSWORD ->
                TextInputDialogFragment.show(
                    fm, "$prefix:password_dialog", passwordKey, ctx.getString(R.string.trigger_password_title),
                    ctx.getString(R.string.trigger_password_message), ctx.getString(R.string.trigger_password_title), null,
                    password = true, requireNonBlank = true,
                )
            else -> Unit
        }
    }

    private companion object {
        const val KEY_STATE = "link_chain_state"
    }
}
