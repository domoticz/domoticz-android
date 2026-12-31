package nl.hnogames.domoticz.fragments

import com.android.volley.AuthFailureError
import com.android.volley.NetworkResponse
import com.android.volley.NoConnectionError
import com.android.volley.ServerError
import nl.hnogames.domoticzapi.DomoticzValues
import org.json.JSONException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class LogReplyTest {
    private val status = DomoticzValues.Log.LOGLEVEL.STATUS

    @Test
    fun onlyAReplyWithoutRowsEmptiesTheListOfAFilter() {
        assertTrue(LogReply.showsEmptyList(JSONException("No value for result"), status))
        // the whole log says that there is no data
        assertFalse(LogReply.showsEmptyList(JSONException("No value for result"), DomoticzValues.Log.LOGLEVEL.ALL))
    }

    @Test
    fun aRefusalOrAnErrorIsTold() {
        listOf(
            AuthFailureError(),
            NoConnectionError(IOException("No authentication challenge")),
            ServerError(NetworkResponse(500, ByteArray(0), false, 0, emptyList())),
            NoConnectionError(),
            Exception("Domoticz returned ERR"),
            null,
        ).forEach { assertFalse(it.toString(), LogReply.showsEmptyList(it, status)) }
    }
}
