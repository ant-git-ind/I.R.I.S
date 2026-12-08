package com.liquidlens.app;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;
import android.os.PowerManager;

/** Foreground service: keeps the scan alive with the screen off or the app in the background. */
public class ScanService extends Service {
    private static final int ID = 7;
    private PowerManager.WakeLock wake;
    private final Session.Listener listener = what -> {
        if (what == Session.FINISHED) { finish(); }
        else if (what == Session.PROGRESS || what == Session.VIDEO_START || what == Session.QUEUE) update();
    };

    static void start(Context c) {
        c.startForegroundService(new Intent(c, ScanService.class));
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(ID, build("Preparing scan..."), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        PowerManager pm = getSystemService(PowerManager.class);
        if (wake == null) {
            wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "liquidlens:scan");
            wake.acquire(6 * 60 * 60 * 1000L);
        }
        Session.I.addListener(listener);
        if (!Session.I.scanning) finish();
        return START_NOT_STICKY;
    }

    private void update() {
        Session s = Session.I;
        int pct = s.totalFrames > 0 ? Math.min(100, s.doneFrames * 100 / s.totalFrames) : 0;
        String text = "Video " + s.curIndex + "/" + s.curTotal + " · " + pct + "% · ETA " + Util.fmtTime(s.eta);
        getSystemService(android.app.NotificationManager.class).notify(ID, build(text));
    }

    private Notification build(String text) {
        Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, App.CHANNEL)
                .setContentTitle("LiquidLens scanning")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.ic_menu_search)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(pi)
                .build();
    }

    private void finish() {
        Session.I.removeListener(listener);
        if (wake != null && wake.isHeld()) wake.release();
        wake = null;
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override public void onDestroy() {
        Session.I.removeListener(listener);
        if (wake != null && wake.isHeld()) wake.release();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
