
package nl.hnogames.domoticzapi;

import android.content.Context;
import android.os.Build;
import android.util.Log;

import androidx.annotation.Nullable;

import com.android.volley.RequestQueue;
import com.android.volley.VolleyError;

import org.json.JSONException;
import org.json.JSONObject;

import java.net.URL;
import java.net.MalformedURLException;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import nl.hnogames.domoticzapi.Containers.CameraInfo;
import nl.hnogames.domoticzapi.Containers.DevicesInfo;
import nl.hnogames.domoticzapi.Containers.EnergyBalanceInfo;
import nl.hnogames.domoticzapi.Containers.LoginInfo;
import nl.hnogames.domoticzapi.Containers.SceneInfo;
import nl.hnogames.domoticzapi.Containers.ServerInfo;
import nl.hnogames.domoticzapi.Containers.UserVariableInfo;
import nl.hnogames.domoticzapi.Interfaces.PasswordCheckReceiver;
import nl.hnogames.domoticzapi.Interfaces.CameraReceiver;
import nl.hnogames.domoticzapi.Interfaces.ConfigReceiver;
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver;
import nl.hnogames.domoticzapi.Interfaces.DownloadUpdateServerReceiver;
import nl.hnogames.domoticzapi.Interfaces.EnergyBalanceReceiver;
import nl.hnogames.domoticzapi.Interfaces.EnergyDashboardReceiver;
import nl.hnogames.domoticzapi.Interfaces.EventReceiver;
import nl.hnogames.domoticzapi.Interfaces.GraphDataReceiver;
import nl.hnogames.domoticzapi.Interfaces.HardwareReceiver;
import nl.hnogames.domoticzapi.Interfaces.JSONParserInterface;
import nl.hnogames.domoticzapi.Interfaces.LanguageReceiver;
import nl.hnogames.domoticzapi.Interfaces.LoginReceiver;
import nl.hnogames.domoticzapi.Interfaces.LogsReceiver;
import nl.hnogames.domoticzapi.Interfaces.MobileDeviceReceiver;
import nl.hnogames.domoticzapi.Interfaces.NewIdxReceiver;
import nl.hnogames.domoticzapi.Interfaces.NotificationReceiver;
import nl.hnogames.domoticzapi.Interfaces.NotificationTypesReceiver;
import nl.hnogames.domoticzapi.Interfaces.PlansReceiver;
import nl.hnogames.domoticzapi.Interfaces.SceneDevicesReceiver;
import nl.hnogames.domoticzapi.Interfaces.ServerLocationReceiver;
import nl.hnogames.domoticzapi.Interfaces.ScenesReceiver;
import nl.hnogames.domoticzapi.Interfaces.SendNotificationReceiver;
import nl.hnogames.domoticzapi.Interfaces.SettingsReceiver;
import nl.hnogames.domoticzapi.Interfaces.StatusReceiver;
import nl.hnogames.domoticzapi.Interfaces.SunRiseReceiver;
import nl.hnogames.domoticzapi.Interfaces.SwitchLogReceiver;
import nl.hnogames.domoticzapi.Interfaces.SwitchTimerReceiver;
import nl.hnogames.domoticzapi.Interfaces.TemperatureReceiver;
import nl.hnogames.domoticzapi.Interfaces.UpdateDomoticzServerReceiver;
import nl.hnogames.domoticzapi.Interfaces.UpdateDownloadReadyReceiver;
import nl.hnogames.domoticzapi.Interfaces.UpdateVersionReceiver;
import nl.hnogames.domoticzapi.Interfaces.UserVariablesReceiver;
import nl.hnogames.domoticzapi.Interfaces.UsersReceiver;
import nl.hnogames.domoticzapi.Interfaces.UtilitiesReceiver;
import nl.hnogames.domoticzapi.Interfaces.VersionReceiver;
import nl.hnogames.domoticzapi.Interfaces.VolleyErrorListener;
import nl.hnogames.domoticzapi.Interfaces.WeatherReceiver;
import nl.hnogames.domoticzapi.Interfaces.setCommandReceiver;
import nl.hnogames.domoticzapi.Parsers.CameraParser;
import nl.hnogames.domoticzapi.Parsers.ConfigParser;
import nl.hnogames.domoticzapi.Parsers.DevicesParser;
import nl.hnogames.domoticzapi.Parsers.DownloadUpdateParser;
import nl.hnogames.domoticzapi.Parsers.EnergyBalanceParser;
import nl.hnogames.domoticzapi.Parsers.EnergyDashboardParser;
import nl.hnogames.domoticzapi.Parsers.EventsParser;
import nl.hnogames.domoticzapi.Parsers.GraphDataParser;
import nl.hnogames.domoticzapi.Parsers.HardwareParser;
import nl.hnogames.domoticzapi.Parsers.ForecastLocationParser;
import nl.hnogames.domoticzapi.Parsers.LanguageParser;
import nl.hnogames.domoticzapi.Parsers.LogOffParser;
import nl.hnogames.domoticzapi.Parsers.LoginParser;
import nl.hnogames.domoticzapi.Parsers.LogsParser;
import nl.hnogames.domoticzapi.Parsers.MobileDeviceParser;
import nl.hnogames.domoticzapi.Parsers.NewIdxParser;
import nl.hnogames.domoticzapi.Parsers.NotificationTypesParser;
import nl.hnogames.domoticzapi.Parsers.NotificationsParser;
import nl.hnogames.domoticzapi.Parsers.PlanParser;
import nl.hnogames.domoticzapi.Parsers.SceneDevicesParser;
import nl.hnogames.domoticzapi.Parsers.ScenesParser;
import nl.hnogames.domoticzapi.Parsers.SendNotificationParser;
import nl.hnogames.domoticzapi.Parsers.SettingsParser;
import nl.hnogames.domoticzapi.Parsers.StatusInfoParser;
import nl.hnogames.domoticzapi.Parsers.SunRiseParser;
import nl.hnogames.domoticzapi.Parsers.SwitchLogParser;
import nl.hnogames.domoticzapi.Parsers.SwitchTimerParser;
import nl.hnogames.domoticzapi.Parsers.TemperaturesParser;
import nl.hnogames.domoticzapi.Parsers.UpdateDomoticzServerParser;
import nl.hnogames.domoticzapi.Parsers.UpdateDownloadReadyParser;
import nl.hnogames.domoticzapi.Parsers.UpdateVersionParser;
import nl.hnogames.domoticzapi.Parsers.UserVariablesParser;
import nl.hnogames.domoticzapi.Parsers.UsersParser;
import nl.hnogames.domoticzapi.Parsers.UtilitiesParser;
import nl.hnogames.domoticzapi.Parsers.VersionParser;
import nl.hnogames.domoticzapi.Parsers.WeatherParser;
import nl.hnogames.domoticzapi.Parsers.setCommandParser;
import nl.hnogames.domoticzapi.Utils.AddressChangedException;
import nl.hnogames.domoticzapi.Utils.PlainHttpGuard;
import nl.hnogames.domoticzapi.Utils.PlainHttpRefusedException;
import nl.hnogames.domoticzapi.Utils.RedirectedException;
import nl.hnogames.domoticzapi.Utils.BasicOrigins;
import nl.hnogames.domoticzapi.Utils.HomeNetwork;
import nl.hnogames.domoticzapi.Utils.LoginHeaders;
import nl.hnogames.domoticzapi.Utils.LogRedactor;
import nl.hnogames.domoticzapi.Utils.QueryEncoder;
import nl.hnogames.domoticzapi.Utils.PhoneConnectionUtil;
import nl.hnogames.domoticzapi.Utils.RequestRules;
import nl.hnogames.domoticzapi.Utils.RequestUtil;
import nl.hnogames.domoticzapi.Utils.ServerUtil;
import nl.hnogames.domoticzapi.Utils.SessionUtil;
import nl.hnogames.domoticzapi.Utils.UsefulBits;
import nl.hnogames.domoticzapi.Utils.SignInNeededException;
import nl.hnogames.domoticzapi.Utils.LoginGate;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import android.util.Base64;
import nl.hnogames.domoticzapi.Utils.TwoFactor;
import nl.hnogames.domoticzapi.Utils.VirtualDeviceReplies;
import nl.hnogames.domoticzapi.Utils.VolleyUtil;

public class Domoticz {
    public static final int batteryLevelMax = 100;
    public static final int signalLevelMax = 12;
    public static final int DOMOTICZ_FAKE_ID = 99999;
    public static final String HIDDEN_CHARACTER = "$";
    private static final String TAG = "DomoticzAPI";
    private final SessionUtil mSessionUtil;
    private final DomoticzUrls mDomoticzUrls;
    private final RequestQueue queue;
    private ServerUtil mServerUtil;
    private final HomeNetwork mHomeNetwork = new HomeNetwork(this::createWifi);
    private Context mContext;
    private boolean freshRequests;
    private boolean pinned;
    /** How the user name of a login is written. Replaced by tests, which have no android.util.Base64. */
    private LoginHeaders.Encoder userNameEncoder = bytes -> Base64.encodeToString(bytes, Base64.DEFAULT);

    public Domoticz(Context mContext, RequestQueue queue) {
        this.mContext = mContext;
        this.queue = queue;
        this.mSessionUtil = new SessionUtil(mContext);
        this.mServerUtil = new ServerUtil(mContext);
        this.mDomoticzUrls = new DomoticzUrls(this);
    }

    /**
     * Instance pinned to one server: uses an in-memory pinned ServerUtil (never touches the app's
     * active server) and a SessionUtil scoped to the server's unique id.
     */
    public Domoticz(Context mContext, RequestQueue queue, ServerInfo pinned) {
        this(mContext, queue, pinned, pinned.getServerUniqueId());
    }

    /**
     * Like {@link #Domoticz(Context, RequestQueue, ServerInfo)} with an explicit session scope
     * (the SID_/CookieExpire_ key suffix), for callers that need a scope that does not change when
     * the server's unique id is generated or changes.
     */
    public Domoticz(Context mContext, RequestQueue queue, ServerInfo pinned, String sessionScope) {
        this.mContext = mContext;
        this.queue = queue;
        this.mSessionUtil = new SessionUtil(mContext, sessionScope);
        this.mServerUtil = new ServerUtil(mContext, pinned);
        this.pinned = true;
        this.mDomoticzUrls = new DomoticzUrls(this);
    }

    Domoticz(RequestQueue queue, ServerUtil serverUtil, SessionUtil sessionUtil, LoginHeaders.Encoder userNameEncoder) {
        this.queue = queue;
        this.mSessionUtil = sessionUtil;
        this.mServerUtil = serverUtil;
        this.userNameEncoder = userNameEncoder;
        this.mDomoticzUrls = new DomoticzUrls(this);
    }

    /**
     * Every request of this instance comes from the server: never from the cache, nor shared with an equal one that
     * is under way, which may carry another login.
     */
    public void setFreshRequests(boolean freshRequests) {
        this.freshRequests = freshRequests;
    }

    public ServerUtil getServerUtil() {
        return mServerUtil;
    }

    public SessionUtil getSessionUtil() {
        return mSessionUtil;
    }

    public boolean isUserOnLocalWifi() {
        return mHomeNetwork.isLocal(getServerUtil().getActiveServer());
    }

    private HomeNetwork.Wifi createWifi() {
        final PhoneConnectionUtil phone = new PhoneConnectionUtil(mContext);
        return new HomeNetwork.Wifi() {
            @Override
            public boolean isConnected() {
                return phone.isWifiConnected();
            }

            @Override
            public String currentSsid() {
                return phone.getCurrentSsid();
            }
        };
    }

    public boolean isConnectionDataComplete(ServerInfo server) {
        boolean result = true;
        HashMap<String, String> stringHashMap = new HashMap<>();
        stringHashMap.put("Server name", server.getServerName());
        stringHashMap.put("Domoticz local URL", server.getLocalServerUrl());
        stringHashMap.put("Domoticz local port", server.getLocalServerPort());
        if (!getServerUtil().getActiveServer().getUseOnlyLocal()) {
            stringHashMap.put("Domoticz remote URL", server.getRemoteServerUrl());
            stringHashMap.put("Domoticz remote port", server.getRemoteServerPort());
        }
        for (Map.Entry<String, String> entry : stringHashMap.entrySet()) {
            if (UsefulBits.isEmpty(entry.getValue())) {
                result = false;
                break;
            }
        }
        return result;
    }

    public String isConnectionDataComplete(ServerInfo server, boolean validatePorts) {
        HashMap<String, String> stringHashMap = new HashMap<>();
        stringHashMap.put("Server name", server.getServerName());
        stringHashMap.put("Domoticz local URL", server.getLocalServerUrl());
        if (!getServerUtil().getActiveServer().getUseOnlyLocal())
            stringHashMap.put("Domoticz remote URL", server.getRemoteServerUrl());
        if (validatePorts) {
            stringHashMap.put("Domoticz local port", server.getLocalServerPort());
            if (!getServerUtil().getActiveServer().getUseOnlyLocal())
                stringHashMap.put("Domoticz remote port", server.getRemoteServerPort());
        }
        for (Map.Entry<String, String> entry : stringHashMap.entrySet()) {
            if (UsefulBits.isEmpty(entry.getValue())) {
                return (entry.getKey() + " is empty");
            }
        }
        return null;
    }

    /** True for an address that starts with "http:" or "https:"; a host name may start with "http". */
    public static boolean hasScheme(String url) {
        return url.regionMatches(true, 0, "http:", 0, 5) || url.regionMatches(true, 0, "https:", 0, 6);
    }

    public boolean isUrlValid(ServerInfo server) {
        boolean result = true;
        HashMap<String, String> stringHashMap = new HashMap<>();
        stringHashMap.put("Domoticz local URL", server.getLocalServerUrl());
        stringHashMap.put("Domoticz remote URL", server.getRemoteServerUrl());
        for (Map.Entry<String, String> entry : stringHashMap.entrySet()) {
            if (hasScheme(entry.getValue())) {
                result = false;
                break;
            }
        }
        return result;
    }

    public boolean isOnOffSwitch(DevicesInfo testSwitch) {
        if (testSwitch.getSwitchTypeVal() <= 0 && testSwitch.getSwitchType() == null)
            return false;

        switch (testSwitch.getSwitchTypeVal()) {
            case DomoticzValues.Device.Type.Value.ON_OFF:
            case DomoticzValues.Device.Type.Value.MEDIAPLAYER:
            case DomoticzValues.Device.Type.Value.X10SIREN:
            case DomoticzValues.Device.Type.Value.DOORCONTACT:
            case DomoticzValues.Device.Type.Value.BLINDPERCENTAGE:
            case DomoticzValues.Device.Type.Value.BLINDVENETIAN:
            case DomoticzValues.Device.Type.Value.BLINDVENETIANUS:
            case DomoticzValues.Device.Type.Value.BLINDS:
            case DomoticzValues.Device.Type.Value.DIMMER:
                return true;
        }

        if (DomoticzValues.Scene.Type.GROUP.equals(testSwitch.getType()))
            return true;
        return false;
    }

    public boolean isOnOffScene(SceneInfo testSwitch) {
        if (DomoticzValues.Scene.Type.GROUP.equals(testSwitch.getType())) {
            return true;
        }
        return false;
    }

    public List<Integer> getSupportedSwitchesValues() {
        List<Integer> switchesSupported = new ArrayList<>();
        switchesSupported.add(DomoticzValues.Device.Type.Value.ON_OFF);
        switchesSupported.add(DomoticzValues.Device.Type.Value.DIMMER);
        switchesSupported.add(DomoticzValues.Device.Type.Value.BLINDPERCENTAGE);
        switchesSupported.add(DomoticzValues.Device.Type.Value.BLINDPERCENTAGESTOP);
        switchesSupported.add(DomoticzValues.Device.Type.Value.BLINDSTOP);
        switchesSupported.add(DomoticzValues.Device.Type.Value.BLINDVENETIAN);
        switchesSupported.add(DomoticzValues.Device.Type.Value.BLINDVENETIANUS);
        switchesSupported.add(DomoticzValues.Device.Type.Value.BLINDS);
        switchesSupported.add(DomoticzValues.Device.Type.Value.MOTION);
        switchesSupported.add(DomoticzValues.Device.Type.Value.CONTACT);
        switchesSupported.add(DomoticzValues.Device.Type.Value.PUSH_ON_BUTTON);
        switchesSupported.add(DomoticzValues.Device.Type.Value.PUSH_OFF_BUTTON);
        switchesSupported.add(DomoticzValues.Device.Type.Value.MEDIAPLAYER);
        switchesSupported.add(DomoticzValues.Device.Type.Value.SMOKE_DETECTOR);
        switchesSupported.add(DomoticzValues.Device.Type.Value.X10SIREN);
        switchesSupported.add(DomoticzValues.Device.Type.Value.DUSKSENSOR);
        switchesSupported.add(DomoticzValues.Device.Type.Value.DOORCONTACT);
        switchesSupported.add(DomoticzValues.Device.Type.Value.DOORLOCK);
        switchesSupported.add(DomoticzValues.Device.Type.Value.DOORLOCKINVERTED);
        switchesSupported.add(DomoticzValues.Device.Type.Value.DOORBELL);
        switchesSupported.add(DomoticzValues.Device.Type.Value.SECURITY);
        switchesSupported.add(DomoticzValues.Device.Type.Value.SELECTOR);
        return switchesSupported;
    }

    public List<String> getSupportedSwitchesNames() {
        List<String> switchesSupported = new ArrayList<>();
        switchesSupported.add(DomoticzValues.Device.Type.Name.ON_OFF);
        switchesSupported.add(DomoticzValues.Device.Type.Name.DIMMER);
        switchesSupported.add(DomoticzValues.Device.Type.Name.BLINDVENETIAN);
        switchesSupported.add(DomoticzValues.Device.Type.Name.BLINDVENETIANUS);
        switchesSupported.add(DomoticzValues.Device.Type.Name.BLINDPERCENTAGE);
        switchesSupported.add(DomoticzValues.Device.Type.Name.BLINDPERCENTAGESTOP);
        switchesSupported.add(DomoticzValues.Device.Type.Name.BLINDSTOP);
        switchesSupported.add(DomoticzValues.Device.Type.Name.BLINDS);
        switchesSupported.add(DomoticzValues.Device.Type.Name.PUSH_ON_BUTTON);
        switchesSupported.add(DomoticzValues.Device.Type.Name.PUSH_OFF_BUTTON);
        switchesSupported.add(DomoticzValues.Device.Type.Name.CONTACT);
        switchesSupported.add(DomoticzValues.Device.Type.Name.MOTION);
        switchesSupported.add(DomoticzValues.Device.Type.Name.MEDIAPLAYER);
        switchesSupported.add(DomoticzValues.Device.Type.Name.SMOKE_DETECTOR);
        switchesSupported.add(DomoticzValues.Device.Type.Name.X10SIREN);
        switchesSupported.add(DomoticzValues.Device.Type.Name.DUSKSENSOR);
        switchesSupported.add(DomoticzValues.Device.Type.Name.DOORLOCK);
        switchesSupported.add(DomoticzValues.Device.Type.Name.DOORLOCKINVERTED);
        switchesSupported.add(DomoticzValues.Device.Type.Name.DOORCONTACT);
        switchesSupported.add(DomoticzValues.Device.Type.Name.DOORBELL);
        switchesSupported.add(DomoticzValues.Device.Type.Name.SECURITY);
        switchesSupported.add(DomoticzValues.Device.Type.Name.SELECTOR);
        switchesSupported.add(DomoticzValues.Device.Type.Name.EVOHOME);
        return switchesSupported;
    }

    public String getErrorMessage(Exception error) {
        return new VolleyUtil(mContext).getErrorMessage(error);
    }

    public String getUserCredentials(String credential) {
        if (credential.equals(Authentication.USERNAME)
                || credential.equals(Authentication.PASSWORD)) {

            // a login which could not be read is tried again, so an instance which lives long recovers
            getServerUtil().openActiveLogin();
            String username, password;
            if (isUserOnLocalWifi()) {
                username = getServerUtil().getActiveServer().getLocalServerUsername();
                password = getServerUtil().getActiveServer().getLocalServerPassword();
            } else {
                username = getServerUtil().getActiveServer().getRemoteServerUsername();
                password = getServerUtil().getActiveServer().getRemoteServerPassword();
            }
            HashMap<String, String> credentials = new HashMap<>();
            credentials.put(Authentication.USERNAME, username);
            credentials.put(Authentication.PASSWORD, password);
            return credentials.get(credential);
        } else return "";
    }

    /**
     * Get's the version of the update (if available)
     *
     * @param receiver to get the callback on
     */
    public void getUserAuthenticationRights(LoginReceiver receiver) {
        LoginParser parser = new LoginParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.AUTH);
        GetRequest(parser, url, true);
    }

    /** {@link #getUserAuthenticationRights}, never from the cache. */
    public void getUserRightsFresh(LoginReceiver receiver) {
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.AUTH);
        GetRequest(new LoginParser(receiver), url, true, false, true);
    }

    public void setUserCredentials(String username, String password) {
        if (!UsefulBits.isEmpty(username) && !UsefulBits.isEmpty(password)) {
            mServerUtil.openActiveLogin();
            ServerInfo server = mServerUtil.getActiveServer();
            // a typed password drops the unreadable login, and the password of the other side with it
            boolean both = server.hasUnreadableLogin() && !server.getIsLocalServerAddressDifferent();
            boolean local = isUserOnLocalWifi();
            if (local || both) {
                server.setLocalServerUsername(username);
                server.setLocalServerPassword(password);
            }
            if (!local || both) {
                server.setRemoteServerUsername(username);
                server.setRemoteServerPassword(password);
            }
            mServerUtil.saveDomoticzServers(true);
        }
    }

    public void AddLog(String message, setCommandReceiver receiver) {
        setCommandParser parser = new setCommandParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Set.LOG);
        url = url + encodeQueryValue(message == null ? "" : message);
        CommandRequest(parser, url);
    }

    public void GetNotificationSystems(NotificationTypesReceiver receiver) {
        NotificationTypesParser parser = new NotificationTypesParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.NOTIFICATIONTYPES);
        GetRequest(parser, url, true);
    }

    public void SendNotification(String Subject, String Body, String SubSystem, SendNotificationReceiver receiver) {
        SendNotificationParser parser = new SendNotificationParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.SEND_NOTIFICATION);
        url += notificationQuery(Subject, Body, SubSystem);
        CommandRequest(parser, url);
    }

    /**
     * Register you device on Domoticz
     *
     * @param DeviceId UUID of the device
     * @param SenderId sender id from the Google services
     * @param receiver to get the callback on
     */
    public void AddMobileDevice(String DeviceId, String SenderId, MobileDeviceReceiver receiver) {
        MobileDeviceParser parser = new MobileDeviceParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.ADD_MOBILE_DEVICE);
        url += "&uuid=" + DeviceId;
        url += "&senderid=" + SenderId;
        url += "&name=" + Build.MODEL.replace(" ", "");
        url += "&devicetype=Android" + Build.VERSION.SDK_INT;
        // the URL carries the push token: never cached, see RequestUtil
        GetRequest(parser, url, true, false, true);
    }

    /**
     * Clean previous sender id's on Domoticz
     *
     * @param DeviceId UUID of the device
     * @param receiver to get the callback on
     */
    public void CleanMobileDevice(String DeviceId, MobileDeviceReceiver receiver) {
        MobileDeviceParser parser = new MobileDeviceParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.CLEAN_MOBILE_DEVICE);
        url += "&uuid=" + DeviceId;

        GetRequest(parser, url, true);
    }

    /**
     * Get the sunrise info from the server
     *
     * @param receiver to get the callback on
     */
    public void getSunRise(SunRiseReceiver receiver) {
        SunRiseParser parser = new SunRiseParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.SUNRISE);
        GetRequest(parser, url, true);
    }

    /**
     * Like {@link #getSunRise}, never answered from the cache: for a decision that needs the server's time now.
     */
    public void getSunRiseFresh(SunRiseReceiver receiver) {
        SunRiseParser parser = new SunRiseParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.SUNRISE);
        GetRequest(parser, url, true, false, true);
    }

    /**
     * Get's version of the Domoticz server
     *
     * @param receiver to get the callback on
     */
    public void getServerVersion(VersionReceiver receiver) {
        VersionParser parser = new VersionParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.VERSION);
        GetRequest(parser, url, true);
    }

    public String getSnapshotUrl(CameraInfo camera) {
        return getSnapshotUrl(camera.getIdx());
    }

    public String getSnapshotUrl(int idx) {
        return mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.CAMERA) + idx;
    }

    /**
     * Get's the version of the update (if available)
     *
     * @param receiver to get the callback on
     */
    public void getUpdate(UpdateVersionReceiver receiver) {
        UpdateVersionParser parser = new UpdateVersionParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.UPDATE);
        GetRequest(parser, url, true);
    }

    /**
     * Get's if the update is downloaded and ready
     *
     * @param receiver to get the callback on
     */
    public void getDownloadUpdate(DownloadUpdateServerReceiver receiver) {
        DownloadUpdateParser parser = new DownloadUpdateParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.UPDATE_DOWNLOAD_UPDATE);
        GetRequest(parser, url, true);
    }

    /**
     * Download the update file
     *
     * @param receiver to get the callback on
     */
    public void getUpdateDownloadReady(UpdateDownloadReadyReceiver receiver) {
        UpdateDownloadReadyParser parser = new UpdateDownloadReadyParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.UPDATE_DOWNLOAD_READY);
        GetRequest(parser, url, true);
    }

    /**
     * Gives the Domoticz server the command to install the latest update (if downloaded)
     *
     * @param receiver to get the callback on
     */
    public void updateDomoticzServer(@Nullable UpdateDomoticzServerReceiver receiver) {
        UpdateDomoticzServerParser parser = new UpdateDomoticzServerParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.UPDATE_DOMOTICZ_SERVER);
        CommandRequest(parser, url);
    }

    /** The login of a screen which starts. A session made with a two-factor code is kept. */
    public void checkLogin(LoginReceiver loginReceiver) {
        String server = serverName();
        TwoFactor.State state = mSessionUtil.getSecondFactor(server);
        if (state == TwoFactor.State.SESSION) mSessionUtil.adoptSession(server);
        if (TwoFactor.keepsSession(state, !mSessionUtil.getSessionCookie().isEmpty())) {
            loginReceiver.OnReceive(new LoginInfo());
            return;
        }
        logIn(loginReceiver);
    }

    private String serverName() {
        ServerInfo server = getServerUtil().getActiveServer();
        return server == null || server.getServerName() == null ? "" : server.getServerName();
    }

    private void logIn(final LoginReceiver loginReceiver) {
        final String server = serverName();
        LoginReceiver judged = new LoginReceiver() {
            @Override
            public void OnReceive(LoginInfo info) {
                loggedIn(server, info);
                loginReceiver.OnReceive(info);
            }

            @Override
            public void onError(Exception error) {
                loginReceiver.onError(error);
            }
        };
        postLogin(null, judged, new LoginParser(judged), null);
    }

    /** Keeps what a login without a code told about [server]. */
    private void loggedIn(String server, LoginInfo info) {
        TwoFactor.State before = mSessionUtil.getSecondFactor(server);
        TwoFactor.State after = TwoFactor.afterLogin(before, info.getStatus(), info.getRequire2FA());
        boolean success = "OK".equalsIgnoreCase(info.getStatus()) && !info.getRequire2FA();
        // the stored state, as an expired "needed" reads as none
        boolean settles = mSessionUtil.isSignInAwaited(server) && success;
        if (after != before || settles) setSecondFactor(server, after);
    }

    private void setSecondFactor(String server, TwoFactor.State state) {
        boolean awaited = mSessionUtil.isSignInAwaited(server);
        mSessionUtil.setSecondFactor(server, state);
        TwoFactor.Listener listener = TwoFactor.listener;
        if (awaited && state != TwoFactor.State.NEEDED && listener != null) listener.onSettled(server);
    }

    /**
     * Logs in with a two-factor [code] and asks for a long session. The code is only sent, never kept or logged.
     */
    public void signIn(String code, final TwoFactor.SignInReceiver receiver) {
        if (BasicOrigins.sendOnLogin(mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.CHECKLOGIN))) {
            sendCode(code, receiver);
            return;
        }
        // a new process does not know yet what the address asks for, and a code is only sent once: a login without
        // one finds that out first
        final AtomicBoolean sent = new AtomicBoolean();
        LoginReceiver learnt = new LoginReceiver() {
            @Override
            public void OnReceive(LoginInfo info) {
                if (sent.compareAndSet(false, true)) sendCode(code, receiver);
            }

            @Override
            public void onError(Exception error) {
                if (sent.compareAndSet(false, true)) sendCode(code, receiver);
            }
        };
        postLogin(null, learnt, new LoginParser(learnt), null);
    }

    private void sendCode(String code, final TwoFactor.SignInReceiver receiver) {
        final String server = serverName();
        final AtomicBoolean session = new AtomicBoolean();
        postLogin(code, new LoginReceiver() {
            @Override
            public void OnReceive(LoginInfo info) {
                TwoFactor.CodeResult result = TwoFactor.judge(info.getStatus(), info.getRequire2FA());
                // a trusted network says OK without giving a session
                if (result == TwoFactor.CodeResult.SIGNED_IN)
                    setSecondFactor(server, session.get() ? TwoFactor.State.SESSION : TwoFactor.State.NONE);
                receiver.onResult(result);
            }

            @Override
            public void onError(Exception error) {
                receiver.onResult(TwoFactor.judgeError(error));
            }
        }, null, () -> session.set(true));
    }

    private SignInNeededException signInNeeded(String server) {
        TwoFactor.Listener listener = TwoFactor.listener;
        if (listener != null) listener.onSignInNeeded(server, pinned);
        return new SignInNeededException();
    }

    /** Whether a session was stored since a request which sent [cookie]. */
    private boolean signedInSince(String cookie) {
        String stored = mSessionUtil.getSessionCookie();
        return !stored.isEmpty() && !stored.equals(cookie);
    }

    /** Which server, user and address a request is meant for. */
    private String address() {
        return serverName() + '\n' + getUserCredentials(Authentication.USERNAME) + '\n'
                + mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.CHECKLOGIN);
    }

    /**
     * Logs in again for a failed request, or says why not. [resend] runs when the request can be sent again. Requests
     * which fail while a login runs share its answer. Nothing is sent again once [sentTo] is no longer the address in
     * use: the request would carry another server's login.
     */
    private void logInAgain(RequestUtil.Attempt attempt, Exception error, final String sentTo,
                            final JSONParserInterface parser, final Runnable resend) {
        if (!sentTo.equals(address())) {
            if (parser != null)
                parser.onError(error);
            return;
        }
        final String server = serverName();
        // a refusal followed by something else, a timeout say, is not known to be one
        final boolean refused = attempt.wasRefused() && RequestRules.isSessionRefused(error);
        final boolean mayLogIn = login().mayLogIn();
        if (mayLogIn && refused && signedInSince(attempt.cookie())) {
            resend.run();
            return;
        }
        // there is no password to log in with, and a code would not replace it: nobody is asked for one
        if (refused && getServerUtil().getActiveServer().hasUnreadableLogin()) {
            TwoFactor.Listener listener = TwoFactor.listener;
            if (listener != null) listener.onLoginUnreadable();
            if (parser != null)
                parser.onError(new SignInNeededException());
            return;
        }
        TwoFactor.OnFailure next = TwoFactor.onFailure(mSessionUtil.getSecondFactor(server), refused);
        if (!mayLogIn || next != TwoFactor.OnFailure.LOG_IN) {
            Exception told = next == TwoFactor.OnFailure.SIGN_IN_NEEDED ? signInNeeded(server) : error;
            if (parser != null)
                parser.onError(told);
            return;
        }

        final String key = mSessionUtil.sessionKey() + '\n'
                + mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.CHECKLOGIN) + '\n'
                + getUserCredentials(Authentication.USERNAME);
        boolean first = LoginGate.enter(key, (needsCode, failure) -> {
            if (failure != null || !sentTo.equals(address())) {
                if (parser != null)
                    parser.onError(failure != null ? failure : error);
            } else if (!needsCode || !refused || signedInSince(attempt.cookie())) {
                resend.run();
            } else {
                setSecondFactor(server, TwoFactor.State.NEEDED);
                Exception told = signInNeeded(server);
                if (parser != null)
                    parser.onError(told);
            }
        });
        if (!first) return;

        LoginReceiver answer = new LoginReceiver() {
            @Override
            public void OnReceive(LoginInfo info) {
                // one which asks for a code is judged by each waiting request
                if (!info.getRequire2FA()) loggedIn(server, info);
                LoginGate.release(key, info.getRequire2FA(), null);
            }

            @Override
            public void onError(Exception failure) {
                LoginGate.release(key, false, failure);
            }
        };
        try {
            postLogin(null, answer, new LoginParser(answer), null);
        } catch (RuntimeException e) {
            // nobody may be left waiting
            if (!LoginGate.release(key, false, e)) throw e;
        }
    }

    /** [parser] gets the reply of a login without a code, where a failed one still counts for basic auth. */
    private void postLogin(String code, LoginReceiver receiver, LoginParser parser, Runnable onSessionCookie) {
        if (!login().mayLogIn()) {
            receiver.OnReceive(new LoginInfo());
            return;
        }
        String baseUsername = getUserCredentials(Authentication.USERNAME);
        String basePassword = getUserCredentials(Authentication.PASSWORD);
        if (UsefulBits.isEmpty(baseUsername) || UsefulBits.isEmpty(basePassword)) {
            receiver.OnReceive(new LoginInfo());
            return;
        }

        String username = userNameEncoder.base64(getUserCredentials(Authentication.USERNAME)
                .getBytes(StandardCharsets.UTF_8));
        String password = UsefulBits.getMd5String(getUserCredentials(Authentication.PASSWORD));
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.CHECKLOGIN);
        Log.v(TAG, "Url: " + LogRedactor.redactUrl(url));

        Map<String, String> params = new HashMap<>();
        try {
            params.put("username", URLEncoder.encode(username, "UTF-8"));
            params.put("password", URLEncoder.encode(password, "UTF-8"));
            if (code == null) {
                LoginPostRequest(parser, url, params);
            } else {
                params.put("2fatotp", URLEncoder.encode(code, "UTF-8"));
                params.put("rememberme", "true");
                CodePostRequest(receiver, url, params, onSessionCookie);
            }
        } catch (Exception e) {
            receiver.onError(e);
        }
    }

    /**
     * Asks the server whether [username] has [password]. The session and the second factor of the one signed in stay as
     * they are: no session cookie is sent and none is kept. A server which asks for a second code has found the password
     * right.
     */
    public void checkPassword(String username, String password, PasswordCheckReceiver receiver) {
        if (UsefulBits.isEmpty(username) || UsefulBits.isEmpty(password)) {
            receiver.onChecked(PasswordCheckReceiver.Result.WRONG);
            return;
        }
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.CHECKLOGIN);
        Map<String, String> params = new HashMap<>();
        try {
            params.put("username", URLEncoder.encode(
                    userNameEncoder.base64(username.getBytes(StandardCharsets.UTF_8)), "UTF-8"));
            params.put("password", URLEncoder.encode(UsefulBits.getMd5String(password), "UTF-8"));
        } catch (UnsupportedEncodingException e) {
            receiver.onChecked(PasswordCheckReceiver.Result.UNREACHABLE);
            return;
        }
        RequestUtil.makeLoginRequest(new VolleyErrorListener() {
            @Override
            public void onDone(JSONObject response) {
                // no status: whatever answered was not Domoticz
                if (response == null)
                    receiver.onChecked(PasswordCheckReceiver.Result.UNREACHABLE);
                else
                    receiver.onChecked("OK".equals(response.optString(DomoticzValues.Json.Field.STATUS))
                            ? PasswordCheckReceiver.Result.CORRECT : PasswordCheckReceiver.Result.WRONG);
            }

            @Override
            public void onError(Exception error) {
                receiver.onChecked(TwoFactor.judgeError(error) == TwoFactor.CodeResult.WRONG
                        ? PasswordCheckReceiver.Result.WRONG : PasswordCheckReceiver.Result.UNREACHABLE);
            }
        // no second try with Basic: it would send a wrong password again, readable over http
        }, url, params, mSessionUtil, LoginHeaders.password(username, password).keepingNoSession(), queue, false,
                () -> {
                });
    }

    public void getSwitchLogs(int idx, SwitchLogReceiver switchesReceiver) {
        SwitchLogParser parser = new SwitchLogParser(switchesReceiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.SWITCHLOG) + idx;
        GetResultRequest(parser, url, true);
    }

    public void getTextLogs(int idx, SwitchLogReceiver switchesReceiver) {
        SwitchLogParser parser = new SwitchLogParser(switchesReceiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.TEXTLOG) + idx;

        GetResultRequest(parser,
                url, true);
    }

    public void getSceneLogs(int idx, SwitchLogReceiver switchesReceiver) {
        SwitchLogParser parser = new SwitchLogParser(switchesReceiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.SCENELOG) + idx;
        GetResultRequest(parser,
                url, true);
    }

    public void getScenes(ScenesReceiver receiver) {
        ScenesParser parser = new ScenesParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.SCENES);
        GetResultRequest(parser,
                url, true);
    }

    public void getScene(ScenesReceiver receiver, int idx) {
        ScenesParser parser = new ScenesParser(receiver, idx);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.SCENES);
        GetResultRequest(parser,
                url, true);
    }

    public void getPlans(PlansReceiver receiver) {
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.PLANS);
        GetResultRequest(plansParser(receiver),
                url, true);
    }

    /** A {@link PlanParser} for which a server without any plan (no "result" member) is an empty list, not an error. */
    static JSONParserInterface plansParser(PlansReceiver receiver) {
        final PlanParser planParser = new PlanParser(receiver);
        return new JSONParserInterface() {
            @Override
            public void parseResult(String result) {
                planParser.parseResult(result);
            }

            @Override
            public void onError(Exception error) {
                if (isMissingResult(error))
                    receiver.OnReceivePlans(new ArrayList<>());
                else
                    planParser.onError(error);
            }
        };
    }

    public void getCameras(CameraReceiver receiver) {
        CameraParser parser = new CameraParser(receiver, this);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.CAMERAS);

        GetResultRequest(parser,
                url, true);
    }

    public void getSwitchTimers(int idx, SwitchTimerReceiver switchesReceiver, boolean isScene) {
        SwitchTimerParser parser = new SwitchTimerParser(switchesReceiver);
        String url = mDomoticzUrls.constructGetUrl(isScene ? DomoticzValues.Json.Url.Request.SCENETIMER : DomoticzValues.Json.Url.Request.SWITCHTIMER) + idx;

        GetResultRequest(parser, url, true);
    }

    /** The Json.Url.Request code of the command that sets a switch or scene timer active or inactive. */
    static int timerActiveRequest(boolean scene, boolean active) {
        if (scene) {
            return active ? DomoticzValues.Json.Url.Request.ENABLE_SCENE_TIMER : DomoticzValues.Json.Url.Request.DISABLE_SCENE_TIMER;
        }
        return active ? DomoticzValues.Json.Url.Request.ENABLE_TIMER : DomoticzValues.Json.Url.Request.DISABLE_TIMER;
    }

    public void setTimerActive(int timerIdx, boolean scene, boolean active, setCommandReceiver receiver) {
        setCommandParser parser = new setCommandParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(timerActiveRequest(scene, active)) + timerIdx;
        CommandRequest(parser, url);
    }

    /** The query that follows the setused path for saving the colour ranges of a device; the device always stays in use (used=true). */
    /** Query of setDeviceUsed. [extraParams] is already a piece of query. */
    static String deviceUsedQuery(int idx, String name, String description, String extraParams) {
        return idx + "&name=" + encodeQueryValue(name == null ? "" : name)
                + "&description=" + encodeQueryValue(description == null ? "" : description)
                + (extraParams == null ? "" : extraParams)
                + "&used=true";
    }

    static String colorRangesQuery(int idx, String name, String description, String color) {
        return idx + "&name=" + encodeQueryValue(name == null ? "" : name)
                + "&description=" + encodeQueryValue(description == null ? "" : description)
                + "&color=" + encodeQueryValue(color == null ? "" : color)
                + "&used=true";
    }

    /** Saves the colour ranges (the Color field) of a device with the device-edit call; an empty [colorJson] clears them. Needs admin rights. */
    public void setColorRanges(int idx, String name, String description, String colorJson, setCommandReceiver receiver) {
        setCommandParser parser = new setCommandParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.SET_COLOR_RANGES)
                + colorRangesQuery(idx, name, description, colorJson);
        CommandRequest(parser, url);
    }

    public void getNotifications(int idx, NotificationReceiver notificationReceiver) {
        NotificationsParser parser = new NotificationsParser(notificationReceiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.NOTIFICATIONS) + idx;

        GetResultRequest(parser,
                url, true);
    }

    static String notificationQuery(String subject, String body, String subSystem) {
        return "&subject=" + encodeQueryValue(subject == null ? "" : subject)
                + "&body=" + encodeQueryValue(body == null ? "" : body)
                + "&subsystem=" + encodeQueryValue(subSystem == null ? "" : subSystem);
    }

    static String userVariableQuery(int idx, String name, String type, String value) {
        return "&idx=" + idx
                + "&vname=" + encodeQueryValue(name == null ? "" : name)
                + "&vtype=" + type
                + "&vvalue=" + encodeQueryValue(value == null ? "" : value);
    }

    static String virtualHardwareQuery(String name) {
        return "&name=" + encodeQueryValue(name == null ? "" : name);
    }

    static String virtualDeviceQuery(int hardwareIdx, String name, int mappedType, String options) {
        String query = "&idx=" + hardwareIdx
                + "&sensorname=" + encodeQueryValue(name == null ? "" : name)
                + "&sensormappedtype=0x" + Integer.toHexString(mappedType).toUpperCase(Locale.ROOT);
        if (options != null && !options.isEmpty())
            query += "&sensoroptions=" + encodeQueryValue(options);
        return query;
    }

    /** No battery or rssi: a low phone battery would be reported for every one of the phone's devices. */
    static String deviceUpdateQuery(int idx, int nvalue, String svalue) {
        return "&idx=" + idx
                + "&nvalue=" + nvalue
                + "&svalue=" + encodeQueryValue(svalue == null ? "" : svalue);
    }

    /** Adds hardware for virtual devices; answers with its idx. */
    public void addVirtualHardware(String name, NewIdxReceiver receiver) {
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.ADD_VIRTUAL_HARDWARE)
                + virtualHardwareQuery(name);
        // not logged: the name can be a person's
        CommandRequest(new NewIdxParser(receiver, "addhardware"), url);
    }

    /**
     * Adds a virtual device to such hardware; answers with its idx.
     *
     * @param mappedType type and sub type in one number, as Domoticz's createdevice takes it
     * @param options    the options of the type ("1;km" for a custom sensor), or null
     */
    public void createVirtualDevice(int hardwareIdx, String name, int mappedType, String options,
                                    NewIdxReceiver receiver) {
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.CREATE_DEVICE)
                + virtualDeviceQuery(hardwareIdx, name, mappedType, options);
        CommandRequest(new NewIdxParser(receiver, "createdevice"), url);
    }

    /**
     * setused with used=false DELETES a device which has no main device, so this one only ever says used=true.
     */
    static String deviceIconQuery(int idx, String name, int icon) {
        return idx + "&used=true&name=" + encodeQueryValue(name == null ? "" : name) + "&customimage=" + icon;
    }

    static String deviceUnusedQuery(int idx) {
        return idx + "&used=false";
    }

    /** Gives a device its icon and name; it is used afterwards. A status ERR reply is an error. */
    public void setVirtualDeviceIcon(int idx, String name, int icon, setCommandReceiver receiver) {
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.DEVICE_ICON)
                + deviceIconQuery(idx, name, icon);
        requireOkCommand(url, "setused", receiver);
    }

    /** Makes a device "not used" without deleting it. A status ERR reply is an error. */
    public void setVirtualDeviceUnused(int idx, setCommandReceiver receiver) {
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.DEVICE_UNUSED)
                + deviceUnusedQuery(idx);
        requireOkCommand(url, "setdevused", receiver);
    }

    /**
     * Deletes one device and its history. There is no way back: only for a device which the caller has just proven to
     * be its own.
     */
    public void deleteVirtualDevice(int idx, setCommandReceiver receiver) {
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.DEVICE_DELETE) + idx;
        requireOkCommand(url, "deletedevice", receiver);
    }

    /** Deletes hardware with every device in it: only for hardware which was just seen to be empty. */
    public void deleteVirtualHardware(int idx, setCommandReceiver receiver) {
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.HARDWARE_DELETE) + idx;
        requireOkCommand(url, "deletehardware", receiver);
    }

    /** Sets what a device reports. A status ERR reply is an error. */
    public void updateVirtualDevice(int idx, int nvalue, String svalue, setCommandReceiver receiver) {
        updateVirtualDevice(idx, nvalue, svalue, null, null, receiver);
    }

    /**
     * As above. With a requiredOrigin nothing is sent when the request would go to another one, which is told as an
     * {@link AddressChangedException}: which address is used is decided again for every request. Nor is a redirect of
     * the answer followed: that is told as a {@link RedirectedException}. Over plain http such a request only goes
     * where plainHttp says, and without one not at all: a PlainHttpRefusedException, or a Volley error caused by it.
     */
    public void updateVirtualDevice(int idx, int nvalue, String svalue, @Nullable String requiredOrigin,
                                    @Nullable PlainHttpGuard plainHttp, setCommandReceiver receiver) {
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.UPDATE_DEVICE)
                + deviceUpdateQuery(idx, nvalue, svalue);
        if (requiredOrigin != null && !requiredOrigin.equals(originOf(url))) {
            receiver.onError(new AddressChangedException());
            return;
        }
        PlainHttpGuard guard = null;
        if (requiredOrigin != null) {
            if (plainHttp == null && requiredOrigin.startsWith("http:")) {
                receiver.onError(new PlainHttpRefusedException());
                return;
            }
            // https is never asked about: the certificate is checked for the name as always
            guard = plainHttp != null ? plainHttp : host -> {
                throw new PlainHttpRefusedException();
            };
        }
        requireOkCommand(url, "udevice", receiver, guard);
    }

    /** The scheme, host and port which a request would go to now, or null when that cannot be told. */
    @Nullable
    public String currentOrigin() {
        return originOf(mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.UPDATE_DEVICE));
    }

    @Nullable
    static String originOf(@Nullable String url) {
        if (url == null) return null;
        try {
            URL parsed = new URL(url);
            String authority = parsed.getAuthority();
            // nothing which another parser could read as a second host
            if (authority == null || parsed.getHost().isEmpty()
                    || !authority.matches("[\\p{L}\\p{N}._\\-:\\[\\]%]+")) {
                return null;
            }
            int port = parsed.getPort() == -1 ? parsed.getDefaultPort() : parsed.getPort();
            return parsed.getProtocol() + "://" + parsed.getHost().toLowerCase(Locale.ROOT) + ":" + port;
        } catch (MalformedURLException e) {
            return null;
        }
    }

    /** Not logged: values and names are private. */
    private void requireOkCommand(String url, String command, setCommandReceiver receiver) {
        requireOkCommand(url, command, receiver, null);
    }

    private void requireOkCommand(String url, String command, setCommandReceiver receiver,
                                  @Nullable PlainHttpGuard guard) {
        final setCommandParser parser = new setCommandParser(receiver);
        CommandRequest(new JSONParserInterface() {
            @Override
            public void parseResult(String result) {
                try {
                    VirtualDeviceReplies.requireOk(result, command);
                } catch (Exception e) {
                    parser.onError(e);
                    return;
                }
                parser.parseResult(result);
            }

            @Override
            public void onError(Exception error) {
                parser.onError(error);
            }
        }, url, guard);
    }

    /**
     * The hardware of the server, never from the cache. Only idx, name and type are kept: the reply can hold passwords.
     */
    public void getHardwareFresh(HardwareReceiver receiver) {
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.HARDWARE);
        GetResultRequest(new HardwareParser(receiver), url, true, true);
    }

    /**
     * Every device of the server, also unused ones and ones outside the account's "shared devices" selection, never from
     * the cache. Scenes can be among them.
     */
    public void getAllDevicesFresh(DevicesReceiver receiver) {
        getDevicesFresh(receiver, "&used=all");
    }

    private void getDevicesFresh(DevicesReceiver receiver, String which) {
        final DevicesParser devicesParser = new DevicesParser(receiver);
        // without used=all an administrator with a selection is only told about the selected devices
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.DASHBOARD) + which;
        GetResultRequest(new JSONParserInterface() {
            @Override
            public void parseResult(String result) {
                devicesParser.parseResult(result);
            }

            @Override
            public void onError(Exception error) {
                if (isMissingResult(error))
                    receiver.onReceiveDevices(new ArrayList<>());
                else
                    devicesParser.onError(error);
            }
        }, url, true, true);
    }

    /** Without these, hidden devices and those of disabled hardware are left out. */
    private static final String COMPLETE = "&used=all&displayhidden=1&displaydisabled=1";

    /**
     * Like {@link #getAllDevicesFresh}, also hidden devices and those of disabled hardware: the devices of {@code ids},
     * or every device when there are none. For deciding what may be deleted.
     */
    public void getCompleteDevicesFresh(DevicesReceiver receiver, List<Integer> ids) {
        if (ids == null || ids.isEmpty()) {
            getDevicesFresh(receiver, COMPLETE);
        } else {
            getDevicesByIds(receiver, ids, true, COMPLETE);
        }
    }

    private static String encodeQueryValue(String value) {
        return QueryEncoder.encodeQueryValue(value);
    }

    @SuppressWarnings("SpellCheckingInspection")
    public void setSecurityPanelAction(int secStatus,
                                       String seccode,
                                       setCommandReceiver receiver) {

        setCommandParser parser = new setCommandParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.SETSECURITY);
        url += "&secstatus=" + secStatus;
        url += "&seccode=" + (seccode == null ? "" : encodeQueryValue(seccode));

        Log.v(TAG, "Action: " + LogRedactor.redactUrl(url));
        CommandRequest(parser, url);
    }

    @SuppressWarnings("SpellCheckingInspection")
    public void setUserVariableValue(String newValue,
                                     UserVariableInfo var,
                                     setCommandReceiver receiver) {
        setCommandParser parser = new setCommandParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.UPDATEVAR);
        url += userVariableQuery(var.getIdx(), var.getName(), var.getType(), newValue);

        // not logged: a variable can hold a password or other private text
        CommandRequest(parser, url);
    }

    @SuppressWarnings("SpellCheckingInspection")
    public void setAction(int idx,
                          int jsonUrl,
                          int jsonAction,
                          double value,
                          String password,
                          setCommandReceiver receiver) {
        setCommandParser parser = new setCommandParser(receiver);
        String url = mDomoticzUrls.constructSetUrl(jsonUrl, idx, jsonAction, value);
        url += UsefulBits.isEmpty(password) ? "&passcode=" : "&passcode=" + encodeQueryValue(password);

        Log.v(TAG, "Action: " + LogRedactor.redactUrl(url));
        CommandRequest(parser, url);
    }

    @SuppressWarnings("SpellCheckingInspection")
    public void setAction(int idx,
                          int jsonUrl,
                          int jsonAction,
                          int value,
                          String password,
                          setCommandReceiver receiver) {
        setCommandParser parser = new setCommandParser(receiver);
        String url = mDomoticzUrls.constructSetUrl(jsonUrl, idx, jsonAction, value);
        url += UsefulBits.isEmpty(password) ? "&passcode=" : "&passcode=" + encodeQueryValue(password);

        Log.v(TAG, "Action: " + LogRedactor.redactUrl(url));
        CommandRequest(parser, url);
    }

    @SuppressWarnings("SpellCheckingInspection")
    public void setAction(int idx,
                          int jsonUrl,
                          int jsonAction,
                          double value,
                          setCommandReceiver receiver) {
        setCommandParser parser = new setCommandParser(receiver);
        String url = mDomoticzUrls.constructSetUrl(jsonUrl, idx, jsonAction, value);

        Log.v(TAG, "Action: " + LogRedactor.redactUrl(url));
        CommandRequest(parser, url);
    }

    public void setAction(int idx,
                          int jsonUrl,
                          int jsonAction,
                          int value,
                          setCommandReceiver receiver) {
        setCommandParser parser = new setCommandParser(receiver);
        String url = mDomoticzUrls.constructSetUrl(jsonUrl, idx, jsonAction, value);

        Log.v(TAG, "Action: " + LogRedactor.redactUrl(url));
        CommandRequest(parser, url);
    }

    @SuppressWarnings("SpellCheckingInspection")
    public void setRGBColorAction(int idx,
                                  int jsonUrl,
                                  long hue,
                                  int brightness,
                                  boolean isWhite,
                                  String password,
                                  setCommandReceiver receiver) {
        setCommandParser parser = new setCommandParser(receiver);

        String url = mDomoticzUrls.constructSetUrl(jsonUrl, idx, DomoticzValues.Device.Dimmer.Action.COLOR, 0);
        url = url.replace("%hue%", String.valueOf(hue)).replace("%bright%", String.valueOf(brightness));

        if (isWhite)
            url = url.replace("&iswhite=false", "&iswhite=true");

        if (!UsefulBits.isEmpty(password)) {
            url += "&passcode=" + encodeQueryValue(password);
        }
        Log.v(TAG, "Action: " + LogRedactor.redactUrl(url));
        CommandRequest(parser, url);
    }

    @SuppressWarnings("SpellCheckingInspection")
    public void setColorAction(int idx,
                               String colorJsonEncoded,
                               int brightness,
                               String password,
                               setCommandReceiver receiver) {
        setCommandParser parser = new setCommandParser(receiver);

        String url = mDomoticzUrls.constructSetUrl(DomoticzValues.Json.Url.Set.COLOR, idx, DomoticzValues.Device.Dimmer.Action.COLOR, 0);
        url = url.replace("%bright%", String.valueOf(brightness)).replace("%color%", colorJsonEncoded);

        if (!UsefulBits.isEmpty(password)) {
            url += "&passcode=" + encodeQueryValue(password);
        }
        Log.v(TAG, "Action: " + LogRedactor.redactUrl(url));
        CommandRequest(parser, url);
    }

    @SuppressWarnings("SpellCheckingInspection")
    public void setModalAction(int id,
                               int status, // one of Domoticz.Device.ModalSwitch.Action
                               int action, // behaves like this action == 1 ? 1 : 0
                               String password,
                               setCommandReceiver receiver) {
        String url = mDomoticzUrls.constructSetUrl(DomoticzValues.Json.Url.Set.MODAL_SWITCHES, id, status, 0);
        url += "&action=" + action;

        if (!UsefulBits.isEmpty(password)) {
            url += "&passcode=" + encodeQueryValue(password);
        }
        Log.v(TAG, "Action: " + LogRedactor.redactUrl(url));
        setCommandParser parser = new setCommandParser(receiver);
        CommandRequest(parser, url);
    }

    public void setDeviceUsed(int id,
                              String name,
                              String description,
                              String extraParams,
                              setCommandReceiver receiver) {
        setCommandParser parser = new setCommandParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.SET_DEVICE_USED);
        url += deviceUsedQuery(id, name, description, extraParams);

        Log.v(TAG, "Action: " + LogRedactor.redactUrl(url));
        CommandRequest(parser, url);
    }

    public void getStatus(int idx, StatusReceiver receiver) {
        StatusInfoParser parser = new StatusInfoParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Get.STATUS) + String.valueOf(idx);
        Log.v(TAG, LogRedactor.redactUrl(url));
        GetResultRequest(parser,
                url, true);
    }

    public void getUtilities(UtilitiesReceiver receiver) {
        UtilitiesParser parser = new UtilitiesParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.UTILITIES);
        Log.v(TAG, LogRedactor.redactUrl(url));
        GetResultRequest(parser,
                url, true);
    }

    public void getSettings(SettingsReceiver receiver) {
        SettingsParser parser = new SettingsParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.SETTINGS);
        Log.v(TAG, LogRedactor.redactUrl(url));
        GetRequest(parser,
                url, true);
    }

    public void getConfig(ConfigReceiver receiver) {
        ConfigParser parser = new ConfigParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.CONFIG);
        Log.v(TAG, LogRedactor.redactUrl(url));
        GetRequest(parser, url, true);
    }

    public void getConfigFresh(ConfigReceiver receiver) {
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.CONFIG);
        GetRequest(new ConfigParser(receiver), url, true, false, true);
    }

    /**
     * The location of the server from getforecastconfig, which every account may ask, never from the cache. Newer
     * servers leave it out of getconfig.
     */
    public void getForecastLocationFresh(ServerLocationReceiver receiver) {
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.FORECAST_CONFIG);
        GetRequest(new ForecastLocationParser(receiver), url, true, false, true);
    }

    public void getEnergyDashboard(EnergyDashboardReceiver receiver) {
        EnergyDashboardParser parser = new EnergyDashboardParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.ENERGY_DASHBOARD);
        Log.v(TAG, LogRedactor.redactUrl(url));
        GetRequest(parser, url, true);
    }

    public void getEnergyBalance(String day, boolean series, EnergyBalanceReceiver receiver) {
        EnergyBalanceParser parser = new EnergyBalanceParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.ENERGY_BALANCE)
                + EnergyBalanceInfo.query(day, series);
        Log.v(TAG, LogRedactor.redactUrl(url));
        GetRequest(parser, url, true);
    }

    public void getLanguageStringsFromServer(String language, LanguageReceiver receiver) {
        LanguageParser parser = new LanguageParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.LANGUAGE);
        Log.v(TAG, LogRedactor.redactUrl(url));
        url += language + ".json";
        GetRequest(parser,
                url, true);
    }

    public void getTemperatures(TemperatureReceiver receiver) {
        TemperaturesParser parser = new TemperaturesParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.TEMPERATURE);
        Log.v(TAG, LogRedactor.redactUrl(url));
        GetResultRequest(parser,
                url, true);
    }

    public void getWeathers(WeatherReceiver receiver) {
        WeatherParser parser = new WeatherParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.WEATHER);
        Log.v(TAG, LogRedactor.redactUrl(url));
        GetResultRequest(parser,
                url, true);
    }

    public void getFavorites(DevicesReceiver receiver, int plan, String filter) {
        DevicesParser parser = new DevicesParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.FAVORITES);

        if (filter != null && filter.length() > 0)
            url = url.replace("filter=all", "filter=" + filter);
        if (plan > 0)
            url += "&plan=" + plan;

        Log.v(TAG, LogRedactor.redactUrl(url));
        GetResultRequest(parser, url, true);
    }

    public void getDevices(DevicesReceiver receiver, int plan, String filter) {
        DevicesParser parser = new DevicesParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.DEVICES);

        if (filter != null && filter.length() > 0)
            url = url.replace("filter=all", "filter=" + filter);
        if (plan > 0)
            url += "&plan=" + plan;

        Log.v(TAG, LogRedactor.redactUrl(url));
        GetResultRequest(parser,
                url, true);
    }

    public void getDevice(DevicesReceiver receiver, int idx, boolean scene_or_group) {
        getDevice(receiver, idx, scene_or_group, false);
    }

    /**
     * Like {@link #getDevice}, never answered from the cache: for a decision on what a device is now.
     */
    public void getDeviceFresh(DevicesReceiver receiver, int idx, boolean scene_or_group) {
        getDevice(receiver, idx, scene_or_group, true);
    }

    private void getDevice(DevicesReceiver receiver, int idx, boolean scene_or_group, boolean noCache) {
        DevicesParser parser = new DevicesParser(receiver, idx, scene_or_group);
        // Use rid= to fetch only the single device — much faster than fetching all devices.
        // rid= never returns a scene or group, so those come from the scene list, which the parser filters on idx.
        String url = scene_or_group
                ? mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.SCENES)
                : mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Get.STATUS) + idx;
        Log.i("DEVICE", "url: " + LogRedactor.redactUrl(url));
        GetResultRequest(parser, url, true, noCache);
    }

    /** The device idx of every member of a scene or group. */
    public void getSceneDevices(SceneDevicesReceiver receiver, int sceneIdx) {
        getSceneDevices(receiver, sceneIdx, false);
    }

    /**
     * Like {@link #getSceneDevices}, never answered from the cache.
     */
    public void getSceneDevicesFresh(SceneDevicesReceiver receiver, int sceneIdx) {
        getSceneDevices(receiver, sceneIdx, true);
    }

    private void getSceneDevices(SceneDevicesReceiver receiver, int sceneIdx, boolean noCache) {
        SceneDevicesParser parser = new SceneDevicesParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.SCENE_DEVICES) + sceneIdx;
        GetResultRequest(parser, url, true, noCache);
    }

    /**
     * Fetches multiple devices in a single HTTP request using a comma-separated rid list.
     * Calls {@link DevicesReceiver#onReceiveDevices} with all found devices.
     */
    public void getDevicesByIds(DevicesReceiver receiver, List<Integer> ids) {
        getDevicesByIds(receiver, ids, false);
    }

    /**
     * Like {@link #getDevicesByIds}, never answered from the cache: for a decision on what a device reports now.
     */
    public void getDevicesByIdsFresh(DevicesReceiver receiver, List<Integer> ids) {
        getDevicesByIds(receiver, ids, true);
    }

    /**
     * Like {@link #getDevicesByIdsFresh}, also with devices outside the account's "shared devices" selection: a device
     * the app has just made is not in it.
     */
    public void getOwnDevicesFresh(DevicesReceiver receiver, List<Integer> ids) {
        getDevicesByIds(receiver, ids, true, "&used=all");
    }

    private void getDevicesByIds(DevicesReceiver receiver, List<Integer> ids, boolean noCache) {
        getDevicesByIds(receiver, ids, noCache, "");
    }

    private void getDevicesByIds(DevicesReceiver receiver, List<Integer> ids, boolean noCache, String more) {
        if (ids == null || ids.isEmpty()) {
            receiver.onReceiveDevices(new ArrayList<>());
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(ids.get(i));
        }
        final DevicesParser devicesParser = new DevicesParser(receiver);
        // Domoticz leaves out "result" when none of the ids exists: that is an empty list, not an error
        JSONParserInterface parser = new JSONParserInterface() {
            @Override
            public void parseResult(String result) {
                devicesParser.parseResult(result);
            }

            @Override
            public void onError(Exception error) {
                if (isMissingResult(error))
                    receiver.onReceiveDevices(new ArrayList<>());
                else
                    devicesParser.onError(error);
            }
        };
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Get.STATUS) + sb.toString() + more;
        Log.i("DEVICES_BULK", "url: " + LogRedactor.redactUrl(url));
        GetResultRequest(parser, url, true, noCache);
    }

    public void getLogs(LogsReceiver receiver, int logLevel) {
        LogsParser parser = new LogsParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.LOG) + logLevel;
        Log.i("Logs", "url: " + LogRedactor.redactUrl(url));
        GetResultRequest(parser,
                url, true, true);
    }

    public void getUserVariables(UserVariablesReceiver receiver) {
        UserVariablesParser parser = new UserVariablesParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.USERVARIABLES);
        Log.i("USERVARIABLES", "url: " + LogRedactor.redactUrl(url));
        GetResultRequest(parser,
                url, true, true);
    }

    public void getUsers(UsersReceiver receiver) {
        UsersParser parser = new UsersParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.USERS);
        Log.i("USERS", "url: " + LogRedactor.redactUrl(url));
        // the reply holds the hash of every user's password: not kept in the request cache
        GetResultRequest(parser,
                url, true, true);
    }

    public void LogOff() {
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.LOGOFF);
        mSessionUtil.clearSessionCookie();
        Log.i("LOGOFF", "url: " + LogRedactor.redactUrl(url));
        GetRequest(new LogOffParser(), url, false);
    }

    public void getEvents(EventReceiver receiver) {
        EventsParser parser = new EventsParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.EVENTS);
        Log.i("EVENTS", "url: " + LogRedactor.redactUrl(url));
        GetResultRequest(parser, url, true, true);
    }

    public void getGraphData(int idx, String range, String type, GraphDataReceiver receiver) {
        GraphDataParser parser = new GraphDataParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.GRAPH) + idx;
        url += DomoticzValues.Url.Log.GRAPH_RANGE + range;
        url += DomoticzValues.Url.Log.GRAPH_TYPE + type;
        Log.i("GRAPH", "url: " + LogRedactor.redactUrl(url));
        GetResultRequest(parser, url, true);
    }

    public void getGraphDataForDate(int idx, String range, String type, String date, GraphDataReceiver receiver) {
        GraphDataParser parser = new GraphDataParser(receiver);
        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.GRAPH) + idx;
        url += DomoticzValues.Url.Log.GRAPH_RANGE + range;
        url += DomoticzValues.Url.Log.GRAPH_TYPE + type;
        url += "&date=" + date;
        Log.i("GRAPH", "url: " + LogRedactor.redactUrl(url));
        GetResultRequest(parser, url, true);
    }

    public void getTempGraphData(int idx, String range, int graphType,
                                 boolean graphTemp, boolean graphChill, boolean graphHum, boolean graphBaro, boolean graphDew, boolean graphSet,
                                 GraphDataReceiver receiver) {
        GraphDataParser parser = new GraphDataParser(receiver);

        String url = mDomoticzUrls.constructGetUrl(DomoticzValues.Json.Url.Request.TEMPGRAPHS) + idx;
        url += "&range=" + range; //2020-07-29T2020-08-05
        url += "&graphtype=" + graphType; //1
        url += "&graphTemp=" + graphTemp; //true
        url += "&graphChill=" + graphChill; //true
        url += "&graphHum=" + graphHum; //true
        url += "&graphBaro=" + graphBaro; //true
        url += "&graphDew=" + graphDew; //true
        url += "&graphSet=" + graphSet; //true

        Log.i("GRAPHS", "url: " + LogRedactor.redactUrl(url));
        GetResultRequest(parser, url, true);
    }

    /**
     * A GET that changes something on the server: it is only sent again (basic auth, or after a login) when the server
     * refused to authenticate it, see [RequestRules.mayResend].
     */
    private void CommandRequest(@Nullable final JSONParserInterface parser, final String url) {
        GetRequest(parser, url, true, true);
    }

    /** With a [guard] no redirect is followed, and it says where plain http may go. */
    private void CommandRequest(@Nullable final JSONParserInterface parser, final String url,
                                @Nullable final PlainHttpGuard guard) {
        GetRequest(parser, url, true, true, false, guard);
    }

    private void GetRequest(@Nullable final JSONParserInterface parser,
                            final String url,
                            boolean retry) {
        GetRequest(parser, url, retry, false);
    }

    private void GetRequest(@Nullable final JSONParserInterface parser,
                            final String url,
                            boolean retry,
                            final boolean setCommand) {
        GetRequest(parser, url, retry, setCommand, false);
    }

    private void GetRequest(@Nullable final JSONParserInterface parser,
                            final String url,
                            boolean retry,
                            final boolean setCommand,
                            final boolean noCache) {
        GetRequest(parser, url, retry, setCommand, noCache, null);
    }

    private void GetRequest(@Nullable final JSONParserInterface parser,
                            final String url,
                            boolean retry,
                            final boolean setCommand,
                            final boolean noCache,
                            @Nullable final PlainHttpGuard guard) {
        final RequestUtil.Attempt attempt = new RequestUtil.Attempt(guard);
        final String sentTo = address();
        final VolleyErrorListener defaultListener = new VolleyErrorListener() {
            @Override
            public void onDone(JSONObject response) {
                if (parser != null)
                    parser.parseResult(response.toString());
            }

            @Override
            public void onError(Exception error) {
                if (parser != null)
                    parser.onError(guard != null && RequestRules.isRedirect(error) ? new RedirectedException() : error);
            }
        };

        VolleyErrorListener listener = new VolleyErrorListener() {
            @Override
            public void onDone(JSONObject response) {
                if (parser != null)
                    parser.parseResult(response.toString());
            }

            @Override
            public void onError(Exception error) {
                if (!RequestRules.mayResend(setCommand, error)) {
                    defaultListener.onError(error);
                    return;
                }
                logInAgain(attempt, error, sentTo, parser, () -> RequestUtil.makeJsonGetRequest(defaultListener, url,
                        mSessionUtil,
                        login(),
                        queue,
                        setCommand,
                        noCache || freshRequests,
                        new RequestUtil.Attempt(guard)));
            }
        };

        RequestUtil.makeJsonGetRequest(retry ? listener : defaultListener,
                url, mSessionUtil,
                login(),
                queue, setCommand, noCache || freshRequests, attempt);
    }

    /**
     * Whether [error] is the JSON error for a reply without a "result" member (Domoticz leaves it out when a
     * request matches nothing).
     */
    public static boolean isMissingResult(Exception error) {
        return error instanceof JSONException
                && String.valueOf(error.getMessage()).startsWith("No value for " + DomoticzValues.Json.Field.RESULT);
    }

    /**
     * The exception for a reply whose "status" is ERR (with its "message" when present), else null.
     */
    static Exception resultError(JSONObject response) {
        if (!"ERR".equalsIgnoreCase(response.optString(DomoticzValues.Json.Field.STATUS)))
            return null;
        String message = response.optString("message", "");
        return new Exception("Domoticz returned ERR" + (message.isEmpty() ? "" : ": " + message));
    }

    private void GetResultRequest(@Nullable final JSONParserInterface parser,
                                  final String url,
                                  boolean retry) {
        GetResultRequest(parser, url, retry, false);
    }

    private void GetResultRequest(@Nullable final JSONParserInterface parser,
                                  final String url,
                                  boolean retry,
                                  final boolean noCache) {
        final RequestUtil.Attempt attempt = new RequestUtil.Attempt();
        final String sentTo = address();
        final VolleyErrorListener defaultListener = new VolleyErrorListener() {
            @Override
            public void onDone(JSONObject response) {
                try {
                    Exception resultError = resultError(response);
                    if (resultError != null) {
                        if (parser != null)
                            parser.onError(resultError);
                        return;
                    }
                    String jsonString = response.getString(DomoticzValues.Json.Field.RESULT);
                    if (parser != null)
                        parser.parseResult(jsonString);
                } catch (JSONException e) {
                    if (parser != null)
                        parser.onError(e);
                }
            }

            @Override
            public void onError(Exception error) {
                if (parser != null)
                    parser.onError(error);
            }
        };

        VolleyErrorListener listener = new VolleyErrorListener() {
            @Override
            public void onDone(JSONObject response) {
                try {
                    Exception resultError = resultError(response);
                    if (resultError != null) {
                        if (parser != null)
                            parser.onError(resultError);
                        return;
                    }
                    String jsonString = response.getString(DomoticzValues.Json.Field.RESULT);
                    if (parser != null)
                        parser.parseResult(jsonString);
                } catch (JSONException e) {
                    if (parser != null)
                        parser.onError(e);
                }
            }

            @Override
            public void onError(Exception error) {
                logInAgain(attempt, error, sentTo, parser, () -> RequestUtil.makeJsonGetResultRequest(defaultListener,
                        url, mSessionUtil,
                        login(),
                        queue, noCache || freshRequests, new RequestUtil.Attempt()));
            }
        };

        RequestUtil.makeJsonGetResultRequest(retry ? listener : defaultListener,
                url, mSessionUtil,
                login(),
                queue, noCache || freshRequests, attempt);
    }

    private void LoginPostRequest(@Nullable final JSONParserInterface parser,
                                  final String url,
                                  final Map<String, String> params) {
        final VolleyErrorListener defaultListener = new VolleyErrorListener() {
            @Override
            public void onDone(JSONObject response) {
                if (parser != null)
                    parser.parseResult(response != null ? response.toString() : null);
            }

            @Override
            public void onError(Exception error) {
                if (parser != null)
                    parser.parseResult(null); // Just continue.. we have basic auth failover
            }
        };

        RequestUtil.makeLoginRequest(defaultListener, url, params, mSessionUtil, login(), queue, true, () -> {
        });
    }

    private void CodePostRequest(final LoginReceiver receiver, final String url, final Map<String, String> params,
                                 final Runnable onSessionCookie) {
        RequestUtil.makeLoginRequest(new VolleyErrorListener() {
            @Override
            public void onDone(JSONObject response) {
                try {
                    receiver.OnReceive(response == null ? new LoginInfo() : new LoginInfo(response));
                } catch (JSONException e) {
                    receiver.onError(e);
                }
            }

            @Override
            public void onError(Exception error) {
                receiver.onError(error);
            }
        }, url, params, mSessionUtil, login(), queue, false, onSessionCookie);
    }

    private void PostRequest(@Nullable final JSONParserInterface parser,
                             final String url,
                             final Map<String, String> params,
                             boolean retry) {
        final RequestUtil.Attempt attempt = new RequestUtil.Attempt();
        final String sentTo = address();
        final VolleyErrorListener defaultListener = new VolleyErrorListener() {
            @Override
            public void onDone(JSONObject response) {
                if (parser != null)
                    parser.parseResult(response != null ? response.toString() : null);
            }

            @Override
            public void onError(Exception error) {
                if (parser != null)
                    parser.onError(error);
            }
        };

        VolleyErrorListener listener = new VolleyErrorListener() {
            @Override
            public void onDone(JSONObject response) {
                if (parser != null)
                    parser.parseResult(response != null ? response.toString() : null);
            }

            @Override
            public void onError(Exception error) {
                logInAgain(attempt, error, sentTo, parser, () -> RequestUtil.makeJsonPostRequest(defaultListener,
                        url, params, mSessionUtil,
                        login(),
                        queue, false, new RequestUtil.Attempt()));
            }
        };

        RequestUtil.makeJsonPostRequest(retry ? listener : defaultListener,
                url, params, mSessionUtil,
                login(),
                queue, false, attempt);
    }

    /** How requests to the server in use say who is asking. Every server signs in with a password for now. */
    private LoginHeaders login() {
        // reading the credentials also tries an unreadable login again
        LoginHeaders headers = LoginHeaders.password(getUserCredentials(Authentication.USERNAME),
                getUserCredentials(Authentication.PASSWORD));
        if (getServerUtil().getActiveServer().hasUnreadableLogin())
            headers.withoutBasic();
        return headers
                // a pinned instance is a connection test, another server, or work in the background
                .reportingAs(pinned ? null : serverName());
    }

    public interface Authentication {
        String USERNAME = "username";
        String PASSWORD = "password";

        interface Method {
            String AUTH_METHOD_LOGIN_FORM = "Login form";
            String AUTH_METHOD_BASIC_AUTHENTICATION = "Basic authentication";
        }
    }
}
