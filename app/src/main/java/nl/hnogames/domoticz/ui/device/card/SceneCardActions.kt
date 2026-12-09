package nl.hnogames.domoticz.ui.device.card

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceUiModel

/** Items of the overflow menu of a scene or group card, in menu order. */
enum class SceneMenuItem { INFO, LOG, TIMERS, FAVORITE }

/** Something that happened on a scene card. */
sealed interface SceneCardEvent {
    data object Body : SceneCardEvent
    data object LongPress : SceneCardEvent
    data class Control(val control: DeviceControl, val arg: Int) : SceneCardEvent
    data class Menu(val item: SceneMenuItem) : SceneCardEvent
}

/**
 * What the adapter does about an event: [Kind] maps one to one to a ScenesClickListener call.
 * [flag] is the action of [Kind.SCENE_CLICK] (true is on) and the new state of [Kind.LIKE].
 */
data class SceneCommand(val kind: Kind, val idx: Int = 0, val flag: Boolean = false) {
    enum class Kind { NONE, SCENE_CLICK, INFO, LOG, TIMERS, LIKE }

    companion object {
        val NONE = SceneCommand(Kind.NONE)
    }
}

/**
 * Routes the events of a scene or group card. Every scene action goes through `onSceneClick`, which asks for the
 * password of a protected scene itself.
 */
object SceneCardActions {
    @JvmStatic
    fun route(model: DeviceUiModel, event: SceneCardEvent, dragEnabled: Boolean): SceneCommand {
        val idx = model.key.idx
        return when (event) {
            SceneCardEvent.Body -> when (model.family) {
                DeviceFamily.SCENE -> SceneCommand(SceneCommand.Kind.SCENE_CLICK, idx, true)
                // the info dialog stands in for the detail sheet until it exists
                DeviceFamily.GROUP -> SceneCommand(SceneCommand.Kind.INFO, idx)
                else -> SceneCommand.NONE
            }
            // with drag on the card has no long-click listener and the drag keeps working
            SceneCardEvent.LongPress -> if (dragEnabled) SceneCommand.NONE else SceneCommand(SceneCommand.Kind.INFO, idx)
            is SceneCardEvent.Control -> when {
                event.control == DeviceControl.Activate && model.family == DeviceFamily.SCENE ->
                    SceneCommand(SceneCommand.Kind.SCENE_CLICK, idx, true)
                event.control == DeviceControl.OnOff && model.family == DeviceFamily.GROUP ->
                    SceneCommand(SceneCommand.Kind.SCENE_CLICK, idx, event.arg == DeviceCardCallbacks.ARG_ON)
                else -> SceneCommand.NONE
            }
            is SceneCardEvent.Menu -> when (event.item) {
                SceneMenuItem.INFO -> SceneCommand(SceneCommand.Kind.INFO, idx)
                SceneMenuItem.LOG -> SceneCommand(SceneCommand.Kind.LOG, idx)
                SceneMenuItem.TIMERS -> if (model.hasTimers) SceneCommand(SceneCommand.Kind.TIMERS, idx) else SceneCommand.NONE
                SceneMenuItem.FAVORITE -> SceneCommand(SceneCommand.Kind.LIKE, idx, !model.isFavorite)
            }
        }
    }

    /** The overflow menu of [model]: Timers only when it has timers. */
    @JvmStatic
    fun menu(model: DeviceUiModel): List<SceneMenuItem> = buildList {
        add(SceneMenuItem.INFO)
        add(SceneMenuItem.LOG)
        if (model.hasTimers) add(SceneMenuItem.TIMERS)
        add(SceneMenuItem.FAVORITE)
    }

    @JvmStatic
    @StringRes
    fun labelRes(item: SceneMenuItem, model: DeviceUiModel): Int = when (item) {
        SceneMenuItem.INFO -> R.string.details
        SceneMenuItem.LOG -> R.string.button_status_log
        SceneMenuItem.TIMERS -> R.string.timers
        SceneMenuItem.FAVORITE -> if (model.isFavorite) R.string.remove_from_dashboard else R.string.add_to_dashboard
    }

    @JvmStatic
    @DrawableRes
    fun iconRes(item: SceneMenuItem, model: DeviceUiModel): Int = when (item) {
        SceneMenuItem.INFO -> nl.hnogames.domoticzapi.R.drawable.dz_info
        SceneMenuItem.LOG -> nl.hnogames.domoticzapi.R.drawable.dz_history
        SceneMenuItem.TIMERS -> nl.hnogames.domoticzapi.R.drawable.dz_schedule
        SceneMenuItem.FAVORITE -> if (model.isFavorite) nl.hnogames.domoticzapi.R.drawable.dz_star_fill else nl.hnogames.domoticzapi.R.drawable.dz_star
    }

    /** Only the remove-from-dashboard star is tinted primary; the other icons are on-surface-variant. */
    @JvmStatic
    fun isHighlighted(item: SceneMenuItem, model: DeviceUiModel): Boolean = item == SceneMenuItem.FAVORITE && model.isFavorite
}
