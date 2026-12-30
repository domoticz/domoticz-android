package nl.hnogames.domoticz.service;

import android.annotation.SuppressLint;
import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.car.app.CarAppService;
import androidx.car.app.Screen;
import androidx.car.app.Session;
import androidx.car.app.validation.HostValidator;

import java.util.function.IntFunction;

import nl.hnogames.domoticz.BuildConfig;

public class AutoService extends CarAppService {
    private static final int EVERY_HOST = 0;

    /**
     * The list of the hosts which may connect, or {@link #EVERY_HOST}. A debug build also takes hosts which are not
     * on Google's list, such as test hosts.
     */
    // the list of the library is used as it is, so that an update of the library brings new signatures
    @SuppressLint("PrivateResource")
    static int allowedHosts(boolean debug) {
        return debug ? EVERY_HOST : androidx.car.app.R.array.hosts_allowlist_sample;
    }

    /** {@code everyHost} for a debug build, else what {@code listed} makes of the list of allowed hosts. */
    static <T> T hostValidator(boolean debug, T everyHost, IntFunction<T> listed) {
        int hosts = allowedHosts(debug);
        return hosts == EVERY_HOST ? everyHost : listed.apply(hosts);
    }

    @NonNull
    @Override
    public HostValidator createHostValidator() {
        return hostValidator(BuildConfig.DEBUG, HostValidator.ALLOW_ALL_HOSTS_VALIDATOR,
                hosts -> new HostValidator.Builder(getApplicationContext())
                        .addAllowedHosts(hosts)
                        .build());
    }

    @NonNull
    @Override
    public Session onCreateSession() {
        return new Session() {
            {
                // the car sensors read the car as long as this session lives
                getLifecycle().addObserver(new CarCollector(this));
            }

            @NonNull
            @Override
            public Screen onCreateScreen(@NonNull Intent intent) {
                return new AutoMainScreen(getCarContext());
            }
        };
    }
}