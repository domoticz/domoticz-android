package nl.hnogames.domoticz.helpers;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;

import java.io.IOException;

import nl.hnogames.domoticzapi.Utils.LoginHeaders;

import okhttp3.Credentials;
import okhttp3.Interceptor;
import okhttp3.Request;
import okhttp3.Response;

public class DefaultHeadersInterceptor implements Interceptor {
    private final Context mContext;
    private final String sCookie;
    private final String sUsername;
    private final String sPassword;
    private boolean useBasicAuth = false;

    public DefaultHeadersInterceptor(Context context, String cookie, String username, String password, boolean addBasicAuth) {
        this.mContext = context;
        this.sCookie = cookie;
        this.sUsername = username;
        this.sPassword = password;
        this.useBasicAuth = addBasicAuth;
    }

    @Override
    public Response intercept(Chain chain) throws IOException {
        Request request = chain.request();
        Request.Builder builder = request.newBuilder();
        builder.header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Connection", "keep-alive")
                //.header("Accept-Language", "en-GB,en;q=0.5")
                //.header("Upgrade-Insecure-Requests", "1")
                .header("Accept-Encoding", "gzip, deflate, br")
                //.header("X-Client-Id", getPackageName() + "-" + getVersionName() + "-" + getVersionCode() + "-" + getBuildType())
                .header("User-Agent", getPackageName() + "-" + getVersionName() + "-" + getVersionCode() + "-" + getBuildType());
        LoginHeaders login = LoginHeaders.password(sUsername, sPassword);
        if (login.sendsBasic(useBasicAuth))
            builder.header("Authorization", Credentials.basic(sUsername, sPassword));
        if (login.usesCookie())
            builder.header("Cookie", sCookie);
        return chain.proceed(builder.build());
    }

    private String getPackageName() {
        return mContext.getPackageName();
    }

    private String getVersionName() {
        try {
            return mContext.getPackageManager().getPackageInfo(mContext.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            e.printStackTrace();
        }
        return "na";
    }

    private String getVersionCode() {
        try {
            return String.valueOf(mContext.getPackageManager().getPackageInfo(mContext.getPackageName(), 0).versionCode);
        } catch (PackageManager.NameNotFoundException e) {
            e.printStackTrace();
        }
        return "na";
    }

    private String getBuildType() {
        boolean isDebuggable = (0 != (mContext.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE));
        if (isDebuggable) {
            return "debug";
        } else {
            return "release";
        }
    }
}