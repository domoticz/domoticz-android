package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static nl.hnogames.domoticzapi.FakePrefs.server;

import com.android.volley.Answers;
import com.android.volley.Request;
import com.android.volley.RequestQueue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import nl.hnogames.domoticzapi.Containers.ServerInfo;
import nl.hnogames.domoticzapi.Containers.UserInfo;
import nl.hnogames.domoticzapi.Interfaces.PasswordCheckReceiver;
import nl.hnogames.domoticzapi.Interfaces.UsersReceiver;
import nl.hnogames.domoticzapi.Utils.BasicOrigins;
import nl.hnogames.domoticzapi.Utils.ServerUtil;
import nl.hnogames.domoticzapi.Utils.SessionUtil;
import nl.hnogames.domoticzapi.Utils.TwoFactor;

public class PasswordCheckTest {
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

        Request<?> last() {
            return all.get(all.size() - 1);
        }
    }

    private final FakePrefs prefs = new FakePrefs();
    private final SessionUtil session = new SessionUtil(prefs, "p" + System.nanoTime());
    private final Queued queue = new Queued();
    private final List<PasswordCheckReceiver.Result> heard = new ArrayList<>();
    private Domoticz domoticz;

    @Before
    public void signedIn() {
        BasicOrigins.clear();
        ServerInfo server = server("Home", "id", "user");
        domoticz = new Domoticz(queue, new ServerUtil(prefs, server), session, bytes -> "encoded");
    }

    @After
    public void clear() {
        BasicOrigins.clear();
    }

    private Request<?> check() {
        domoticz.checkPassword("other", "secret", heard::add);
        return queue.last();
    }

    private void heard(PasswordCheckReceiver.Result... results) {
        assertEquals(Arrays.asList(results), heard);
    }

    @Test
    public void theRightPasswordIsSeenAndItsSessionIsNotKept() {
        String cookie = session.getSessionCookie();
        TwoFactor.State second = session.getSecondFactor("Home");
        Request<?> request = check();
        assertFalse(Answers.headers(request).containsKey("Cookie"));
        Answers.ok(request, "{\"status\":\"OK\"}", "DMZSID=of-the-other-user");
        heard(PasswordCheckReceiver.Result.CORRECT);
        assertEquals(cookie, session.getSessionCookie());
        assertEquals(second, session.getSecondFactor("Home"));
        assertEquals("user", domoticz.getUserCredentials(Domoticz.Authentication.USERNAME));
    }

    @Test
    public void aServerWhichAsksForACodeHasFoundThePasswordRight() {
        Answers.ok(check(), "{\"status\":\"OK\",\"require2fa\":\"true\"}", null);
        heard(PasswordCheckReceiver.Result.CORRECT);
    }

    @Test
    public void aRefusedPasswordIsWrongAndIsNotSentAgain() {
        Request<?> request = check();
        assertFalse(Answers.headers(request).containsKey("Authorization"));
        Answers.refuse(request, 401);
        assertEquals(1, queue.all.size());
        heard(PasswordCheckReceiver.Result.WRONG);
    }

    @Test
    public void anErrorStatusIsWrong() {
        Answers.ok(check(), "{\"status\":\"ERR\"}", null);
        heard(PasswordCheckReceiver.Result.WRONG);
    }

    @Test
    public void noAnswerIsNotAWrongPassword() {
        Answers.timeout(check());
        heard(PasswordCheckReceiver.Result.UNREACHABLE);
    }

    @Test
    public void anAnswerOfSomethingElseSaysNothing() {
        Answers.ok(check(), "<html>Sign in to this network</html>", null);
        heard(PasswordCheckReceiver.Result.UNREACHABLE);
    }

    @Test
    public void theListOfUsersIsNotCached() {
        domoticz.getUsers(new UsersReceiver() {
            @Override
            public void onReceiveUsers(ArrayList<UserInfo> users) {
            }

            @Override
            public void onError(Exception error) {
            }
        });
        assertFalse(queue.last().shouldCache());
    }
}
