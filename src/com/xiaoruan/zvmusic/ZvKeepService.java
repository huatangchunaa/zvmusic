package com.xiaoruan.zvmusic;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

public class ZvKeepService extends Service {
    private static final int NID = 1002;

    @Override
    public void onCreate() {
        super.onCreate();
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            String ch = "zvmusic_keep";
            try {
                Class<?> nc = Class.forName("android.app.NotificationChannel");
                Object chObj = nc.getConstructor(String.class, CharSequence.class, int.class)
                        .newInstance(ch, "后台运行", 1);
                nm.getClass().getMethod("createNotificationChannel", nc).invoke(nm, chObj);
            } catch (Throwable ignore) {}
            Notification.Builder b = new Notification.Builder(this);
            b.setContentTitle("中V音乐")
             .setContentText("后台运行中，防止被系统清掉")
             .setSmallIcon(android.R.drawable.ic_media_play)
             .setOngoing(true);
            try { b.getClass().getMethod("setChannelId", String.class).invoke(b, ch); } catch (Throwable ignore) {}
            PendingIntent pi = PendingIntent.getActivity(this, 0,
                    new Intent(this, MainActivity.class), PendingIntent.FLAG_UPDATE_CURRENT);
            b.setContentIntent(pi);
            startForeground(NID, b.build());
        } catch (Throwable e) {}
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        try { stopForeground(true); } catch (Throwable e) {}
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
