package nl.hnogames.domoticz.ui.message

import com.android.volley.AuthFailureError
import com.android.volley.NetworkError
import com.android.volley.NetworkResponse
import com.android.volley.NoConnectionError
import com.android.volley.ParseError
import com.android.volley.ServerError
import com.android.volley.TimeoutError
import nl.hnogames.domoticz.ui.message.CommandFailure.Kind
import nl.hnogames.domoticzapi.Utils.PlainHttpRefusedException
import nl.hnogames.domoticzapi.Utils.SignInNeededException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.EOFException
import java.io.File
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.CertificateException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException

class CommandFailureTest {
    private fun kind(error: Throwable?) = CommandFailure.ofError(error).kind

    private fun response(status: Int) = NetworkResponse(status, ByteArray(0), false, 0L, emptyList())

    @Test
    fun onlyOkIsATakenCommand() {
        assertNull(CommandFailure.ofReply("""{"status":"OK","title":"SwitchLight"}"""))
        assertEquals(
            CommandFailure(Kind.WRONG_CODE), CommandFailure.ofReply("""{"status":"ERROR","message":"WRONG CODE"}""")
        )
        assertEquals(CommandFailure(Kind.REFUSED), CommandFailure.ofReply("""{"status":"ERR"}"""))
        assertEquals(
            CommandFailure(Kind.REFUSED, "no such device"),
            CommandFailure.ofReply("""{"status":"ERR","message":"no such device"}""")
        )
        assertEquals(CommandFailure(Kind.REFUSED), CommandFailure.ofReply("<html>"))
        assertEquals(CommandFailure(Kind.REFUSED), CommandFailure.ofReply(null))
    }

    @Test
    fun aTimeoutIsNeverCalledNotSentOrNoRights() {
        assertEquals(Kind.NO_ANSWER, kind(TimeoutError()))
        assertEquals(Kind.NO_ANSWER, kind(NoConnectionError(SocketTimeoutException())))
        assertEquals(Kind.NO_ANSWER, kind(NoConnectionError(ConnectException("connect failed: ETIMEDOUT"))))
        assertEquals(Kind.NO_ANSWER, kind(ServerError(response(504))))
        assertEquals(Kind.NO_ANSWER, kind(ServerError(response(408))))
    }

    @Test
    fun notSentOnlyWhenNothingCanHaveArrived() {
        assertEquals(Kind.NOT_SENT, kind(NoConnectionError(UnknownHostException("x"))))
        assertEquals(Kind.NOT_SENT, kind(NoConnectionError(ConnectException("Connection refused"))))
        assertEquals(Kind.NOT_SENT, kind(NetworkError(NoRouteToHostException())))
        assertEquals(Kind.UNENCRYPTED, kind(NetworkError(PlainHttpRefusedException())))
        assertEquals(Kind.NOT_SENT, kind(NoConnectionError(SSLHandshakeException("x"))))
        assertEquals(Kind.NOT_SENT, kind(NetworkError(SSLPeerUnverifiedException("x"))))
        assertEquals(Kind.NOT_SENT, kind(NetworkError(CertificateException("x"))))
        // broken off while it was under way
        assertEquals(Kind.NO_ANSWER, kind(NoConnectionError(SSLException("Connection reset"))))
        assertEquals(Kind.NO_ANSWER, kind(NoConnectionError(EOFException())))
        assertEquals(Kind.NO_ANSWER, kind(NoConnectionError()))
    }

    @Test
    fun aRefusalOfTheServer() {
        assertEquals(Kind.NO_RIGHTS, kind(AuthFailureError()))
        assertEquals(Kind.NO_RIGHTS, kind(AuthFailureError(response(403))))
        assertEquals(Kind.SIGN_IN, kind(SignInNeededException()))
        assertEquals(Kind.REFUSED, kind(ServerError(response(404))))
        assertEquals(CommandFailure(Kind.REFUSED, "busy"), CommandFailure.ofError(Exception("Domoticz returned ERR: busy")))
        assertEquals(Kind.WRONG_CODE, kind(Exception("Domoticz returned ERR: WRONG CODE")))
    }

    @Test
    fun whatIsUnclearIsNoAnswer() {
        assertEquals(Kind.NO_ANSWER, kind(ParseError()))
        assertEquals(Kind.NO_ANSWER, kind(ServerError(response(500))))
        assertEquals(Kind.NO_ANSWER, kind(Exception()))
        assertEquals(Kind.NO_ANSWER, kind(null))
        assertTrue(CommandFailure(Kind.NO_ANSWER).mayHaveRun)
        Kind.values().filter { it != Kind.NO_ANSWER }.forEach { assertFalse(CommandFailure(it).mayHaveRun) }
    }

    @Test
    fun theReceiverSortsReplyAndError() {
        val seen = mutableListOf<Any>()
        val answer = object : CommandAnswer() {
            override fun taken(result: String) {
                seen.add("taken")
            }

            override fun failed(failure: CommandFailure) {
                seen.add(failure.kind)
            }
        }
        answer.onReceiveResult("""{"status":"OK"}""")
        answer.onReceiveResult("""{"status":"ERR"}""")
        answer.onError(TimeoutError())
        assertEquals(listOf<Any>("taken", Kind.REFUSED, Kind.NO_ANSWER), seen)
    }

    /** A page which guesses "wrong code" or "no rights" from any error is the fault this replaces. */
    @Test
    fun noPageGuessesTheReasonOfAFailedCommand() {
        val pages = listOf(
            "fragments/Switches.java", "fragments/Dashboard.java", "fragments/Plan.java", "fragments/Scenes.java",
            "fragments/SensorCardsFragment.kt", "ui/ThermostatCommands.kt", "ui/device/color/ColorCommands.kt"
        )
        for (page in pages) {
            val source = File("src/main/java/nl/hnogames/domoticz/$page").readText()
            assertFalse(page, source.contains("security_wrong_code"))
            assertFalse(page, source.contains("WRONG CODE"))
            assertFalse(page, source.contains("Result.ERROR"))
            assertTrue(page, source.contains("CommandFailure"))
        }
    }
}
