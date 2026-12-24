package nl.hnogames.domoticz.ui.servers

import nl.hnogames.domoticz.ui.servers.ServerDraftValidator.Code
import nl.hnogames.domoticz.ui.servers.ServerDraftValidator.Field
import nl.hnogames.domoticz.ui.servers.ServerDraftValidator.Issue
import org.junit.Assert.assertEquals
import org.junit.Test

class ServerDraftValidatorTest {
    private fun draft(url: String = "box", port: String = "8080", secure: Boolean = false) =
        ServerDraft(name = "Home", remote = Endpoint(url, port, secure))

    private fun issues(draft: ServerDraft, stored: ServerDraft? = null) = ServerDraftValidator.validate(draft, stored)

    @Test fun aCompleteFormHasNoIssues() {
        assertEquals(emptyList<Issue>(), issues(draft()))
        assertEquals(emptyList<Issue>(), issues(draft("[fe80::1]")))
    }

    @Test fun missingAndInvalidFields() {
        assertEquals(
            listOf(Issue(Field.NAME, Code.MISSING), Issue(Field.REMOTE_ADDRESS, Code.MISSING), Issue(Field.REMOTE_PORT, Code.MISSING)),
            issues(ServerDraft()),
        )
        for (url in listOf("http://box", "box/dz", "me@box", "box:80", "my box", "fe80::1")) {
            assertEquals(url, listOf(Issue(Field.REMOTE_ADDRESS, Code.INVALID)), issues(draft(url)))
        }
        assertEquals(listOf(Issue(Field.REMOTE_PORT, Code.INVALID)), issues(draft(port = "70000")))
    }

    @Test fun theHomeAddressCountsOnlyWhenItDiffers() {
        assertEquals(
            listOf(Issue(Field.LOCAL_ADDRESS, Code.MISSING), Issue(Field.LOCAL_PORT, Code.MISSING)),
            issues(draft().copy(localDiffers = true)),
        )
    }

    @Test fun whatWasStoredAndNotEditedStaysSavable() {
        val stored = draft("box/dz", "x")
        assertEquals(emptyList<Issue>(), issues(stored.copy(name = "New"), stored))
    }

    @Test fun plainHttpToAPublicHostOnlyWarns() {
        val found = issues(draft("dz.example.org"))
        assertEquals(listOf(Issue(Field.REMOTE_ADDRESS, Code.HTTP_PUBLIC)), found)
        assertEquals(false, found.single().blocks)
        assertEquals(emptyList<Issue>(), issues(draft("dz.example.org", secure = true)))
    }
}
