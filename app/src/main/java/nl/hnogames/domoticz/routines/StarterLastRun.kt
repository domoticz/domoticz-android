package nl.hnogames.domoticz.routines

/** The last time a trigger entry ran: when, what set it off, and what came of it. Never holds a password. */
data class StarterLastRun(val epochMs: Long, val event: StarterEvent, val outcome: RunOutcome)
