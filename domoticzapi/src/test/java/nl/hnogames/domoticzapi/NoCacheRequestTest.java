package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;

import com.android.volley.Request;
import com.android.volley.RequestQueue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import nl.hnogames.domoticzapi.Utils.LoginHeaders;
import nl.hnogames.domoticzapi.Utils.RequestUtil;

public class NoCacheRequestTest {
    private static final class Kept extends RequestQueue {
        final List<Boolean> cached = new ArrayList<>();

        Kept() {
            super(null, null, 0, null);
        }

        @Override
        public <T> Request<T> add(Request<T> request) {
            cached.add(request.shouldCache());
            return request;
        }
    }

    @Test
    public void aCommandIsNeverCachedAsItsUrlCanCarryAPasscode() {
        Kept queue = new Kept();
        RequestUtil.makeJsonGetRequest(null, "http://host/json.htm?passcode=1", null, LoginHeaders.password("u", "p"), queue, true, false, new RequestUtil.Attempt());
        assertEquals(java.util.Collections.singletonList(false), queue.cached);
    }

    @Test
    public void aRequestThatMustComeFromTheServerIsNotCached() {
        Kept queue = new Kept();
        RequestUtil.makeJsonGetRequest(null, "http://host/json.htm", null, LoginHeaders.password("u", "p"), queue, false, true, new RequestUtil.Attempt());
        RequestUtil.makeJsonGetResultRequest(null, "http://host/json.htm", null, LoginHeaders.password("u", "p"), queue, true, new RequestUtil.Attempt());
        RequestUtil.makeJsonGetRequest(null, "http://host/json.htm", null, LoginHeaders.password("u", "p"), queue, false, false, new RequestUtil.Attempt());
        RequestUtil.makeJsonPostRequest(null, "http://host/json.htm", null, null, LoginHeaders.password("u", "p"), queue, true, new RequestUtil.Attempt());
        assertEquals(java.util.Arrays.asList(false, false, true, false), queue.cached);
    }
}
