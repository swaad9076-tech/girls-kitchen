package com.waad.hub;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

/**
 * Keeps the app process (and therefore the WebView's network connection)
 * alive while the app is in the background, so a new message can ring.
 * Runs as a foreground service with a permanent low-priority notification.
 */
public class KeepService extends Service {

    public static final String CH_KEEP = "keep_v1";
    public static final String CH_MSG = "msg_v1";
    private static final int NOTE_KEEP = 1;
    private static final int REQ_OPEN = 81;

    private PowerManager.WakeLock wake;

    public static void start(Context ctx) {
        try {
            Intent i = new Intent(ctx, KeepService.class);
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
            else ctx.startService(i);
        } catch (Exception ignored) { }
    }

    public static void stop(Context ctx) {
        try { ctx.stopService(new Intent(ctx, KeepService.class)); } catch (Exception ignored) { }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        makeChannels(this);
        Notification n = keepNotification(this);
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTE_KEEP, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(NOTE_KEEP, n);
        }
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "waadhub:keep");
                wake.setReferenceCounted(false);
                wake.acquire();
            }
        } catch (Exception ignored) { }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        try { if (wake != null && wake.isHeld()) wake.release(); } catch (Exception ignored) { }
        wake = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    /* ---------------- channels ---------------- */

    public static void makeChannels(Context ctx) {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;

            NotificationChannel keep = new NotificationChannel(CH_KEEP, "البقاء متصل",
                    NotificationManager.IMPORTANCE_MIN);
            keep.setDescription("بيخلي التطبيق يوصلك الصوت والرسايل وهو مقفول");
            keep.setShowBadge(false);
            nm.createNotificationChannel(keep);

            NotificationChannel msg = new NotificationChannel(CH_MSG, "الرسايل الجديدة",
                    NotificationManager.IMPORTANCE_HIGH);
            msg.setDescription("صوت لما توصلك رسالة والتطبيق مقفول");
            msg.enableVibration(true);
            msg.setVibrationPattern(new long[]{0, 180, 90, 180});
            try {
                int id = ctx.getResources().getIdentifier("msg", "raw", ctx.getPackageName());
                if (id != 0) {
                    msg.setSound(Uri.parse("android.resource://" + ctx.getPackageName() + "/" + id),
                            new android.media.AudioAttributes.Builder()
                                    .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION)
                                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                    .build());
                }
            } catch (Exception ignored) { }
            msg.setShowBadge(true);
            nm.createNotificationChannel(msg);
        } catch (Exception ignored) { }
    }

    private static PendingIntent openIntent(Context ctx) {
        Intent i = new Intent(ctx, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int f = Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0;
        return PendingIntent.getActivity(ctx, REQ_OPEN, i, f | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static Notification.Builder builder(Context ctx, String ch) {
        if (Build.VERSION.SDK_INT >= 26) return new Notification.Builder(ctx, ch);
        return new Notification.Builder(ctx);
    }

    private static Notification keepNotification(Context ctx) {
        Notification.Builder b = builder(ctx, CH_KEEP)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle("مركز التواصل شغال")
                .setContentText("هيوصلك صوت لما تيجي رسالة، حتى لو التطبيق مقفول")
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openIntent(ctx));
        if (Build.VERSION.SDK_INT >= 26) b.setChannelId(CH_KEEP);
        return b.build();
    }

    /** Post a "new message" notification with sound and vibration. */
    public static void showMessage(Context ctx, String who, String text) {
        try {
            makeChannels(ctx);
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            String t = (text == null || text.trim().isEmpty()) ? "وصلت رسالة جديدة" : text.trim();
            if (t.length() > 180) t = t.substring(0, 180) + "…";
            Notification.Builder b = builder(ctx, CH_MSG)
                    .setSmallIcon(R.drawable.ic_launcher)
                    .setContentTitle(who == null || who.trim().isEmpty() ? "رسالة جديدة" : who)
                    .setContentText(t)
                    .setStyle(new Notification.BigTextStyle().bigText(t))
                    .setAutoCancel(true)
                    .setContentIntent(openIntent(ctx))
                    .setDefaults(Notification.DEFAULT_VIBRATE);
            if (Build.VERSION.SDK_INT >= 26) b.setChannelId(CH_MSG);
            nm.notify(("m:" + who).hashCode(), b.build());
        } catch (Exception ignored) { }
    }
}
