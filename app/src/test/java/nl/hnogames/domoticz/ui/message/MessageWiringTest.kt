package nl.hnogames.domoticz.ui.message

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** What only a device could show otherwise. */
class MessageWiringTest {
    private fun source(path: String) = File("src/main/java/nl/hnogames/domoticz/$path").readText()

    @Test
    fun aWrongCodeOfTheAppLockIsToldInItsDialog() {
        val lock = source("MainActivity.java")
            .substringAfter("void FallbackSecurity(boolean wrongCode)").substringBefore("public void initTalkBack")
        assertTrue(lock.contains("passwordDialog.show(wrongCode ? getString(R.string.security_wrong_code) : null)"))
        assertTrue(lock.contains("FallbackSecurity(true)"))
        assertFalse(lock.contains("showSnackbar"))
        val calls = Regex("""AppMessages\.(\w+)""").findAll(lock).map { it.groupValues[1] }.toSet()
        assertEquals(setOf("unlocked"), calls)
    }

    @Test
    fun theWidgetUpsellWaitsForTheAppLock() {
        val main = source("MainActivity.java")
        val branch = main.substringAfter("intent.removeExtra(EXTRA_WIDGET_UPSELL);").substringBefore("return;")
        assertTrue(Regex("""widgetUpsellPending = true;\s+maybeShowWidgetUpsell\(\);""").containsMatchIn(branch))
        val gate = "RoutinesOpenGate.open(widgetUpsellPending, isFinishing(), isDestroyed(), mainState.getAuthPending())"
        assertTrue(main.contains(gate))
        // both ways of unlocking
        assertEquals(2, Regex("""maybeOpenRoutines\(\);\s+maybeShowWidgetUpsell\(\);""").findAll(main).count())
        assertTrue(main.contains("outState.putBoolean(STATE_UPSELL_PENDING, widgetUpsellPending)"))
        assertTrue(main.contains("savedInstanceState.getBoolean(STATE_UPSELL_PENDING, false)"))
    }

    @Test
    fun noOfferShowsOverTheAppLockAndTheTextRuleIsUsed() {
        val messages = source("ui/message/AppMessages.kt")
        val offer = messages.substringAfter("fun offer(").substringBefore("fun show(")
        assertTrue(offer.contains("if (text.isBlank() || isLocked()) return"))
        assertTrue(messages.contains("text = MessageRules.text(locked, message.fixed, text, message.generic)"))
    }

    @Test
    fun aMessageForTheNextScreenWaitsForTheLockAndIsTriedOnUnlock() {
        val messages = source("ui/message/AppMessages.kt")
        assertTrue(messages.contains("pending.take(activity, isLocked())"))
        assertTrue(Regex("""lockable = WeakReference\(activity\)\s+flush\(\)""").containsMatchIn(messages))
        // both ways of unlocking
        val main = source("MainActivity.java")
        assertEquals(2, Regex("""setAuthPending\(false\);\s+(runOnUiThread\(\(\) -> \{\s+)?AppMessages\.unlocked\(\);""")
            .findAll(main).count())
    }

    /** Another app can open the health explanation: no message may show on it, and none is lost to it. */
    @Test
    fun nothingShowsOnAScreenWhichOthersCanOpen() {
        val messages = source("ui/message/AppMessages.kt")
        // left before it counts as the screen, so the lock of the main screen still holds and held messages wait
        val resumed = messages.substringAfter("fun resumed(").substringBefore("fun paused(")
        assertTrue(Regex("""if \(activity is NotTheApp\) \{\s+aside = WeakReference\(activity\)\s+return\s+\}""")
            .containsMatchIn(resumed))
        assertTrue(resumed.indexOf("return") < resumed.indexOf("screen = WeakReference(activity)"))
        // bars and toasts both end in these two places
        val deliver = messages.substringAfter("private fun deliver(").substringBefore("internal fun spoken(")
        val held = "asideInFront()?.let { return hold("
        assertTrue(deliver.indexOf(held) in 0 until deliver.indexOf("toast("))
        val stopped = messages.substringAfter("fun stopped(activity").substringBefore("fun sheetShown(")
        assertTrue(stopped.indexOf(held) in 0 until stopped.indexOf("toast("))
        assertTrue(Regex("""if \(aside\.get\(\) === activity\) \{\s+aside\.clear\(\)""").containsMatchIn(stopped))
        // what waits lives on from when the screen is gone, and keeps its callback
        assertTrue(stopped.contains("if (!activity.isChangingConfigurations) pending.uncovered()"))
        assertTrue(Regex("""aside\.clear\(\)\s+pending\.uncovered\(\)""").containsMatchIn(resumed))
        assertTrue(deliver.contains("hold(message, it, callback)"))
        val flush = messages.substringAfter("private fun flush()").substringBefore("fun offer(")
        assertTrue(flush.contains("deliver(activity.applicationContext, message, null, callback,"))
        assertTrue(Regex("""if \(pending\.isEmpty\) \{\s+heldCallback = null\s+return""").containsMatchIn(flush))
        // split screen: a screen of the app can have the focus while the other one was resumed last
        val front = messages.substringAfter("private fun asideInFront()").substringBefore("private fun hold(")
        assertTrue(front.contains("screen.get()?.hasWindowFocus() == true"))
        assertTrue(front.contains("lockable.get()?.hasWindowFocus() == true"))
    }

    @Test
    fun aClosingScreenTellsTheNextOneInOneMessage() {
        val editor = source("ui/routines/editor/RoutineEditorFragment.kt")
        val finish = editor.substringAfter("private fun finishSaved()").substringBefore("private fun render()")
        assertEquals(1, Regex("""AppMessages\.""").findAll(finish).count())
        assertTrue(finish.contains("AppMessages.showNext("))
        assertTrue(source("MainActivity.java").contains("AppMessages.showNext(this, new AppMessage(message));"))
        assertTrue(source("ui/servers/ServerEditorFragment.kt").contains("AppMessages.showNext("))
    }

    @Test
    fun theLastBarIsForgottenWithItsScreen() {
        val messages = source("ui/message/AppMessages.kt")
        assertTrue(Regex("""if \(shown\?\.bar === dismissed\) shown = null""").containsMatchIn(messages))
        assertTrue(Regex("""if \(last\.owner !== activity\) return\s+shown = null""").containsMatchIn(messages))
        assertTrue(Regex("""if \(last\.owner !== sheet\) return\s+shown = null""").containsMatchIn(messages))
    }

    @Test
    fun speechOfAFailedCommandIsFiltered() {
        val failures = source("ui/message/CommandFailures.kt")
        assertTrue(failures.contains("host.Talk(AppMessages.spoken(context, text))"))
        assertEquals(1, Regex("""Talk\(""").findAll(failures).count())
        val colors = source("ui/device/color/ColorCommands.kt")
        val refused = colors.substringAfter("private fun tellRefused(").substringBefore("private fun tell(")
        assertTrue(refused.contains("Haptics.reject(anchor())"))
        assertTrue(refused.contains("CommandFailures.speak(activity(), context, text)"))
    }

    /** A command which worked is shown by its card and felt, not told in a message ahead of the answer. */
    @Test
    fun noCommandIsEchoedInAMessage() {
        // the call and its string may be on different lines
        val echo = Regex(
            "showSnackbar\\([^;]*?R\\.string\\.(switch_on|switch_off|blind_|set_level_switch|favorite_added|favorite_removed|state_set)"
        )
        val pages = listOf(
            "fragments/Switches.java", "fragments/Dashboard.java", "fragments/Plan.java", "fragments/Scenes.java",
            "fragments/SensorCardsFragment.kt", "ui/device/color/ColorCommands.kt"
        )
        for (page in pages) {
            val source = source(page)
            val told = echo.findAll(source).map { it.value }.toList()
            assertTrue("$page $told", told.isEmpty())
            assertTrue(page, source.contains("Haptics."))
        }
        assertFalse(source("ui/device/color/ColorCommands.kt").contains("fun announce("))
    }

    @Test
    fun wrongInputIsToldAtItsField() {
        val panel = source("ui/device/security/SecurityPanelSheet.kt")
        assertTrue(panel.contains("pinLayout.error = getString(R.string.security_wrong_code)"))
        assertFalse(panel.contains("toast(R.string.security_wrong_code)"))
        val variables = source("fragments/UserVariables.java")
        // the dialog which survives a rotation says it on the field, by the type of the variable
        assertTrue(variables.contains("TextInputDialogFragment.show("))
        assertTrue(source("ui/dialog/TextInputDialogFragment.kt").contains("null else ctx.getString(R.string.var_input)"))
        assertFalse(variables.contains("showSnackbar(mContext, frameLayout, mContext.getString(R.string.var_input),"))
    }
}
