package app.vibegram.extension;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import app.vibegram.extension.settings.VibeGramLog;
import app.vibegram.extension.settings.VibeGramStrings;
import java.lang.reflect.Method;

/**
 * Quiet Foreground Service registered under its fully qualified package name
 * ("app.vibegram.extension.VibeGramKeepAliveService") in AndroidManifest.xml so
 * Android's PackageManager resolves it cleanly instead of prepending org.telegram.messenger.
 */
public final class VibeGramKeepAliveService extends Service {
    private static final String CHANNEL_ID = "vibegram_keep_alive_v2";
    private static final String LEGACY_CHANNEL_ID = "vibegram_keep_alive";
    private static final int NOTIFICATION_ID = 915009;
    private static final int FGS_TYPE_SPECIAL_USE = 0x40000000;

    public static void start(Context context) {
        if (context == null) {
            return;
        }
        try {
            Intent intent = new Intent(context, VibeGramKeepAliveService.class);
            ComponentName started = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? context.startForegroundService(intent)
                    : context.startService(intent);
            if (started == null) {
                VibeGramLog.warn("keepalive.startReturnedNull", new IllegalStateException());
            }
        } catch (Throwable t) {
            VibeGramLog.warn("keepalive.start", t);
        }
    }

    public static void stop(Context context) {
        if (context == null) {
            return;
        }
        try {
            Intent intent = new Intent(context, VibeGramKeepAliveService.class);
            context.stopService(intent);
        } catch (Throwable t) {
            VibeGramLog.warn("keepalive.stop", t);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        promoteToForeground();
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        try {
            stopForeground(true);
        } catch (Throwable t) {
            VibeGramLog.warn("keepalive.stopForeground", t);
        }
    }

    private void promoteToForeground() {
        try {
            ensureChannel();
            Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? new Notification.Builder(this, CHANNEL_ID)
                    : new Notification.Builder(this);

            Notification notification = builder
                    .setSmallIcon(android.R.drawable.stat_notify_sync_noanim)
                    .setContentTitle("VibeGram")
                    .setContentText(VibeGramStrings.pick(
                            "Фоновая работа уведомлений и истории",
                            "Background notifications & history"
                    ))
                    .setOngoing(true)
                    .build();

            if (Build.VERSION.SDK_INT >= 34) {
                try {
                    Method m = Service.class.getMethod(
                            "startForeground",
                            int.class,
                            Notification.class,
                            int.class
                    );
                    m.invoke(this, NOTIFICATION_ID, notification, FGS_TYPE_SPECIAL_USE);
                    return;
                } catch (Throwable t) {
                    VibeGramLog.warn("keepalive.startForeground34", t);
                }
            }
            startForeground(NOTIFICATION_ID, notification);
        } catch (Throwable t) {
            VibeGramLog.warn("keepalive.promote", t);
        }
    }

    private void ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        try {
            NotificationManager nm =
                    (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) {
                return;
            }
            try {
                nm.deleteNotificationChannel(LEGACY_CHANNEL_ID);
            } catch (Throwable t) {
                VibeGramLog.warn("keepalive.deleteLegacyChannel", t);
            }
            NotificationChannel existing = nm.getNotificationChannel(CHANNEL_ID);
            if (existing != null) {
                return;
            }
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    VibeGramStrings.pick("Фоновый сервис VibeGram", "VibeGram background service"),
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setSound(null, null);
            channel.enableVibration(false);
            channel.enableLights(false);
            channel.setShowBadge(false);
            nm.createNotificationChannel(channel);
        } catch (Throwable t) {
            VibeGramLog.warn("keepalive.channel", t);
        }
    }
}
