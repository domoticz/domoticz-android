package nl.hnogames.domoticz.ui.signin

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** What needs Android to run, so the source is looked at. */
class SignInWiringTest {
    private fun source(path: String) = File("src/main/java/nl/hnogames/domoticz", path).readText()

    private val signIn = source("ui/signin/SignIn.kt")

    private fun body(from: String, to: String) = signIn.substringAfter(from).substringBefore(to)

    @Test fun aNameFromOutsideSilencesNothingUntilItsServerIsFound() {
        assertFalse("enteringPassword" in body("fun opened(", "fun retry()"))
        val entering = body("fun enterPassword(", "private fun checkLogins(")
        val found = entering.indexOf("hasUnreadableLogin() } ?: return")
        assertTrue(found >= 0 && found < entering.indexOf("desk.enteringPassword()"))
    }

    @Test fun onlyALastingFailureIsTold() {
        assertTrue("val server = broken.firstOrNull { it.hasLastingUnreadableLogin() }" in signIn)
    }

    @Test fun theLockScreenGetsNoServerName() {
        val public = body("val public = ", ".build()")
        assertTrue("setContentTitle(app.getString(nl.hnogames.domoticzapi.R.string.sign_in_needed))" in public)
        assertFalse("name" in public)
        assertFalse("text" in public.replace("setContentTitle", ""))
        assertTrue(".setPublicVersion(public)" in signIn)
    }

    @Test fun anUnreadablePasswordCountsAsALoginForTheRights() {
        val check = source("utils/AdminRightsCheck.kt")
        assertTrue("AdminAccess.usesLogin(username, password, unreadable)" in check)
        // without the password there is no second try with a login
        assertTrue("if (first != null || unreadable) {" in check)
    }
}
