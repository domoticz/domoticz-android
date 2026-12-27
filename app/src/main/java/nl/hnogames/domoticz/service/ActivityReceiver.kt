package nl.hnogames.domoticz.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.SleepClassifyEvent
import com.google.android.gms.location.SleepSegmentEvent
import nl.hnogames.domoticz.sensors.ActivityRegistration
import nl.hnogames.domoticz.sensors.SensorScheduler
import nl.hnogames.domoticz.sensors.source.MovementMapping
import nl.hnogames.domoticz.sensors.source.SleepGuess
import nl.hnogames.domoticz.sensors.source.SleepSegment
import nl.hnogames.domoticz.sensors.source.Transition

/** Activity and sleep events of Play services. They are never logged. */
class ActivityReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try {
            val events = when (intent.action) {
                ActivityRegistration.ACTION_ACTIVITY -> {
                    val told = ActivityTransitionResult.extractResult(intent)?.transitionEvents.orEmpty().map {
                        Transition(
                            it.activityType,
                            it.transitionType == ActivityTransition.ACTIVITY_TRANSITION_ENTER,
                            it.elapsedRealTimeNanos,
                        )
                    }
                    MovementMapping.activityEvent(told, System.currentTimeMillis(), SystemClock.elapsedRealtimeNanos())
                }
                ActivityRegistration.ACTION_SLEEP -> {
                    val guesses = if (SleepClassifyEvent.hasEvents(intent)) {
                        SleepClassifyEvent.extractEvents(intent).map { SleepGuess(it.confidence, it.timestampMillis) }
                    } else {
                        emptyList()
                    }
                    val segments = if (SleepSegmentEvent.hasEvents(intent)) {
                        SleepSegmentEvent.extractEvents(intent).map {
                            SleepSegment(
                                it.status == SleepSegmentEvent.STATUS_SUCCESSFUL,
                                it.segmentDurationMillis, it.endTimeMillis,
                            )
                        }
                    } else {
                        emptyList()
                    }
                    MovementMapping.sleepEvents(guesses, segments)
                }
                else -> emptyMap()
            }
            if (ActivityRegistration.received(context, events)) {
                // Android may stop a process which this started before the run is queued
                val pending = goAsync()
                SensorScheduler.runNow(context) { pending.finish() }
            }
        } catch (e: Exception) {
            Log.e("ActivityReceiver", "Event failed: ${e.javaClass.simpleName}")
        }
    }
}
