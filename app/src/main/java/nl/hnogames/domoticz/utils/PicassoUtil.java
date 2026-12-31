package nl.hnogames.domoticz.utils;

import android.content.Context;
import android.net.Uri;
import android.util.Log;

import com.ihsanbal.logging.Level;
import com.ihsanbal.logging.LoggingInterceptor;
import com.squareup.picasso.OkHttp3Downloader;
import com.squareup.picasso.Picasso;

import java.util.concurrent.Executors;

import de.duenndns.ssl.MemorizingTrustManager;
import nl.hnogames.domoticz.BuildConfig;
import nl.hnogames.domoticz.app.AppController;
import nl.hnogames.domoticz.helpers.DefaultHeadersInterceptor;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticzapi.Domoticz;
import nl.hnogames.domoticzapi.Utils.BasicOrigins;
import nl.hnogames.domoticzapi.Utils.LogRedactor;
import okhttp3.Interceptor;
import okhttp3.OkHttpClient;
import okhttp3.internal.platform.Platform;

public class PicassoUtil {
    public static final String TAG = PicassoUtil.class.getSimpleName();

    public Picasso getPicasso(Context context) {
        OkHttpClient okHttpClient = providesOkHttpClient(context, new LoggingInterceptor.Builder()
                .loggable(BuildConfig.DEBUG)
                .setLevel(Level.BASIC)
                .log(Platform.INFO)
                .request("Picasso Request")
                .response("Picasso Response")
                .build());
        OkHttp3Downloader okHttpDownloader = providesPicassoOkHttpClient(okHttpClient);
        Picasso picasso = providesCustomPicasso(context, okHttpDownloader);
        return picasso;
    }

    Picasso providesCustomPicasso(Context context, OkHttp3Downloader okHttpDownloader) {
        return new Picasso.Builder(context)
                .listener(new Picasso.Listener() {
                    @Override
                    public void onImageLoadFailed(Picasso picasso, Uri uri, Exception exception) {
                        // the address can hold a password, and so can the message of the failure
                        Log.e(TAG, "onImageLoadFailed: uri: " + LogRedactor.forLog(String.valueOf(uri))
                                + " " + exception.getClass().getSimpleName());
                    }
                })
                .downloader(okHttpDownloader)
                .executor(Executors.newSingleThreadExecutor())//avoid OutOfMemoryError
                .build();
    }

    public OkHttp3Downloader providesPicassoOkHttpClient(OkHttpClient okHttpClient) {
        return new OkHttp3Downloader(okHttpClient);
    }

    public OkHttpClient providesOkHttpClient(Context context, Interceptor loggingInterceptor) {
        final Context app = context.getApplicationContext();
        final MemorizingTrustManager certificates = AppController.getInstance().getCertificates();
        return ImageHttp.INSTANCE.client(certificates.getNonInteractive(),
                        certificates::getCertificate,
                        () -> login(app))
                .addInterceptor(new DefaultHeadersInterceptor(app))
                .addInterceptor(loggingInterceptor)
                .build();
    }

    private static ImageHttp.Login login(Context context) {
        try {
            Domoticz domoticz = StaticHelper.getDomoticz(context);
            String url = domoticz.getSnapshotUrl(0);
            String cookie = domoticz.getSessionUtil().getSessionCookie();
            return new ImageHttp.Login(url,
                    cookie,
                    domoticz.getUserCredentials(Domoticz.Authentication.USERNAME),
                    domoticz.getUserCredentials(Domoticz.Authentication.PASSWORD),
                    BasicOrigins.sendAtOnce(url, cookie),
                    // read after the credentials, which try an unreadable login again
                    domoticz.getServerUtil().getActiveServer().hasUnreadableLogin());
        } catch (RuntimeException e) {
            // no server to sign in to
            return null;
        }
    }
}
