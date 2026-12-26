package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.android.volley.AuthFailureError;
import com.android.volley.NetworkResponse;
import com.android.volley.TimeoutError;

import nl.hnogames.domoticzapi.Utils.RequestRules;
import nl.hnogames.domoticzapi.Utils.SessionUtil;
import nl.hnogames.domoticzapi.Utils.TwoFactor;
import nl.hnogames.domoticzapi.Utils.TwoFactor.CodeResult;
import nl.hnogames.domoticzapi.Utils.TwoFactor.OnFailure;
import nl.hnogames.domoticzapi.Utils.TwoFactor.State;

import org.junit.Test;

import java.util.Collections;

public class TwoFactorTest {

    @Test
    public void aServerWithoutACodeLogsInAgainAsBefore() {
        assertEquals(OnFailure.LOG_IN, TwoFactor.onFailure(State.NONE, true));
        assertEquals(OnFailure.LOG_IN, TwoFactor.onFailure(State.NONE, false));
        assertEquals(State.NONE, TwoFactor.afterLogin(State.NONE, "OK", false));
    }

    @Test
    public void theSessionOfACodeIsNotThrownAwayForAnotherError() {
        assertEquals(OnFailure.PASS_ERROR, TwoFactor.onFailure(State.SESSION, false));
        assertEquals(OnFailure.LOG_IN, TwoFactor.onFailure(State.SESSION, true));
        assertTrue(TwoFactor.keepsSession(State.SESSION, true));
        assertFalse(TwoFactor.keepsSession(State.SESSION, false));
        assertFalse(TwoFactor.keepsSession(State.NEEDED, true));
        assertTrue(RequestRules.isSessionRefused(new AuthFailureError()));
        assertFalse(RequestRules.isSessionRefused(new TimeoutError()));
        assertFalse(RequestRules.isSessionRefused(
                new AuthFailureError(new NetworkResponse(403, null, false, 0, Collections.emptyList()))));
    }

    @Test
    public void aServerWaitingForACodeIsNotLoggedInToAgain() {
        assertEquals(OnFailure.SIGN_IN_NEEDED, TwoFactor.onFailure(State.NEEDED, true));
        // that a code exists is no reason to ask for it
        assertEquals(State.NONE, TwoFactor.afterLogin(State.NONE, "OK", true));
        assertEquals(State.NEEDED, TwoFactor.afterLogin(State.NEEDED, "OK", true));
        assertEquals(State.NEEDED, TwoFactor.afterLogin(State.NEEDED, null, false));
        assertEquals(State.NONE, TwoFactor.afterLogin(State.NEEDED, "OK", false));
    }

    @Test
    public void theAnswerToACode() {
        assertEquals(CodeResult.SIGNED_IN, TwoFactor.judge("OK", false));
        assertEquals(CodeResult.WRONG, TwoFactor.judge("OK", true));
        assertEquals(CodeResult.WRONG, TwoFactor.judge("ERR", false));
        assertEquals(CodeResult.WRONG, TwoFactor.judge(null, false));
        assertEquals(CodeResult.WRONG, TwoFactor.judgeError(new Exception("Failed: ")));
        assertEquals(CodeResult.WRONG, TwoFactor.judgeError(new AuthFailureError()));
        assertEquals(CodeResult.UNREACHABLE, TwoFactor.judgeError(new TimeoutError()));
        assertTrue(TwoFactor.isCode("012345"));
        assertFalse(TwoFactor.isCode("12345"));
        assertFalse(TwoFactor.isCode("12345a"));
    }

    @Test
    public void theStateGoesWithTheSessionOfAServer() {
        FakePrefs prefs = new FakePrefs();
        prefs.map.put("TFA_" + SessionUtil.serverScope("home"), "SESSION");

        SessionUtil.removeSession(prefs, SessionUtil.serverScope("home"));

        assertTrue(prefs.map.isEmpty());
    }
}
