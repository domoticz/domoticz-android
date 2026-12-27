package nl.hnogames.domoticz.sensors

import com.android.volley.AuthFailureError
import com.android.volley.NetworkError
import com.android.volley.NetworkResponse
import com.android.volley.NoConnectionError
import com.android.volley.ServerError
import com.android.volley.TimeoutError
import nl.hnogames.domoticzapi.Utils.DomoticzStatusException
import nl.hnogames.domoticzapi.Utils.SignInNeededException
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

class FailureTest {
    private fun response(status: Int) = NetworkResponse(status, null, false, 0, emptyList())

    private fun of(error: Throwable?) = DomoticzVirtualDevices.failureOf(error)

    @Test
    fun aFailureIsToldByWhatTheUserCanDo() {
        assertEquals(DeviceFailure.FORBIDDEN, of(AuthFailureError(response(403))))
        assertEquals(DeviceFailure.SIGN_IN, of(AuthFailureError(response(401))))
        assertEquals(DeviceFailure.SIGN_IN, of(SignInNeededException()))
        assertEquals(DeviceFailure.REJECTED, of(ServerError(response(400))))
        assertEquals(DeviceFailure.NO_CONNECTION, of(TimeoutError()))
        assertEquals(DeviceFailure.NO_CONNECTION, of(NoConnectionError()))
        assertEquals(DeviceFailure.FAILED, of(Exception("x")))
        assertEquals(DeviceFailure.FAILED, of(null))
    }

    @Test
    fun a401WhichArrivesAsANetworkErrorIsASignIn() {
        val wrapped = NetworkError(IOException("No authentication challenges found"))
        assertEquals(DeviceFailure.SIGN_IN, of(wrapped))
    }

    @Test
    fun aServerWhichIsRestartingIsNoReasonToPause() {
        for (status in listOf(500, 502, 503, 504)) {
            assertEquals("$status", DeviceFailure.NO_CONNECTION, of(ServerError(response(status))))
        }
    }
}
