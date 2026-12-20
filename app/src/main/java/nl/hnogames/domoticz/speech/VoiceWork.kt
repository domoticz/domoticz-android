package nl.hnogames.domoticz.speech

import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/** The one background thread and the main handler that voice work shares. */
object VoiceWork {
    val executor: Executor = Executors.newSingleThreadExecutor()
    val main: Handler = Handler(Looper.getMainLooper())
}
