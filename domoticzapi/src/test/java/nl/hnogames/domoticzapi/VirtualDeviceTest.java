package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static nl.hnogames.domoticzapi.FakePrefs.server;

import com.android.volley.Answers;
import com.android.volley.ParseError;
import com.android.volley.Request;
import com.android.volley.RequestQueue;

import org.json.JSONException;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.net.InetAddress;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import nl.hnogames.domoticzapi.Utils.AddressChangedException;
import nl.hnogames.domoticzapi.Utils.RedirectedException;
import nl.hnogames.domoticzapi.Utils.PlainHttpGuard;
import nl.hnogames.domoticzapi.Utils.PlainHttpRefusedException;
import nl.hnogames.domoticzapi.Utils.Redirects;
import nl.hnogames.domoticzapi.Containers.DevicesInfo;
import nl.hnogames.domoticzapi.Containers.HardwareInfo;
import nl.hnogames.domoticzapi.Containers.ServerInfo;
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver;
import nl.hnogames.domoticzapi.Interfaces.HardwareReceiver;
import nl.hnogames.domoticzapi.Interfaces.NewIdxReceiver;
import nl.hnogames.domoticzapi.Interfaces.ServerLocationReceiver;
import nl.hnogames.domoticzapi.Interfaces.setCommandReceiver;
import nl.hnogames.domoticzapi.Parsers.ForecastLocationParser;
import nl.hnogames.domoticzapi.Parsers.HardwareParser;
import nl.hnogames.domoticzapi.Utils.BasicOrigins;
import nl.hnogames.domoticzapi.Utils.DomoticzStatusException;
import nl.hnogames.domoticzapi.Utils.ServerUtil;
import nl.hnogames.domoticzapi.Utils.SessionUtil;

public class VirtualDeviceTest {
    /** Spaces, the characters of a query, and an emoji. */
    private static final String NAME = "Phone & co; 100% #1 \uD83D\uDCF1";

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

    private static final class Answer implements NewIdxReceiver, setCommandReceiver, HardwareReceiver, DevicesReceiver {
        Integer idx;
        String result;
        ArrayList<HardwareInfo> hardware;
        ArrayList<DevicesInfo> devices;
        Exception error;

        @Override
        public void onReceiveIdx(int idx) {
            this.idx = idx;
        }

        @Override
        public void onReceiveResult(String result) {
            this.result = result;
        }

        @Override
        public void onReceiveHardware(ArrayList<HardwareInfo> hardware) {
            this.hardware = hardware;
        }

        @Override
        public void onReceiveDevices(ArrayList<DevicesInfo> devices) {
            this.devices = devices;
        }

        @Override
        public void onReceiveDevice(DevicesInfo device) {
        }

        @Override
        public void onError(Exception error) {
            this.error = error;
        }
    }

    private final PlainHttpGuard guard = host -> InetAddress.getByName("127.0.0.1");
    private final FakePrefs prefs = new FakePrefs();
    private final Queued queue = new Queued();
    private final Answer answer = new Answer();
    private Domoticz domoticz;

    @Before
    public void create() {
        BasicOrigins.clear();
        ServerInfo server = server("Home", "id", "user");
        server.setRemoteServerUrl("host");
        domoticz = new Domoticz(queue, new ServerUtil(prefs, server), new SessionUtil(prefs, "v" + System.nanoTime()),
                bytes -> "encoded");
    }

    @After
    public void forget() {
        BasicOrigins.clear();
    }

    /** The parameters as the server reads them. */
    private static Map<String, String> sent(Request<?> request) throws Exception {
        Map<String, String> result = new LinkedHashMap<>();
        String url = request.getUrl();
        for (String part : url.substring(url.indexOf('?') + 1).split("&")) {
            String[] pair = part.split("=", 2);
            result.put(pair[0], URLDecoder.decode(pair[1], "UTF-8"));
        }
        return result;
    }

    /** Domoticz deletes a device which is told used=false by setused, and keeps it with setdevused. */
    @Test
    public void onlySetdevusedIsToldNotUsed() throws Exception {
        domoticz.setVirtualDeviceUnused(7, answer);
        Map<String, String> unused = sent(queue.next());
        assertEquals("setdevused", unused.get("param"));
        assertEquals("false", unused.get("used"));

        domoticz.setVirtualDeviceIcon(7, "a&used=false", 30, answer);
        Request<?> request = queue.next();
        Map<String, String> icon = sent(request);
        assertEquals("setused", icon.get("param"));
        assertEquals("true", icon.get("used"));
        assertEquals("a&used=false", icon.get("name"));
        assertFalse(request.getUrl().contains("used=false"));
    }

    @Test
    public void deletingNamesExactlyOne() throws Exception {
        domoticz.deleteVirtualDevice(7, answer);
        Map<String, String> device = sent(queue.next());
        assertEquals("deletedevice", device.get("param"));
        assertEquals("7", device.get("idx"));

        domoticz.deleteVirtualHardware(4, answer);
        Map<String, String> hardware = sent(queue.next());
        assertEquals("deletehardware", hardware.get("param"));
        assertEquals("4", hardware.get("idx"));
    }

    @Test
    public void theListForDeletingLeavesNothingOut() throws Exception {
        domoticz.getCompleteDevicesFresh(answer, java.util.Collections.emptyList());
        domoticz.getCompleteDevicesFresh(answer, java.util.Arrays.asList(7, 8));
        for (int i = 0; i < 2; i++) {
            Request<?> request = queue.next();
            Map<String, String> query = sent(request);
            assertEquals("all", query.get("used"));
            assertEquals("1", query.get("displayhidden"));
            assertEquals("1", query.get("displaydisabled"));
            assertFalse(request.shouldCache());
        }
    }

    @Test
    public void addingHardwareSendsTheNameAsTypedAndAnswersTheIdx() throws Exception {
        domoticz.addVirtualHardware(NAME, answer);
        Request<?> request = queue.next();
        Map<String, String> sent = sent(request);
        assertEquals("addhardware", sent.get("param"));
        assertEquals("15", sent.get("htype"));
        assertEquals("true", sent.get("enabled"));
        assertEquals("0", sent.get("datatimeout"));
        assertEquals("1", sent.get("port"));
        assertEquals(NAME, sent.get("name"));
        assertFalse(request.shouldCache());

        Answers.ok(request, "{\"status\":\"OK\",\"idx\":\"12\"}", null);
        assertEquals(Integer.valueOf(12), answer.idx);
    }

    @Test
    public void aUnitWithASlashArrivesAsItIs() throws Exception {
        domoticz.createVirtualDevice(4, NAME, 0xF31F, "1;mmol/l", answer);
        assertEquals("1;mmol/l", sent(queue.next()).get("sensoroptions"));
    }

    @Test
    public void aDeviceIsCreatedWithItsTypeAndOptions() throws Exception {
        domoticz.createVirtualDevice(4, NAME, 0xF31F, "1;GB", answer);
        Request<?> request = queue.next();
        Map<String, String> sent = sent(request);
        assertEquals("createdevice", sent.get("param"));
        assertEquals("4", sent.get("idx"));
        assertEquals(NAME, sent.get("sensorname"));
        assertEquals("0xF31F", sent.get("sensormappedtype"));
        assertEquals("1;GB", sent.get("sensoroptions"));
        Answers.ok(request, "{\"status\":\"OK\",\"idx\":57}", null);
        assertEquals(Integer.valueOf(57), answer.idx);

        domoticz.createVirtualDevice(4, "x", 0xF449, null, answer);
        assertNull(sent(queue.next()).get("sensoroptions"));
    }

    @Test
    public void aReplyWithoutAnIdxOrWithErrIsAnError() {
        String[] replies = {"{\"status\":\"OK\"}", "{\"status\":\"OK\",\"idx\":\"x\"}", "{\"status\":\"ERR\",\"idx\":\"3\"}", "{}"};
        for (String reply : replies) {
            answer.error = null;
            domoticz.addVirtualHardware("a", answer);
            Answers.ok(queue.next(), reply, null);
            assertTrue(reply, answer.error != null);
        }
        assertNull(answer.idx);
    }

    @Test
    public void anUpdateCarriesNeitherBatteryNorSignal() throws Exception {
        domoticz.updateVirtualDevice(9, 0, "1013.2;1 & %", answer);
        Request<?> request = queue.next();
        Map<String, String> sent = sent(request);
        assertEquals("udevice", sent.get("param"));
        assertEquals("9", sent.get("idx"));
        assertEquals("0", sent.get("nvalue"));
        assertEquals("1013.2;1 & %", sent.get("svalue"));
        assertFalse(sent.containsKey("battery"));
        assertFalse(sent.containsKey("rssi"));
        assertFalse(request.shouldCache());
        Answers.ok(request, "{\"status\":\"OK\"}", null);
        assertNull(answer.error);
        assertTrue(answer.result != null);
    }

    @Test
    public void anUpdateForAnotherAddressIsNotSent() {
        String origin = domoticz.currentOrigin();
        assertTrue(origin, origin.startsWith("http://host:"));
        domoticz.updateVirtualDevice(9, 0, "1", "https://host:443", guard, answer);
        assertTrue(queue.isIdle());
        assertTrue(answer.error instanceof AddressChangedException);
        assertNull(answer.result);
        answer.error = null;
        domoticz.updateVirtualDevice(9, 0, "1", origin, guard, answer);
        assertEquals("udevice", queue.next().getUrl().replaceAll(".*param=([a-z]+).*", "$1"));
        assertNull(answer.error);
    }

    @Test
    public void anUpdateForACheckedAddressDoesNotFollowARedirect() {
        for (int status : new int[]{301, 302, 303, 307, 308}) {
            answer.error = null;
            domoticz.updateVirtualDevice(9, 0, "1", domoticz.currentOrigin(), guard, answer);
            Request<?> request = queue.next();
            assertFalse(Answers.followsRedirects(request));
            Answers.fail(request, status);
            assertTrue(String.valueOf(status), answer.error instanceof RedirectedException);
            assertTrue(queue.isIdle());
        }
    }

    @Test
    public void everyRetryAndResendOfAPrivateValueKeepsItsGuard() {
        domoticz.updateVirtualDevice(9, 0, "1", domoticz.currentOrigin(), guard, answer);
        Request<?> first = queue.next();
        assertSame(guard, Redirects.guard(first));
        Answers.refuse(first, 401);
        // with basic authentication
        Request<?> retry = queue.next();
        assertSame(guard, Redirects.guard(retry));
        Answers.refuse(retry, 401);
        Request<?> login = queue.next();
        assertEquals(Request.Method.POST, login.getMethod());
        Answers.ok(login, "{\"status\":\"OK\"}", null);
        Request<?> resent = queue.next();
        assertSame(guard, Redirects.guard(resent));
        assertFalse(Answers.followsRedirects(resent));
    }

    @Test
    public void aPrivateValueWithoutAGuardIsNotSentOverHttp() {
        domoticz.updateVirtualDevice(9, 0, "1", domoticz.currentOrigin(), null, answer);
        assertTrue(queue.isIdle());
        assertTrue(answer.error instanceof PlainHttpRefusedException);
    }

    @Test
    public void otherRequestsFollowRedirectsAsBefore() {
        domoticz.updateVirtualDevice(9, 0, "1", answer);
        Request<?> request = queue.next();
        assertTrue(Answers.followsRedirects(request));
        Answers.fail(request, 302);
        assertFalse(answer.error instanceof RedirectedException);
    }

    private static final class Location implements ServerLocationReceiver {
        double latitude;
        double longitude;
        int answers;
        Exception error;

        @Override
        public void onReceiveLocation(double latitude, double longitude) {
            this.latitude = latitude;
            this.longitude = longitude;
            answers++;
        }

        @Override
        public void onError(Exception error) {
            this.error = error;
        }
    }

    /** Newer servers give the location only here, as texts, and may say "Error" all the same. */
    @Test
    public void theForecastConfigurationGivesTheLocationWhateverItsStatus() throws Exception {
        for (String status : new String[]{"OK", "Error"}) {
            Location location = new Location();
            domoticz.getForecastLocationFresh(location);
            Request<?> request = queue.next();
            assertEquals("getforecastconfig", sent(request).get("param"));
            assertFalse(request.shouldCache());
            Answers.ok(request, "{\"status\":\"" + status + "\",\"Latitude\":\"12.5\",\"Longitude\":\"-7.25\"}", null);
            assertEquals(1, location.answers);
            assertEquals(12.5, location.latitude, 0);
            assertEquals(-7.25, location.longitude, 0);
        }
    }

    @Test
    public void aForecastConfigurationWithoutAReadableLocationGivesNone() {
        String[] replies = {"{\"status\":\"ERR\"}", "{\"status\":\"Error\",\"Latitude\":\"\",\"Longitude\":\"x\"}"};
        for (String reply : replies) {
            Location location = new Location();
            domoticz.getForecastLocationFresh(location);
            Answers.ok(queue.next(), reply, null);
            assertEquals(reply, 1, location.answers);
            assertTrue(reply, Double.isNaN(location.latitude));
            assertTrue(reply, Double.isNaN(location.longitude));
        }
    }

    @Test
    public void anUnreadableForecastReplyIsNotQuotedInTheError() {
        Location location = new Location();
        new ForecastLocationParser(location).onError(new ParseError(new JSONException("Latitude 12.5")));
        assertFalse(String.valueOf(location.error.getMessage()).contains("12.5"));
        new ForecastLocationParser(location).parseResult("12.5;-7.25");
        assertFalse(String.valueOf(location.error.getMessage()).contains("12.5"));
    }

    @Test
    public void anErrReplyToAnUpdateIsAnError() {
        domoticz.updateVirtualDevice(9, 1, "", answer);
        Answers.ok(queue.next(), "{\"status\":\"ERR\"}", null);
        assertTrue(answer.error instanceof DomoticzStatusException);
        assertNull(answer.result);
    }

    @Test
    public void anUpdateOfADeletedDeviceIsSentOnceAndLogsNothingIn() {
        domoticz.updateVirtualDevice(9, 0, "1", answer);
        Answers.fail(queue.next(), 400);
        assertTrue(answer.error != null);
        assertTrue(queue.isIdle());
    }

    /** A 403 is retried with basic authentication and then starts a login, as for every command. */
    @Test
    public void aForbiddenUpdateStartsALogin() {
        domoticz.updateVirtualDevice(9, 0, "1", answer);
        Answers.refuse(queue.next(), 403);
        Answers.refuse(queue.next(), 403);
        assertEquals(Request.Method.POST, queue.next().getMethod());
        assertNull(answer.error);
    }

    /** A reply whose "result" is [rows]; as a text, as only Android's org.json reads an array with getString. */
    private static String result(String rows) {
        return "{\"status\":\"OK\",\"result\":" + org.json.JSONObject.quote(rows) + "}";
    }

    @Test
    public void onlyIdxNameAndTypeOfTheHardwareAreKept() {
        domoticz.getHardwareFresh(answer);
        Request<?> request = queue.next();
        assertFalse(request.shouldCache());
        Answers.ok(request, result("[{\"idx\":\"3\",\"Name\":\"Zwave\",\"Type\":15,"
                + "\"Username\":\"admin\",\"Password\":\"hunter2\",\"Extra\":\"key\"},{\"Name\":\"no idx\"}]"), null);
        assertEquals(1, answer.hardware.size());
        HardwareInfo hardware = answer.hardware.get(0);
        assertEquals(3, hardware.getIdx());
        assertEquals("Zwave", hardware.getName());
        assertEquals(15, hardware.getType());
        assertEquals("HardwareInfo{idx=3, type=15}", hardware.toString());
    }

    @Test
    public void anUnreadableHardwareReplyIsNotQuoted() {
        domoticz.getHardwareFresh(answer);
        Answers.ok(queue.next(), result("[\"hunter2\"]"), null);
        assertNotQuoted();

        // the body as a whole, and its "result"
        HardwareParser parser = new HardwareParser(answer);
        parser.onError(new ParseError(new JSONException("Unterminated object in {\"Password\":\"hunter2\"")));
        assertNotQuoted();
        parser.onError(new JSONException("Value hunter2 at result cannot be converted"));
        assertNotQuoted();
    }

    private void assertNotQuoted() {
        assertTrue(answer.error != null);
        assertFalse(answer.error.toString().contains("hunter2"));
        assertNull(answer.error.getCause());
        assertNull(answer.hardware);
        answer.error = null;
    }

    @Test
    public void noHardwareIsAnEmptyList() {
        // the message of Android's org.json for a reply without "result"
        new HardwareParser(answer).onError(new JSONException("No value for result"));
        assertEquals(0, answer.hardware.size());
        assertNull(answer.error);
    }

    @Test
    public void allDevicesAreAskedAlsoUnusedAndUnshared() throws Exception {
        domoticz.getAllDevicesFresh(answer);
        Request<?> request = queue.next();
        assertFalse(request.shouldCache());
        assertEquals("getdevices", sent(request).get("param"));
        assertEquals("all", sent(request).get("filter"));
        assertEquals("all", sent(request).get("used"));
        Answers.ok(request, result("[]"), null);
        assertEquals(0, answer.devices.size());
        assertNull(answer.error);
    }

    @Test
    public void ownDevicesAreAskedAlsoOutsideTheSelection() throws Exception {
        domoticz.getOwnDevicesFresh(answer, java.util.Arrays.asList(3, 4));
        Request<?> request = queue.next();
        assertFalse(request.shouldCache());
        assertEquals("3,4", sent(request).get("rid"));
        assertEquals("all", sent(request).get("used"));

        domoticz.getDevicesByIdsFresh(answer, java.util.Arrays.asList(3));
        assertNull(sent(queue.next()).get("used"));
    }
}
