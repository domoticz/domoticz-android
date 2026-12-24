
package nl.hnogames.domoticz.service;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.util.concurrent.CountDownLatch;

import kotlin.Unit;

public class RingtonePlayingService extends Service {
    public static final String EXTRA_URI = "ringtone-uri";
    public static final String EXTRA_SECONDS = "alarm-seconds";

    private static final Handler handler = new Handler(Looper.getMainLooper());
    // one timer for both ways of playing: the alarm stops by itself without blocking a thread
    private static final AlarmTimer timer = new AlarmTimer(
            (stop, millis) -> {
                handler.postDelayed(stop, millis);
                return Unit.INSTANCE;
            }, stop -> {
                handler.removeCallbacks(stop);
                return Unit.INSTANCE;
            });

    private static final AlarmHold hold = new AlarmHold();
    // within the time Firebase gives a message callback
    private static final long HOLD_MILLIS = 9000;

    private Ringtone ringtone;
    // used when the service cannot be started (app in background, API 26+)
    private static Ringtone directRingtone;

    public static synchronized void playDirect(Context context, Uri uri, int seconds) {
        Context app = context.getApplicationContext();
        timer.start(seconds, directRingtone != null && directRingtone.isPlaying(), () -> {
            directRingtone = RingtoneManager.getRingtone(app, uri);
            if (directRingtone != null)
                directRingtone.play();
        }, () -> stop(app));
    }

    /** To call before a notification that may sound an alarm. */
    public static CountDownLatch expectAlarm() {
        return hold.expect();
    }

    /** The alarm does not need the caller of [expectAlarm] to wait. */
    public static void alarmSettled() {
        hold.settled();
    }

    /**
     * For a background thread: waits until a directly played alarm has stopped, and stops it after [HOLD_MILLIS],
     * also when it was set to sound longer.
     */
    public static void awaitAlarm(CountDownLatch alarm) {
        hold.await(alarm, HOLD_MILLIS, RingtonePlayingService::stopDirect);
    }

    public static synchronized void stopDirect() {
        hold.settled();
        timer.cancel();
        if (directRingtone != null) {
            directRingtone.stop();
            directRingtone = null;
        }
    }

    private static void stop(Context app) {
        app.stopService(new Intent(app, RingtonePlayingService.class));
        stopDirect();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Uri ringtoneUri = Uri.parse(intent.getExtras().getString(EXTRA_URI));
        synchronized (RingtonePlayingService.class) {
            boolean sounding = (ringtone != null && ringtone.isPlaying())
                    || (directRingtone != null && directRingtone.isPlaying());
            Context app = getApplicationContext();
            timer.start(intent.getIntExtra(EXTRA_SECONDS, 0), sounding, () -> {
                stopDirect();//never play two ringtones at once
                ringtone = RingtoneManager.getRingtone(this, ringtoneUri);
                ringtone.play();
            }, () -> stop(app));
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        if (ringtone != null)
            ringtone.stop();
        stopDirect();
    }
}