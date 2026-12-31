package nl.hnogames.domoticz.security

import nl.hnogames.domoticz.permissions.PermissionRequestActivity
import nl.hnogames.domoticz.service.NFCServiceActivity
import nl.hnogames.domoticz.widgets.GraphWidgetTapActivity

/** What the app lock does with a screen. A screen which is not named here is [COVERED]. */
enum class LockScope {
    /** Not counted as the app being in use, never covered, and its resume ends no trip. */
    EXEMPT,

    /** The cover itself: counted, never covered. */
    COVER,

    /** Counted, and while locked hidden behind the cover. */
    COVERED;

    companion object {
        /** They have no screen of their own, or one which shows nothing of the user's. */
        private val exempt = setOf<Class<*>>(
            NFCServiceActivity::class.java,
            GraphWidgetTapActivity::class.java,
            PermissionRequestActivity::class.java,
        )

        fun of(screen: Class<*>): LockScope = when {
            screen == LockActivity::class.java -> COVER
            screen in exempt || NotTheApp::class.java.isAssignableFrom(screen) -> EXEMPT
            else -> COVERED
        }
    }
}
