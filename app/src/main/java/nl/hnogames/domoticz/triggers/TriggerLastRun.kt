package nl.hnogames.domoticz.triggers

/** The last time a trigger entry ran: when, what set it off, and what came of it. Never holds a password. */
data class TriggerLastRun(val epochMs: Long, val event: TriggerEvent, val outcome: TriggerOutcome)
