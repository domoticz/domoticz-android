
package nl.hnogames.domoticz.service;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.IBinder;

public class RingtonePlayingService extends Service {
    private Ringtone ringtone;
    // used when the service cannot be started (app in background, API 26+)
    private static Ringtone directRingtone;

    public static synchronized void playDirect(Context context, Uri uri) {
        if (directRingtone != null && directRingtone.isPlaying())
            return;
        directRingtone = RingtoneManager.getRingtone(context.getApplicationContext(), uri);
        if (directRingtone != null)
            directRingtone.play();
    }

    public static synchronized void stopDirect() {
        if (directRingtone != null) {
            directRingtone.stop();
            directRingtone = null;
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (this.ringtone != null && this.ringtone.isPlaying())
            return START_NOT_STICKY;//only start once

        stopDirect();//never play two ringtones at once
        Uri ringtoneUri = Uri.parse(intent.getExtras().getString("ringtone-uri"));
        this.ringtone = RingtoneManager.getRingtone(this, ringtoneUri);
        ringtone.play();
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        if (ringtone != null)
            ringtone.stop();
        stopDirect();
    }
}