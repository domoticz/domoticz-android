package nl.hnogames.domoticz.ui.device.color

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import nl.hnogames.domoticz.ui.device.card.DebounceScheduler

/** Holds the state of one colour sheet ([ColorLightController]) and the result that is waiting to be shown over a rotation. */
class ColorLightViewModel(app: Application, private val state: SavedStateHandle) : AndroidViewModel(app) {
    private val _events = MutableLiveData<ColorEvent?>()

    var controller: ColorLightController? = null
        private set

    /** True while the sheet is open (a rotation keeps it true); a result that arrives when false is shown by the page. */
    var visible = true

    /** The selected tab of a light with colour and white (true: White); null until chosen, then it survives a rebuilt process. */
    var whiteTab: Boolean?
        get() = state.get<Boolean>(KEY_WHITE)
        set(value) {
            state[KEY_WHITE] = value
        }

    val events: LiveData<ColorEvent?> = _events

    /** Creates the controller once; a second call, also after a rotation, does nothing. */
    fun start(idx: Int, protectedDevice: Boolean, levelPercent: Int, maxLevel: Int) {
        if (controller != null) return
        val brightness = state.get<Int>(KEY_BRIGHTNESS) ?: levelPercent
        controller = ColorLightController(
            protectedDevice, SystemClock::elapsedRealtime, mainScheduler, brightness, maxLevel,
            { visible }, { state[KEY_BRIGHTNESS] = it }
        ) { _events.value = it }
    }

    fun consumeEvent() {
        _events.value = null
    }

    override fun onCleared() {
        controller?.sender = null
    }

    private companion object {
        const val KEY_WHITE = "white"
        const val KEY_BRIGHTNESS = "brightness"
        val mainHandler = Handler(Looper.getMainLooper())
        val mainScheduler = object : DebounceScheduler {
            override fun schedule(delayMs: Long, task: Runnable) {
                mainHandler.postDelayed(task, delayMs)
            }

            override fun cancel(task: Runnable) {
                mainHandler.removeCallbacks(task)
            }
        }
    }
}
