package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static nl.hnogames.domoticzapi.FakePrefs.server;

import com.android.volley.Answers;
import com.android.volley.Request;
import com.android.volley.RequestQueue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import nl.hnogames.domoticzapi.Containers.LoginInfo;
import nl.hnogames.domoticzapi.Containers.PlanInfo;
import nl.hnogames.domoticzapi.Containers.ServerInfo;
import nl.hnogames.domoticzapi.Interfaces.LoginReceiver;
import nl.hnogames.domoticzapi.Interfaces.PasswordCheckReceiver;
import nl.hnogames.domoticzapi.Interfaces.PlansReceiver;
import nl.hnogames.domoticzapi.Utils.BasicOrigins;
import nl.hnogames.domoticzapi.Utils.ServerUtil;
import nl.hnogames.domoticzapi.Utils.SessionUtil;
import nl.hnogames.domoticzapi.Utils.SignInNeededException;
import nl.hnogames.domoticzapi.Utils.TwoFactor;

/**
 * Against a model of Domoticz, alone or behind a proxy which asks for Basic authentication of its own. Domoticz looks at
 * Basic before the cookie and refuses it where it is not allowed (plain http), as it ignores a cookie then.
 */
public class ProxyLoginTest {
    private enum Proxy { NONE, PASSES, STRIPS }

    private static final class Queued extends RequestQueue {
        final List<Request<?>> all = new ArrayList<>();

        Queued() {
            super(null, null, 0, null);
        }

        @Override
        public <T> Request<T> add(Request<T> request) {
            all.add(request);
            return request;
        }
    }

    private static final class Read implements PlansReceiver {
        int answers;
        Exception error;

        @Override
        public void OnReceivePlans(ArrayList<PlanInfo> plans) {
            answers++;
        }

        @Override
        public void onError(Exception e) {
            error = e;
        }
    }

    private final FakePrefs prefs = new FakePrefs();
    private final SessionUtil session = new SessionUtil(prefs, "t" + System.nanoTime());
    private final Queued queue = new Queued();
    private final ServerInfo server = server("Home", "id", "user");
    private final Domoticz domoticz = new Domoticz(queue, new ServerUtil(prefs, server), session, bytes -> "encoded");
    private final List<String> settled = new ArrayList<>();

    private Proxy proxy = Proxy.NONE;
    private boolean domoticzLogin;
    private boolean basicAllowed;
    private boolean secondFactor;
    private int answered;
    private int sessions;
    private String valid;

    @Before
    public void listen() {
        BasicOrigins.clear();
        TwoFactor.listener = new TwoFactor.Listener() {
            @Override
            public void onSignInNeeded(String serverName, boolean background) {
            }

            @Override
            public void onSettled(String serverName) {
                settled.add(serverName);
            }
        };
    }

    @After
    public void stopListening() {
        TwoFactor.listener = null;
        BasicOrigins.clear();
    }

    /** Answers everything queued, and what that queues. */
    private void serve() {
        while (answered < queue.all.size()) {
            assertTrue("endless requests", answered < 40);
            answer(queue.all.get(answered++));
        }
    }

    private void answer(Request<?> request) {
        Map<String, String> headers = Answers.headers(request);
        boolean basic = headers.containsKey("Authorization");
        if (proxy != Proxy.NONE && !basic) {
            Answers.refuse(request, 401);
            return;
        }
        if (proxy == Proxy.STRIPS) basic = false;
        if (basic && !basicAllowed) {
            Answers.refuse(request, 401);
            return;
        }
        if (request.getMethod() == Request.Method.POST) {
            login(request);
        } else if (!domoticzLogin || basic || (valid != null && valid.equals(headers.get("Cookie")))) {
            Answers.ok(request, "{\"status\":\"OK\",\"result\":\"[]\"}", null);
        } else {
            Answers.refuse(request, 401);
        }
    }

    private void login(Request<?> request) {
        String code = Answers.params(request).get("2fatotp");
        if (!domoticzLogin) {
            Answers.ok(request, "{\"status\":\"OK\"}", null);
        } else if (secondFactor && code == null) {
            Answers.ok(request, "{\"status\":\"OK\",\"require2fa\":\"true\"}", null);
        } else if (secondFactor && !code.equals("123456")) {
            Answers.refuse(request, 401);
        } else {
            valid = "SID=" + (++sessions);
            Answers.ok(request, "{\"status\":\"OK\"}", valid);
        }
    }

    private Read read() {
        Read read = new Read();
        domoticz.getPlans(read);
        serve();
        return read;
    }

    private void assertReads() {
        Read read = read();
        assertNull(read.error);
        assertEquals(1, read.answers);
    }

    private TwoFactor.CodeResult sendCode(String code) {
        TwoFactor.CodeResult[] result = new TwoFactor.CodeResult[1];
        domoticz.signIn(code, answer -> result[0] = answer);
        serve();
        return result[0];
    }

    private void startCheck() {
        domoticz.checkLogin(new LoginReceiver() {
            @Override
            public void OnReceive(LoginInfo info) {
            }

            @Override
            public void onError(Exception error) {
            }
        });
        serve();
    }

    private List<Request<?>> requestsOf(Runnable action) {
        int from = queue.all.size();
        action.run();
        return queue.all.subList(from, queue.all.size());
    }

    /** A new process: what was learned about the address is gone, the session is kept. */
    private void restart() {
        BasicOrigins.clear();
    }

    /** After a restart only a read has told that the address asks for Basic: the check of a password uses that. */
    @Test
    public void aPasswordIsCheckedBehindAProxyWhichAsksForBasic() {
        for (Proxy asking : new Proxy[]{Proxy.PASSES, Proxy.STRIPS}) {
            proxy = asking;
            domoticzLogin = true;
            basicAllowed = asking == Proxy.PASSES;
            startCheck();
            restart();
            assertReads();
            List<PasswordCheckReceiver.Result> heard = new ArrayList<>();
            List<Request<?>> sent = requestsOf(() -> {
                domoticz.checkPassword("other", "secret", heard::add);
                serve();
            });
            assertEquals(asking.name(), Collections.singletonList(PasswordCheckReceiver.Result.CORRECT), heard);
            assertEquals(1, sent.size());
        }
    }

    private void readsBeforeAndAfterARestartAndAnExpiredSession() {
        assertReads();
        assertReads();
        restart();
        assertReads();
        valid = null;
        assertReads();
        assertReads();
    }

    @Test
    public void domoticzAloneOverHttp() {
        domoticzLogin = true;
        readsBeforeAndAfterARestartAndAnExpiredSession();
        assertFalse(Answers.headers(queue.all.get(queue.all.size() - 1)).containsKey("Authorization"));
    }

    @Test
    public void domoticzAloneOverHttps() {
        domoticzLogin = true;
        basicAllowed = true;
        server.setRemoteServerSecure(true);
        readsBeforeAndAfterARestartAndAnExpiredSession();
    }

    @Test
    public void aProxyWhichPassesBasicWithoutADomoticzLogin() {
        proxy = Proxy.PASSES;
        basicAllowed = true;
        readsBeforeAndAfterARestartAndAnExpiredSession();
    }

    @Test
    public void aProxyWhichStripsBasicWithoutADomoticzLogin() {
        proxy = Proxy.STRIPS;
        readsBeforeAndAfterARestartAndAnExpiredSession();
    }

    @Test
    public void aProxyWhichPassesBasicWithADomoticzLogin() {
        proxy = Proxy.PASSES;
        basicAllowed = true;
        domoticzLogin = true;
        readsBeforeAndAfterARestartAndAnExpiredSession();
    }

    @Test
    public void aProxyWhichStripsBasicWithADomoticzLogin() {
        proxy = Proxy.STRIPS;
        domoticzLogin = true;
        readsBeforeAndAfterARestartAndAnExpiredSession();
    }

    @Test
    public void aGoodCookieIsNotLostToTheProxyAfterARestart() {
        proxy = Proxy.STRIPS;
        domoticzLogin = true;
        assertReads();
        restart();
        String cookie = session.getSessionCookie();
        List<Request<?>> sent = requestsOf(this::assertReads);
        assertEquals(2, sent.size());
        assertEquals(cookie, Answers.headers(sent.get(1)).get("Cookie"));
        assertEquals(cookie, session.getSessionCookie());
        // and from then on both go at once
        assertEquals(1, requestsOf(this::assertReads).size());
    }

    private static int codesIn(List<Request<?>> requests) {
        int codes = 0;
        for (Request<?> request : requests)
            if (request.getMethod() == Request.Method.POST && Answers.params(request).containsKey("2fatotp")) codes++;
        return codes;
    }

    private void aCodeSignsIn() {
        domoticzLogin = true;
        secondFactor = true;
        assertTrue(read().error instanceof SignInNeededException);
        assertEquals(TwoFactor.State.NEEDED, session.getSecondFactor("Home"));
        // the start of the app after a process death
        restart();
        startCheck();
        assertEquals(TwoFactor.State.NEEDED, session.getSecondFactor("Home"));
        assertTrue(settled.isEmpty());

        assertEquals(1, codesIn(requestsOf(() -> assertEquals(TwoFactor.CodeResult.WRONG, sendCode("000000")))));
        assertEquals(1, codesIn(requestsOf(() -> assertEquals(TwoFactor.CodeResult.SIGNED_IN, sendCode("123456")))));
        assertEquals(TwoFactor.State.SESSION, session.getSecondFactor("Home"));
        assertReads();
    }

    @Test
    public void aCodeWithDomoticzAlone() {
        aCodeSignsIn();
    }

    @Test
    public void aCodeThroughAProxyWhichStripsBasic() {
        proxy = Proxy.STRIPS;
        aCodeSignsIn();
    }

    /** The notification of a widget is tapped after the process died: nothing has logged in to the server since. */
    @Test
    public void aCodeRightAfterAProcessDeathBehindAProxyWhichStripsBasic() {
        proxy = Proxy.STRIPS;
        domoticzLogin = true;
        secondFactor = true;
        assertTrue(read().error instanceof SignInNeededException);
        restart();
        assertEquals(1, codesIn(requestsOf(() -> assertEquals(TwoFactor.CodeResult.SIGNED_IN, sendCode("123456")))));
        assertReads();
    }

    @Test
    public void aCodeThroughAProxyWhichPassesBasic() {
        // Domoticz over http would refuse the passed Basic: no setup which can work
        proxy = Proxy.PASSES;
        basicAllowed = true;
        domoticzLogin = true;
        secondFactor = true;
        server.setRemoteServerSecure(true);
        // Basic signs in by itself there: no code is asked for
        assertReads();
        assertEquals(TwoFactor.State.NONE, session.getSecondFactor("Home"));
    }

    @Test
    public void aTimeoutAfterARefusalAsksForNoCode() {
        session.putSessionCookie("SID=x");
        Read read = new Read();
        domoticz.getPlans(read);
        Answers.refuse(queue.all.get(0), 401);
        Answers.timeout(queue.all.get(1));
        Answers.ok(queue.all.get(2), "{\"status\":\"OK\",\"require2fa\":\"true\"}", null);
        assertEquals(TwoFactor.State.NONE, session.getSecondFactor("Home"));
        assertEquals("SID=x", session.getSessionCookie());
    }

    @Test
    public void aLateRefusalOfAnotherAddressIsNotSentAgain() {
        Read read = new Read();
        domoticz.getPlans(read);
        server.setRemoteServerUrl("other");
        session.putSessionCookie("SID=other");
        Answers.refuse(queue.all.get(0), 401);
        Answers.refuse(queue.all.get(1), 401);
        assertEquals(2, queue.all.size());
        assertTrue(read.error != null);
        assertEquals("SID=other", session.getSessionCookie());
    }

    @Test
    public void aServerSwitchDuringTheLoginSendsNothingAgain() {
        Read read = new Read();
        domoticz.getPlans(read);
        Answers.refuse(queue.all.get(0), 401);
        Answers.refuse(queue.all.get(1), 401);
        server.setRemoteServerUrl("other");
        Answers.ok(queue.all.get(2), "{\"status\":\"OK\"}", "SID=y");
        assertEquals(3, queue.all.size());
        assertTrue(read.error != null);
    }
}
