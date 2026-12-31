package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static nl.hnogames.domoticzapi.FakePrefs.server;

import com.android.volley.Answers;
import com.android.volley.NoConnectionError;
import com.android.volley.VolleyError;
import com.android.volley.Request;
import com.android.volley.RequestQueue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import nl.hnogames.domoticzapi.Containers.PlanInfo;
import nl.hnogames.domoticzapi.Containers.ServerInfo;
import nl.hnogames.domoticzapi.Interfaces.PlansReceiver;
import nl.hnogames.domoticzapi.Utils.BasicOrigins;
import nl.hnogames.domoticzapi.Utils.FakeKeys;
import nl.hnogames.domoticzapi.Utils.LoginVault;
import nl.hnogames.domoticzapi.Utils.LoginVaults;
import nl.hnogames.domoticzapi.Utils.RequestUtil;
import nl.hnogames.domoticzapi.Utils.ServerUtil;
import nl.hnogames.domoticzapi.Utils.SessionUtil;
import nl.hnogames.domoticzapi.Utils.SignInNeededException;
import nl.hnogames.domoticzapi.Utils.TwoFactor;

public class DomoticzLoginTest {
    private static final String PLANS = "{\"status\":\"OK\",\"result\":\"[]\"}";
    private static final String NEEDS_CODE = "{\"status\":\"OK\",\"require2fa\":\"true\"}";
    private static final String LOGGED_IN = "{\"status\":\"OK\"}";

    private static final class Queued extends RequestQueue {
        final List<Request<?>> all = new ArrayList<>();
        private int taken;

        Queued() {
            super(null, null, 0, null);
        }

        @Override
        public <T> Request<T> add(Request<T> request) {
            all.add(request);
            return request;
        }

        Request<?> next() {
            return all.get(taken++);
        }

        boolean isIdle() {
            return taken == all.size();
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
    private final List<String> asked = new ArrayList<>();
    private final List<String> settled = new ArrayList<>();
    private final Domoticz domoticz = domoticz("host");

    private Domoticz domoticz(String host) {
        ServerInfo server = server("Home", "id", "user");
        server.setRemoteServerUrl(host);
        return new Domoticz(queue, new ServerUtil(prefs, server), session, bytes -> "encoded");
    }

    @Before
    public void listen() {
        BasicOrigins.clear();
        TwoFactor.listener = new TwoFactor.Listener() {
            @Override
            public void onSignInNeeded(String serverName, boolean background) {
                asked.add(serverName);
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
        RequestUtil.connectionListener = null;
        BasicOrigins.clear();
        LoginVaults.use(null);
    }

    private Read read(Domoticz from) {
        Read read = new Read();
        from.getPlans(read);
        return read;
    }

    private static boolean has(Request<?> request, String header) {
        return Answers.headers(request).containsKey(header);
    }

    private static boolean isLogin(Request<?> request) {
        return request.getMethod() == Request.Method.POST;
    }

    private TwoFactor.State state() {
        return session.getSecondFactor("Home");
    }

    private TwoFactor.CodeResult[] sendCode() {
        TwoFactor.CodeResult[] result = new TwoFactor.CodeResult[1];
        domoticz.signIn("123456", answer -> result[0] = answer);
        // nothing is known about the address yet: a login without the code goes first
        Request<?> codeless = queue.next();
        assertFalse(Answers.params(codeless).containsKey("2fatotp"));
        Answers.ok(codeless, NEEDS_CODE, null);
        return result;
    }

    @Test
    public void aRequestWithItsSecondTryIsReportedOnce() {
        List<String> heard = new ArrayList<>();
        RequestUtil.connectionListener = (server, answered, sentAt) -> heard.add(server + " " + answered);

        read(domoticz);
        Answers.timeout(queue.next());
        assertTrue(heard.isEmpty());
        Answers.timeout(queue.next());

        assertEquals("Home false", heard.get(0));
        assertEquals(1, heard.size());
    }

    @Test
    public void anAnswerIsReported() {
        List<String> heard = new ArrayList<>();
        RequestUtil.connectionListener = (server, answered, sentAt) -> heard.add(server + " " + answered);

        read(domoticz);
        Answers.ok(queue.next(), PLANS, null);

        assertEquals(Arrays.asList("Home true"), heard);
    }

    @Test
    public void aReplyOfTheCacheIsNotReported() {
        List<String> heard = new ArrayList<>();
        RequestUtil.connectionListener = (server, answered, sentAt) -> heard.add(server + " " + answered);

        read(domoticz);
        Request<?> request = queue.next();
        request.addMarker("cache-queue-take");
        request.addMarker("cache-hit");
        Answers.ok(request, PLANS, null);
        assertTrue(heard.isEmpty());

        // one which went to the server after all
        read(domoticz);
        request = queue.next();
        request.addMarker("cache-hit");
        request.addMarker("network-queue-take");
        Answers.ok(request, PLANS, null);
        assertEquals(Arrays.asList("Home true"), heard);
    }

    @Test
    public void anUntrustedCertificateIsToldAsSuch() {
        List<String> heard = new ArrayList<>();
        RequestUtil.connectionListener = (server, answered, sentAt) -> heard.add(server + " " + answered);

        read(domoticz);
        VolleyError untrusted = new NoConnectionError(new javax.net.ssl.SSLHandshakeException("no") {
            {
                initCause(new java.security.cert.CertificateException());
            }
        });
        queue.next().deliverError(untrusted);
        queue.next().deliverError(untrusted);

        assertEquals(Arrays.asList("Home null"), heard);
    }

    @Test
    public void aCodeIsSentOnceAndWithoutAnyOtherLogin() {
        session.putSessionCookie("SID=old");
        List<java.util.function.Consumer<Request<?>>> replies = Arrays.asList(
                r -> Answers.refuse(r, 401), Answers::timeout, r -> Answers.ok(r, "{}", null));
        List<TwoFactor.CodeResult> expected = Arrays.asList(
                TwoFactor.CodeResult.WRONG, TwoFactor.CodeResult.UNREACHABLE, TwoFactor.CodeResult.WRONG);
        for (int i = 0; i < replies.size(); i++) {
            TwoFactor.CodeResult[] result = sendCode();
            Request<?> post = queue.next();
            assertFalse(has(post, "Authorization"));
            assertFalse(has(post, "Cookie"));
            assertFalse(post.shouldCache());
            replies.get(i).accept(post);
            assertEquals(expected.get(i), result[0]);
            assertTrue(queue.isIdle());
        }
        assertEquals("SID=old", session.getSessionCookie());
    }

    @Test
    public void onlyACodeWhichBroughtASessionMakesOne() {
        session.setSecondFactor("Home", TwoFactor.State.NEEDED);
        TwoFactor.CodeResult[] result = sendCode();
        Answers.ok(queue.next(), LOGGED_IN, null);
        assertEquals(TwoFactor.CodeResult.SIGNED_IN, result[0]);
        assertEquals(TwoFactor.State.NONE, state());
        assertEquals(Collections.singletonList("Home"), settled);

        sendCode();
        Answers.ok(queue.next(), LOGGED_IN, "SID=code");
        assertEquals(TwoFactor.State.SESSION, state());
        assertEquals("SID=code", session.getSessionCookie());
    }

    @Test
    public void basicIsRememberedForOneAddressAndNotSentWithASession() {
        read(domoticz);
        Answers.refuse(queue.next(), 401);
        Answers.ok(queue.next(), PLANS, null);

        read(domoticz);
        Request<?> again = queue.next();
        assertTrue(has(again, "Authorization"));
        read(domoticz("other"));
        assertFalse(has(queue.next(), "Authorization"));

        session.putSessionCookie("SID=x");
        read(domoticz);
        Request<?> withSession = queue.next();
        assertTrue(has(withSession, "Cookie"));
        assertFalse(has(withSession, "Authorization"));
    }

    @Test
    public void aTimeoutDoesNotMarkAnAddress() {
        read(domoticz);
        Answers.timeout(queue.next());
        Answers.ok(queue.next(), PLANS, null);

        read(domoticz);
        assertFalse(has(queue.next(), "Authorization"));
    }

    /** Sends the request and its retry with basic authentication, both refused. */
    private void refusedTwice() {
        Answers.refuse(queue.next(), 401);
        Answers.refuse(queue.next(), 401);
    }

    @Test
    public void requestsWhichFailTogetherShareOneLogin() {
        session.putSessionCookie("SID=x");
        Read first = read(domoticz);
        Read second = read(domoticz);
        Request<?> a = queue.next();
        Request<?> b = queue.next();
        Answers.refuse(a, 401);
        Answers.refuse(b, 401);
        Request<?> retryA = queue.next();
        Request<?> retryB = queue.next();
        Answers.refuse(retryA, 401);
        Answers.refuse(retryB, 401);
        Request<?> login = queue.next();
        assertTrue(isLogin(login));
        assertTrue(queue.isIdle());

        Answers.ok(login, LOGGED_IN, "SID=y");
        Answers.ok(queue.next(), PLANS, null);
        Answers.ok(queue.next(), PLANS, null);
        assertEquals(1, first.answers);
        assertEquals(1, second.answers);
        assertTrue(queue.isIdle());
    }

    @Test
    public void aCookieWhichCannotBeReadSignsInAgainOnce() {
        FakeKeys keys = new FakeKeys();
        LoginVaults.use(new LoginVault(keys));
        session.putSessionCookie("SID=sealed");
        // a new process, and the keys fail
        LoginVaults.use(new LoginVault(keys));
        keys.failing = true;

        Read read = read(domoticz);
        Request<?> first = queue.next();
        assertFalse(has(first, "Cookie"));
        Answers.refuse(first, 401);
        Answers.refuse(queue.next(), 401);
        Request<?> login = queue.next();
        assertTrue(isLogin(login));
        Answers.ok(login, LOGGED_IN, "SID=fresh");
        Request<?> resent = queue.next();
        assertEquals("SID=fresh", Answers.headers(resent).get("Cookie"));
        Answers.ok(resent, PLANS, null);

        assertEquals(1, read.answers);
        assertTrue(queue.isIdle());
        assertEquals(Collections.emptyList(), asked);
    }

    @Test
    public void aLateRefusalOfAnOldSessionKeepsTheNewOne() {
        session.putSessionCookie("SID=x");
        Read read = read(domoticz);
        Request<?> late = queue.next();
        session.putSessionCookie("SID=y");
        Answers.refuse(late, 401);
        assertEquals("SID=y", session.getSessionCookie());
        Answers.refuse(queue.next(), 401);

        Request<?> resent = queue.next();
        assertFalse(isLogin(resent));
        assertEquals("SID=y", Answers.headers(resent).get("Cookie"));
        Answers.ok(resent, PLANS, null);
        assertEquals(1, read.answers);
    }

    @Test
    public void afterAFailedLoginTheNextOneRuns() {
        Read first = read(domoticz);
        refusedTwice();
        Answers.timeout(queue.next());
        refusedTwice();
        assertTrue(first.error != null);

        read(domoticz);
        refusedTwice();
        assertTrue(isLogin(queue.next()));
    }

    @Test
    public void aServerWithACodeWhereBasicWorksIsNotAskedForOne() {
        boolean[] reported = new boolean[1];
        domoticz.checkLogin(new nl.hnogames.domoticzapi.Interfaces.LoginReceiver() {
            @Override
            public void OnReceive(nl.hnogames.domoticzapi.Containers.LoginInfo info) {
                reported[0] = info.getRequire2FA();
            }

            @Override
            public void onError(Exception error) {
            }
        });
        Answers.ok(queue.next(), NEEDS_CODE, null);
        assertTrue(reported[0]);

        Read read = read(domoticz);
        Answers.refuse(queue.next(), 401);
        Answers.ok(queue.next(), PLANS, null);
        assertEquals(1, read.answers);
        assertEquals(TwoFactor.State.NONE, state());
        assertTrue(asked.isEmpty());
    }

    @Test
    public void aCodeIsAskedForAfterARefusal() {
        Read read = read(domoticz);
        refusedTwice();
        Answers.ok(queue.next(), NEEDS_CODE, null);
        assertTrue(read.error instanceof SignInNeededException);
        assertEquals(TwoFactor.State.NEEDED, state());
        assertEquals(Collections.singletonList("Home"), asked);
        assertTrue(queue.isIdle());
    }

    @Test
    public void aCodeWhichSignedInMeanwhileIsUsedInsteadOfAsking() {
        Read read = read(domoticz);
        refusedTwice();
        Request<?> login = queue.next();
        session.putSessionCookie("SID=code");
        Answers.ok(login, NEEDS_CODE, null);
        Answers.ok(queue.next(), PLANS, null);
        assertEquals(1, read.answers);
        assertTrue(asked.isEmpty());
    }

    @Test
    public void anotherErrorIsNoReasonToAskForACode() {
        read(domoticz);
        Answers.refuse(queue.next(), 403);
        Answers.refuse(queue.next(), 403);
        Answers.ok(queue.next(), NEEDS_CODE, null);
        assertEquals(TwoFactor.State.NONE, state());

        // a timeout, then a server which refuses basic authentication
        read(domoticz("other"));
        Answers.ok(queue.next(), PLANS, null);
        queue.all.clear();
        queue.taken = 0;
        read(domoticz("other"));
        Answers.timeout(queue.next());
        Answers.refuse(queue.next(), 401);
        Answers.ok(queue.next(), NEEDS_CODE, null);
        assertEquals(TwoFactor.State.NONE, state());
        assertTrue(asked.isEmpty());
    }

    @Test
    public void waitingForACodeEndsAfterSomeHours() {
        session.setSecondFactor("Home", TwoFactor.State.NEEDED);
        Read waiting = read(domoticz);
        refusedTwice();
        assertTrue(waiting.error instanceof SignInNeededException);
        assertTrue(queue.isIdle());

        String key = "TFA_AT_" + SessionUtil.serverScope("Home");
        prefs.map.put(key, Long.toString(System.currentTimeMillis() - 7 * 60 * 60 * 1000L));
        assertEquals(TwoFactor.State.NONE, state());
        read(domoticz);
        refusedTwice();
        Request<?> login = queue.next();
        assertTrue(isLogin(login));
        Answers.ok(login, LOGGED_IN, "SID=y");
        assertEquals(Collections.singletonList("Home"), settled);
        assertFalse(prefs.map.containsKey(key));
    }
}
