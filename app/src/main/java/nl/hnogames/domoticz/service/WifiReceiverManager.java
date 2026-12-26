package nl.hnogames.domoticz.service;

import nl.hnogames.domoticz.routines.StarterKind;
import nl.hnogames.domoticz.ui.routines.KindMasterPrefs;
import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.util.concurrent.TimeUnit;


/**
 * Checks the Wi-Fi about every {@link #INTERVAL_SECONDS} s while the Wi-Fi starters are on. Each run hands the check to
 * {@link WifiReceiver} and queues the next run with an initial delay; it never sleeps, so no worker thread is held.
 * Everything runs under one unique work name, so a restart replaces the chain and never adds one.
 */
public class WifiReceiverManager extends Worker {
    private static final String TAG = "WifiReceiverManager";
    /** Tag of the old sleeping chain; only used to cancel work left over from older installs. */
    public static String workTag = "checkwifi";
    public static final String UNIQUE_NAME = "wifi_receiver_manager";
    private static final String UNIQUE_SCAN_NAME = "wifi_receiver_scan";
    public static final long INTERVAL_SECONDS = 60;
    private final Context context;

    public WifiReceiverManager(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
        this.context = context;
    }

    /** Starts the check now and repeats it; replaces a running chain. Also ends chains of older versions. */
    public static void schedule(@NonNull Context context) {
        try {
            WorkManager work = WorkManager.getInstance(context.getApplicationContext());
            cancelLegacy(work);
            work.enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.REPLACE, request(0));
        } catch (Exception ex) {
            Log.e(TAG, "schedule failed", ex);
        }
    }

    /** Stops the check, the scan and any chain of older versions. */
    public static void cancel(@NonNull Context context) {
        try {
            WorkManager work = WorkManager.getInstance(context.getApplicationContext());
            cancelLegacy(work);
            work.cancelUniqueWork(UNIQUE_NAME);
            work.cancelUniqueWork(UNIQUE_SCAN_NAME);
        } catch (Exception ex) {
            Log.e(TAG, "cancel failed", ex);
        }
    }

    private static void cancelLegacy(WorkManager work) {
        work.cancelAllWorkByTag(WifiReceiver.workTag);
        work.cancelAllWorkByTag(workTag);
    }

    private static OneTimeWorkRequest request(long delaySeconds) {
        return new OneTimeWorkRequest.Builder(WifiReceiverManager.class)
                .addTag(workTag)
                .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
                .build();
    }

    @NonNull
    @Override
    public Result doWork() {
        if (!WifiRescheduleRule.shouldReschedule(isStopped(), KindMasterPrefs.isActive(context, StarterKind.WIFI))) {
            return Result.success();
        }

        try {
            WorkManager work = WorkManager.getInstance(context);
            // KEEP: a scan that is still running is not started twice
            work.enqueueUniqueWork(UNIQUE_SCAN_NAME, ExistingWorkPolicy.KEEP, new OneTimeWorkRequest
                    .Builder(WifiReceiver.class)
                    .addTag(WifiReceiver.workTag)
                    .build());
            // Appended to this running work: the chain stays one, and a restart replaces it
            work.enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request(INTERVAL_SECONDS));
        } catch (Exception ex) {
            Log.e(TAG, "rescheduling failed", ex);
        }
        return Result.success();
    }
}