package nl.hnogames.domoticz.permissions

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes

/**
 * What a [Feature] needs on a given Android version.
 *
 * @property foreground permissions requested together in the system dialog
 * @property background ACCESS_BACKGROUND_LOCATION on API 29+ for features that use location while the app is closed
 * @property backgroundRequired whether the feature is unusable without [background]
 * @property requiresPrecise precise (fine) location is needed, approximate is not enough
 * @property extras permissions requested together with [foreground] but not required (e.g. notifications)
 * @property disclosure background location disclosure text (Play policy), only set if [background] is set
 */
data class PermissionSpec(
    val feature: Feature,
    val foreground: List<String>,
    val background: String?,
    val backgroundRequired: Boolean,
    val requiresPrecise: Boolean,
    val extras: List<String>,
    @DrawableRes val icon: Int,
    @StringRes val title: Int,
    @StringRes val why: Int,
    @StringRes val ifDenied: Int,
    @StringRes val disclosure: Int
) {
    /** Foreground permissions that must be granted; coarse location is optional when fine is listed too. */
    val requiredForeground: List<String>
        get() = foreground.filter { !(it == PermissionRegistry.COARSE && PermissionRegistry.FINE in foreground) }

    val needsNothing: Boolean get() = foreground.isEmpty() && background == null
}
